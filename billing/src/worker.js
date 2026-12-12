// Jeeb billing server — a Cloudflare Worker (free plan) between the app, Chargily Pay and Firestore.
//
//   POST /checkout   app → { ws, plan, period, method } with "Authorization: Bearer <Firebase ID token>"
//                    → { url } of a Chargily payment page (EDAHABIA / CIB). Only admins of the workspace.
//   POST /webhook    Chargily → "checkout.paid" (HMAC-SHA256 "signature" header). The checkout is
//                    re-read from Chargily, then the plan is granted in ONE atomic Firestore commit
//                    guarded by payments/{checkoutId} (exists = false), so a retried webhook is a no-op.
//   POST /notify, /notify-owner, /announce  push notifications through FCM (see "Push notifications").
//   GET  /health     → ok
//
// The Firebase project stays on the free Spark plan: no Cloud Functions, the Worker writes with a
// service account through the Firestore REST API (service accounts bypass security rules).
//
// Configuration (wrangler.toml [vars] + `wrangler secret put`):
//   FIREBASE_PROJECT_ID, FIREBASE_WEB_API_KEY, CHARGILY_MODE ("test" | "live"), SUCCESS_URL
//   secrets: CHARGILY_SECRET_KEY, GOOGLE_SERVICE_ACCOUNT (the JSON key file, whole)

export const DAY_MS = 86_400_000;
export const REFERRAL_BONUS_DAYS = 30;

export const DEFAULT_CONFIG = {
  prices: { trader: { month: 290, year: 2900 }, business: { month: 790, year: 7900 } },
  launch: { price: 1900, total: 100, used: 0 },
  partnerDiscountPct: 10,
  enabled: true,
  pricesUsd: { trader: { month: 400, year: 3900 }, business: { month: 900, year: 8900 } }, // cents
};

const PLAN_LABEL = { trader: "تاجر", business: "أعمال" };
const PERIOD_LABEL = { month: "شهر", year: "عام" };
const PERIOD_DAYS = { month: 30, year: 365 };

// ── pure logic (mirrors domain/model/Billing.kt in the app) ──────────────────

export function mergeConfig(raw) {
  const c = raw || {};
  const n = (v, d) => (typeof v === "number" && Number.isFinite(v) ? v : d);
  const prices = {};
  for (const t of ["trader", "business"]) {
    prices[t] = {};
    for (const p of ["month", "year"]) prices[t][p] = n(c.prices?.[t]?.[p], DEFAULT_CONFIG.prices[t][p]);
  }
  return {
    prices,
    launch: {
      price: n(c.launch?.price, DEFAULT_CONFIG.launch.price),
      total: n(c.launch?.total, DEFAULT_CONFIG.launch.total),
      used: n(c.launch?.used, DEFAULT_CONFIG.launch.used),
    },
    partnerDiscountPct: n(c.partnerDiscountPct, DEFAULT_CONFIG.partnerDiscountPct),
    enabled: c.enabled !== false,
    sale: { pct: n(c.sale?.pct, 0), until: typeof c.sale?.until === "number" ? c.sale.until : null },
    pricesUsd: Object.fromEntries(["trader", "business"].map((t) => [t, Object.fromEntries(["month", "year"].map((p) => [p, n(c.pricesUsd?.[t]?.[p], DEFAULT_CONFIG.pricesUsd[t][p])]))])),
    usdEnabled: c.usdEnabled === true,
  };
}

export function launchApplies(config, plan, period, ws) {
  return plan === "trader" && period === "year" && (ws?.launchLocked === true || config.launch.total - config.launch.used > 0);
}

export function salePct(config, now) {
  const s = config.sale || {};
  return s.pct > 0 && (s.until == null || s.until > now) ? Math.min(90, s.pct) : 0;
}

/**
 * Amount for one payment: DZD, or USD cents when currency = "usd"
 * (launch price, DZD only → owner's sale → partner discount).
 */
export function price(config, plan, period, ws, now = Date.now(), currency = "dzd") {
  const base = (currency === "usd" ? config.pricesUsd : config.prices)[plan]?.[period];
  if (!base) throw new Error("bad plan");
  const amount = currency === "dzd" && launchApplies(config, plan, period, ws) ? Math.min(base, config.launch.price) : base;
  const sale = salePct(config, now);
  const partner = ws?.partnerCode ? Math.min(50, Math.max(0, config.partnerDiscountPct)) : 0;
  return Math.ceil(((amount * (100 - sale)) / 100) * ((100 - partner) / 100) - 1e-9);
}

/**
 * What a confirmed payment changes. `ws` is the paying workspace, `referrer` the workspace that
 * owns ws.referredBy (or null). Returns field maps (millisecond times) for the writes.
 */
export function computeGrant({ now, plan, period, ws, referrer, launch }) {
  const current = ws.planUntil && ws.planUntil > now && ws.plan === plan ? ws.planUntil : now;
  const firstPayment = ws.paidOnce !== true;
  const bonus = firstPayment && ws.referredBy && referrer ? REFERRAL_BONUS_DAYS : 0;
  const update = {
    plan,
    planUntil: current + (PERIOD_DAYS[period] + bonus) * DAY_MS,
    trial: false,
    paidOnce: true,
    gift: false,
  };
  const lockLaunch = launch && ws.launchLocked !== true;
  if (lockLaunch) update.launchLocked = true;
  let referrerUpdate = null;
  if (bonus && referrer) {
    referrerUpdate = referrer.planUntil && referrer.planUntil > now && referrer.plan && referrer.plan !== "free"
      ? { planUntil: referrer.planUntil + REFERRAL_BONUS_DAYS * DAY_MS }
      : { plan: "trader", planUntil: now + REFERRAL_BONUS_DAYS * DAY_MS };
  }
  return { update, referrerUpdate, countLaunch: lockLaunch };
}

// ── crypto helpers ───────────────────────────────────────────────────────────

const enc = new TextEncoder();
const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
const b64url = (data) => {
  const bytes = typeof data === "string" ? enc.encode(data) : new Uint8Array(data);
  let s = ""; for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
};

export async function hmacHex(secret, body) {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, enc.encode(body)));
}

function safeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let r = 0; for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

export async function verifySignature(secret, body, signature) {
  return safeEqual(await hmacHex(secret, body), (signature || "").trim().toLowerCase());
}

// ── Google service account → OAuth token (cached per isolate) ─────────────────

let cachedToken = null;
async function googleToken(env, fetchFn) {
  if (cachedToken && cachedToken.exp > Date.now() + 60_000) return cachedToken.value;
  const sa = JSON.parse(env.GOOGLE_SERVICE_ACCOUNT);
  const iat = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64url(JSON.stringify({
    iss: sa.client_email, scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token", iat, exp: iat + 3600,
  }));
  const pem = sa.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, enc.encode(`${header}.${claims}`));
  const res = await fetchFn("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${header}.${claims}.${b64url(sig)}`,
  });
  if (!res.ok) throw new Error(`google token ${res.status}`);
  const j = await res.json();
  cachedToken = { value: j.access_token, exp: Date.now() + (j.expires_in || 3600) * 1000 };
  return cachedToken.value;
}

// ── Firestore REST ───────────────────────────────────────────────────────────

export function toValue(v) {
  if (v === null || v === undefined) return { nullValue: null };
  if (v instanceof Date) return { timestampValue: v.toISOString() };
  if (typeof v === "boolean") return { booleanValue: v };
  if (typeof v === "number") return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  if (typeof v === "string") return { stringValue: v };
  if (typeof v === "object") return { mapValue: { fields: toFields(v) } };
  throw new Error("unsupported value");
}
const toFields = (o) => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, toValue(v)]));

export function fromValue(v) {
  if (!v) return null;
  if ("nullValue" in v) return null;
  if ("booleanValue" in v) return v.booleanValue;
  if ("integerValue" in v) return Number(v.integerValue);
  if ("doubleValue" in v) return v.doubleValue;
  if ("stringValue" in v) return v.stringValue;
  if ("timestampValue" in v) return Date.parse(v.timestampValue);
  if ("mapValue" in v) return Object.fromEntries(Object.entries(v.mapValue.fields || {}).map(([k, x]) => [k, fromValue(x)]));
  if ("arrayValue" in v) return (v.arrayValue.values || []).map(fromValue);
  return null;
}

class Firestore {
  constructor(env, fetchFn) {
    this.env = env; this.fetch = fetchFn;
    this.root = `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents`;
    this.base = `https://firestore.googleapis.com/v1/${this.root}`;
  }
  name(path) { return `${this.root}/${path}`; }
  async headers() { return { Authorization: `Bearer ${await googleToken(this.env, this.fetch)}`, "Content-Type": "application/json" }; }
  /** Document fields as plain JS (timestamps → ms), or null when missing. */
  async get(path) {
    const res = await this.fetch(`${this.base}/${path}`, { headers: await this.headers() });
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`firestore get ${path}: ${res.status}`);
    const j = await res.json();
    return fromValue({ mapValue: { fields: j.fields || {} } });
  }
  /** Documents of a collection: [{ id, data }]. */
  async list(path, pageSize = 100) {
    const res = await this.fetch(`${this.base}/${path}?pageSize=${pageSize}`, { headers: await this.headers() });
    if (!res.ok) return [];
    const j = await res.json();
    return (j.documents || []).map((d) => ({ id: d.name.split("/").pop(), data: fromValue({ mapValue: { fields: d.fields || {} } }) }));
  }
  async remove(path) {
    await this.fetch(`${this.base}/${path}`, { method: "DELETE", headers: await this.headers() });
  }
  /** Atomic commit. Returns false when a precondition failed (already processed). */
  async commit(writes) {
    const res = await this.fetch(`${this.base}:commit`, { method: "POST", headers: await this.headers(), body: JSON.stringify({ writes }) });
    if (res.ok) return true;
    const text = await res.text();
    if (res.status === 409 || /FAILED_PRECONDITION|ALREADY_EXISTS/.test(text)) return false;
    throw new Error(`firestore commit: ${res.status} ${text.slice(0, 300)}`);
  }
}

const updateWrite = (fs, path, fields, { mustExist = true, mustNotExist = false } = {}) => ({
  update: { name: fs.name(path), fields: toFields(fields) },
  updateMask: { fieldPaths: Object.keys(fields) },
  currentDocument: mustNotExist ? { exists: false } : mustExist ? { exists: true } : undefined,
});

// ── Chargily ─────────────────────────────────────────────────────────────────

const chargilyBase = (env) => (env.CHARGILY_MODE === "live" ? "https://pay.chargily.net/api/v2" : "https://pay.chargily.net/test/api/v2");

/** Chargily documents metadata as key/value pairs; accept both an object and [{key,value}]. */
export function metadataOf(m) {
  if (!m) return {};
  if (Array.isArray(m)) return Object.fromEntries(m.map((x) => [x.key, x.value]));
  if (typeof m === "string") { try { return metadataOf(JSON.parse(m)); } catch { return {}; } }
  return m;
}

// ── HTTP ─────────────────────────────────────────────────────────────────────

const json = (status, body) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json; charset=utf-8" } });

async function lookupUser(env, fetchFn, idToken) {
  const res = await fetchFn(`https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${env.FIREBASE_WEB_API_KEY}`, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ idToken }),
  });
  if (!res.ok) return null;
  const j = await res.json();
  const u = j.users?.[0];
  return u ? { uid: u.localId, email: (u.email || "").toLowerCase(), emailVerified: u.emailVerified === true } : null;
}
async function verifyIdToken(env, fetchFn, idToken) {
  return (await lookupUser(env, fetchFn, idToken))?.uid || null;
}
const bearer = (request) => (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");

export async function handleCheckout(request, env, fetchFn = fetch) {
  const auth = request.headers.get("Authorization") || "";
  const uid = auth.startsWith("Bearer ") ? await verifyIdToken(env, fetchFn, auth.slice(7)) : null;
  if (!uid) return json(401, { error: "سجّل الدخول من جديد" });
  let body;
  try { body = await request.json(); } catch { return json(400, { error: "طلب غير صالح" }); }
  const { ws, plan, period } = body || {};
  const method = body?.method === "cib" ? "cib" : "edahabia"; // "paddle" = USD, handled below
  if (typeof ws !== "string" || !/^[A-Za-z0-9]{1,64}$/.test(ws) || !(plan in PLAN_LABEL) || !(period in PERIOD_LABEL)) {
    return json(400, { error: "طلب غير صالح" });
  }
  const fs = new Firestore(env, fetchFn);
  const [member, wsDoc, cfgRaw] = await Promise.all([fs.get(`workspaces/${ws}/members/${uid}`), fs.get(`workspaces/${ws}`), fs.get("config/billing")]);
  if (!wsDoc || member?.role !== "admin" || member?.status === "removed") return json(403, { error: "المسؤول فقط يقدر يشترك" });
  const config = mergeConfig(cfgRaw);
  if (!config.enabled) return json(503, { error: "الدفع متوقف مؤقتاً" });
  if (body?.method === "paddle") return paddleCheckout({ env, fetchFn, config, ws, uid, plan, period, wsDoc });
  const amount = price(config, plan, period, wsDoc);
  const launch = launchApplies(config, plan, period, wsDoc);
  const origin = new URL(request.url).origin;
  const success = env.SUCCESS_URL || `https://${env.FIREBASE_PROJECT_ID}.web.app/paid.html`;
  const res = await fetchFn(`${chargilyBase(env)}/checkouts`, {
    method: "POST",
    headers: { Authorization: `Bearer ${env.CHARGILY_SECRET_KEY}`, "Content-Type": "application/json", Accept: "application/json" },
    body: JSON.stringify({
      amount, currency: "dzd", payment_method: method, locale: "ar",
      success_url: success, failure_url: `${success}?failed=1`,
      webhook_endpoint: `${origin}/webhook`,
      description: `جيب — ${PLAN_LABEL[plan]} (${PERIOD_LABEL[period]})`,
      metadata: { ws, uid, plan, period, launch: launch ? "1" : "0", amount: String(amount) },
    }),
  });
  if (!res.ok) {
    console.log("chargily checkout failed", res.status, (await res.text()).slice(0, 300));
    return json(502, { error: "تعذّر فتح صفحة الدفع، حاول بعد قليل" });
  }
  const c = await res.json();
  return json(200, { url: c.checkout_url, id: c.id, amount });
}

export async function handleWebhook(request, env, fetchFn = fetch, now = Date.now()) {
  const raw = await request.text();
  if (!(await verifySignature(env.CHARGILY_SECRET_KEY, raw, request.headers.get("signature")))) return json(403, { error: "bad signature" });
  let event;
  try { event = JSON.parse(raw); } catch { return json(400, { error: "bad json" }); }
  if (event.type !== "checkout.paid") return json(200, { ignored: event.type });
  const id = event.data?.id;
  if (typeof id !== "string" || !/^[A-Za-z0-9_-]{1,100}$/.test(id)) return json(400, { error: "bad id" });

  // Source of truth: the checkout as Chargily reports it now.
  const cres = await fetchFn(`${chargilyBase(env)}/checkouts/${id}`, {
    headers: { Authorization: `Bearer ${env.CHARGILY_SECRET_KEY}`, Accept: "application/json" },
  });
  if (!cres.ok) return json(502, { error: "checkout lookup failed" }); // Chargily retries
  const checkout = await cres.json();
  const meta = metadataOf(checkout.metadata);
  if (checkout.status !== "paid") return json(200, { ignored: `status ${checkout.status}` });
  const { ws, plan, period } = meta;
  if (!ws || !(plan in PLAN_LABEL) || !(period in PERIOD_LABEL)) return json(200, { ignored: "not a jeeb checkout" });
  const expected = Number(meta.amount || 0);
  if (!(Number(checkout.amount) >= expected && expected > 0)) return json(200, { ignored: "amount mismatch" });

  return applyPayment(env, fetchFn, now, {
    id, meta, amount: Number(checkout.amount), fees: Number(checkout.fees || 0), currency: "dzd",
    method: checkout.payment_method || null, livemode: String(checkout.livemode) === "true",
  });
}

/** Grants a confirmed payment (any gateway) in one atomic, idempotent Firestore commit. */
export async function applyPayment(env, fetchFn, now, { id, meta, amount, fees, currency, method, livemode }) {
  const { ws, plan, period } = meta;
  const fs = new Firestore(env, fetchFn);
  if (await fs.get(`payments/${id}`)) return json(200, { duplicate: true });
  const wsDoc = await fs.get(`workspaces/${ws}`);
  if (!wsDoc) return json(200, { ignored: "workspace gone" });

  let referrer = null, referrerWs = null;
  if (wsDoc.referredBy && wsDoc.paidOnce !== true) {
    const code = await fs.get(`referralCodes/${wsDoc.referredBy}`);
    if (code?.ws && code.ws !== ws) { referrerWs = code.ws; referrer = await fs.get(`workspaces/${code.ws}`); }
  }
  const partner = wsDoc.partnerCode ? await fs.get(`partners/${wsDoc.partnerCode}`) : null;
  const grant = computeGrant({ now, plan, period, ws: wsDoc, referrer, launch: meta.launch === "1" });
  const nowDate = new Date(now);
  const asDates = (o) => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, k === "planUntil" ? new Date(v) : v]));

  const writes = [
    updateWrite(fs, `payments/${id}`, {
      ws, uid: meta.uid || null, plan, period, amount, fees, currency, method, livemode,
      launch: grant.countLaunch, referredBy: wsDoc.referredBy || null, partnerCode: wsDoc.partnerCode || null,
      createdAt: nowDate,
    }, { mustNotExist: true }),
    updateWrite(fs, `workspaces/${ws}`, { ...asDates(grant.update), updatedAt: nowDate }),
  ];
  if (grant.referrerUpdate && referrerWs) {
    writes.push(updateWrite(fs, `workspaces/${referrerWs}`, { ...asDates(grant.referrerUpdate), updatedAt: nowDate }));
  }
  if (grant.countLaunch) {
    writes.push({ transform: { document: fs.name("config/billing"), fieldTransforms: [{ fieldPath: "launch.used", increment: { integerValue: "1" } }] } });
  }
  if (partner && partner.active !== false) {
    const rate = typeof partner.rate === "number" ? partner.rate : 0.2;
    writes.push(updateWrite(fs, `partners/${wsDoc.partnerCode}/earnings/${id}`, {
      ws, amount, currency, rate, commission: Math.round(amount * rate), paid: false, createdAt: nowDate,
    }, { mustNotExist: true }));
  }
  const applied = await fs.commit(writes);
  return json(200, applied ? { ok: true, planUntil: grant.update.planUntil } : { duplicate: true });
}

// ── Paddle (USD, international cards) ───────────────────────────────────────

const paddleBase = (env) => (env.PADDLE_MODE === "live" ? "https://api.paddle.com" : "https://sandbox-api.paddle.com");

async function paddleCheckout({ env, fetchFn, config, ws, uid, plan, period, wsDoc }) {
  if (!config.usdEnabled || !env.PADDLE_API_KEY) return json(503, { error: "الدفع بالدولار غير مفعّل بعد" });
  const cents = price(config, plan, period, wsDoc, Date.now(), "usd");
  const name = `Jeeb ${plan === "trader" ? "Trader" : "Business"} — ${period === "year" ? "1 year" : "1 month"}`;
  const res = await fetchFn(`${paddleBase(env)}/transactions`, {
    method: "POST",
    headers: { Authorization: `Bearer ${env.PADDLE_API_KEY}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      currency_code: "USD",
      items: [{
        quantity: 1,
        price: {
          description: name, name, billing_cycle: null,
          unit_price: { amount: String(cents), currency_code: "USD" },
          product: { name: "Jeeb (جيب حتى يفرغ الجيب)", tax_category: "standard" },
        },
      }],
      custom_data: { ws, uid, plan, period, amount: String(cents) },
    }),
  });
  if (!res.ok) {
    console.log("paddle transaction failed", res.status, (await res.text()).slice(0, 300));
    return json(502, { error: "تعذّر فتح صفحة الدفع، حاول بعد قليل" });
  }
  const j = await res.json();
  const url = j.data?.checkout?.url;
  if (!url) return json(502, { error: "تعذّر فتح صفحة الدفع (رابط الدفع الافتراضي غير مضبوط في Paddle)" });
  return json(200, { url, id: j.data.id, amount: cents, currency: "usd" });
}

/** "ts=…;h1=…" → HMAC-SHA256(secret, ts + ":" + body). */
export async function verifyPaddleSignature(secret, body, header, now = Date.now()) {
  const parts = Object.fromEntries(String(header || "").split(";").map((kv) => kv.split("=").map((x) => x.trim())));
  const ts = Number(parts.ts);
  if (!ts || !parts.h1 || Math.abs(now / 1000 - ts) > 300) return false;
  return safeEqual(await hmacHex(secret, `${parts.ts}:${body}`), parts.h1.toLowerCase());
}

export async function handlePaddleWebhook(request, env, fetchFn = fetch, now = Date.now()) {
  const raw = await request.text();
  if (!env.PADDLE_WEBHOOK_SECRET || !(await verifyPaddleSignature(env.PADDLE_WEBHOOK_SECRET, raw, request.headers.get("Paddle-Signature"), now))) {
    return json(403, { error: "bad signature" });
  }
  let event;
  try { event = JSON.parse(raw); } catch { return json(400, { error: "bad json" }); }
  if (event.event_type !== "transaction.completed") return json(200, { ignored: event.event_type });
  const id = event.data?.id;
  if (typeof id !== "string" || !/^[A-Za-z0-9_-]{1,100}$/.test(id)) return json(400, { error: "bad id" });
  const tres = await fetchFn(`${paddleBase(env)}/transactions/${id}`, { headers: { Authorization: `Bearer ${env.PADDLE_API_KEY}` } });
  if (!tres.ok) return json(502, { error: "transaction lookup failed" });
  const t = (await tres.json()).data || {};
  if (t.status !== "completed" && t.status !== "paid") return json(200, { ignored: `status ${t.status}` });
  if (String(t.currency_code).toUpperCase() !== "USD") return json(200, { ignored: "currency" });
  const meta = t.custom_data || {};
  if (!meta.ws || !(meta.plan in PLAN_LABEL) || !(meta.period in PERIOD_LABEL)) return json(200, { ignored: "not a jeeb transaction" });
  const total = Number(t.details?.totals?.total || 0);
  const expected = Number(meta.amount || 0);
  if (!(expected > 0 && total >= expected)) return json(200, { ignored: "amount mismatch" });
  return applyPayment(env, fetchFn, now, {
    id, meta: { ...meta, launch: "0" }, amount: total, fees: Number(t.details?.totals?.fee || 0), currency: "usd",
    method: "paddle", livemode: env.PADDLE_MODE === "live",
  });
}

// ── Push notifications (FCM) ─────────────────────────────────────────────────
// The apps write notification documents themselves (security rules check them), then ask this server to
// deliver them as push messages, so they arrive even when the app is closed. Data-only, high priority:
// the app shows them itself (heads-up), with the same id as its in-app listener (no duplicates).

const PUSH_MAX_AGE_MS = 10 * 60_000;
const OWNER_CHANNEL = "jeeb_admin_support";
const strData = (o) => Object.fromEntries(Object.entries(o).filter(([, v]) => v !== null && v !== undefined).map(([k, v]) => [k, String(v)]));

/**
 * Sends one FCM message. Returns { ok, gone, error }. The message carries a "notification" block, so
 * Android itself shows it (heads-up channel) even when the app is closed or its process can't start
 * (battery savers drop data-only messages); tag = id, so the in-app copy replaces it, never doubles it.
 */
async function fcmSend(env, fetchFn, target, data, channel = "jeeb_alerts") {
  const message = {
    ...target,
    data,
    notification: { title: data.title || "جيب", body: data.body || "" },
    android: {
      priority: "HIGH", ttl: "86400s",
      notification: {
        channel_id: channel, tag: data.id, sound: "default", default_vibrate_timings: true,
        notification_priority: "PRIORITY_HIGH", visibility: "PRIVATE", icon: "ic_notification", color: "#1D3FBF",
      },
    },
  };
  const res = await fetchFn(`https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`, {
    method: "POST",
    headers: { Authorization: `Bearer ${await googleToken(env, fetchFn)}`, "Content-Type": "application/json" },
    body: JSON.stringify({ message }),
  });
  if (res.ok) return { ok: true };
  const text = await res.text();
  const gone = res.status === 404 || /UNREGISTERED|registration token is not a valid/i.test(text);
  let error = `${res.status}`;
  try { const e = JSON.parse(text).error; error = `${res.status} ${e.status || ""} ${e.message || ""}`.trim(); } catch { /* keep status */ }
  console.log("fcm", gone ? "gone" : "error", error);
  return { ok: false, gone, error };
}

async function sendToTokens(env, fetchFn, fs, tokens, data, channel) {
  // All phones at once: a shop's members get it in the same second.
  const results = await Promise.all(tokens.map(async (t) => {
    const r = await fcmSend(env, fetchFn, { token: t.token }, data, channel);
    if (!r.ok && r.gone && t.path) await fs.remove(t.path);
    return r;
  }));
  return { sent: results.filter((r) => r.ok).length, errors: results.filter((r) => !r.ok && !r.gone).map((r) => r.error) };
}

/** POST /notify {paths: ["users/<uid>/notifications/<id>", ...]} — notifications the caller just wrote. */
export async function handleNotify(request, env, fetchFn = fetch, now = Date.now()) {
  const caller = await verifyIdToken(env, fetchFn, bearer(request));
  if (!caller) return json(401, { error: "سجّل الدخول" });
  const body = await request.json().catch(() => ({}));
  const paths = Array.isArray(body.paths) ? [...new Set(body.paths.map(String))].slice(0, 50) : [];
  const fs = new Firestore(env, fetchFn);
  // Every recipient in parallel (one shop = one request), each checked on its own.
  const counts = await Promise.all(paths.map(async (path) => {
    const m = /^users\/([A-Za-z0-9_-]{1,128})\/notifications\/([A-Za-z0-9_-]{1,128})$/.exec(String(path));
    if (!m) return 0;
    const [, to, id] = m;
    const [n, user, tokenDocs] = await Promise.all([fs.get(path), fs.get(`users/${to}`), fs.list(`users/${to}/fcmTokens`)]);
    // Only the sender may trigger a push, once, shortly after writing it.
    if (!n || n.senderUid !== caller || n.pushedAt || !n.createdAt || now - n.createdAt > PUSH_MAX_AGE_MS) return 0;
    const prefs = (user || {}).notificationPrefs || {};
    if (prefs.enabled === false || (n.type && prefs[n.type] === false)) return 0;
    const tokens = tokenDocs.map((d) => ({ token: d.data.token || d.id, path: `users/${to}/fcmTokens/${d.id}` }));
    const [r] = await Promise.all([
      sendToTokens(env, fetchFn, fs, tokens, strData({ id, title: n.title, body: n.body, type: n.type, workspaceId: n.workspaceId, listId: n.listId })),
      fs.commit([updateWrite(fs, path, { pushedAt: new Date(now) })]),
    ]);
    return r.sent;
  }));
  const sent = counts.reduce((a, b) => a + b, 0);
  return json(200, { sent });
}

/** POST /notify-owner — the caller just wrote to support: tell the owner's devices (admin app). */
export async function handleNotifyOwner(request, env, fetchFn = fetch, now = Date.now()) {
  const caller = await verifyIdToken(env, fetchFn, bearer(request));
  if (!caller) return json(401, { error: "سجّل الدخول" });
  const fs = new Firestore(env, fetchFn);
  const t = await fs.get(`support/${caller}`);
  if (!t || t.lastFrom !== "user" || !t.lastAt || now - t.lastAt > PUSH_MAX_AGE_MS || (t.ownerPushedAt && t.ownerPushedAt >= t.lastAt)) {
    return json(200, { sent: 0 });
  }
  const devices = (await fs.list("ownerDevices")).map((d) => ({ token: d.data.token || d.id, path: `ownerDevices/${d.id}` }));
  const { sent } = await sendToTokens(env, fetchFn, fs, devices, strData({
    id: `sup_${caller}`, title: `💬 @${t.username || "مستخدم"}`, body: t.lastText, type: "support", uid: caller, open_chat_uid: caller,
  }), OWNER_CHANNEL);
  await fs.commit([updateWrite(fs, `support/${caller}`, { ownerPushedAt: new Date(now) })]);
  return json(200, { sent });
}

/** POST /announce {id, title, body} — owner only: push to every app (topic "all"). */
export async function handleAnnounce(request, env, fetchFn = fetch) {
  const u = await lookupUser(env, fetchFn, bearer(request));
  if (!u || !u.emailVerified || !u.email) return json(401, { error: "سجّل الدخول" });
  const fs = new Firestore(env, fetchFn);
  if (!(await fs.get(`owners/${u.email}`))) return json(403, { error: "للمالك فقط" });
  const b = await request.json().catch(() => ({}));
  if (!/^ann_[0-9]{6,20}$/.test(String(b.id)) || !b.title) return json(400, { error: "bad request" });
  const r = await fcmSend(env, fetchFn, { topic: "all" }, strData({ id: b.id, title: String(b.title).slice(0, 160), body: String(b.body || "").slice(0, 600), type: "announcement" }));
  return json(r.ok ? 200 : 502, { sent: r.ok, error: r.error });
}

/**
 * POST /push-test {target: "me" | "owner", delaySec} — diagnostics from the app's settings: sends a test
 * notification to the caller's own phones (or, for the owner, to the owner-app phones) after a few
 * seconds (time to close the app) and reports exactly what happened.
 */
export async function handlePushTest(request, env, fetchFn = fetch, sleep = (ms) => new Promise((r) => setTimeout(r, ms))) {
  const u = await lookupUser(env, fetchFn, bearer(request));
  if (!u) return json(401, { error: "سجّل الدخول" });
  const b = await request.json().catch(() => ({}));
  const fs = new Firestore(env, fetchFn);
  let tokens; let channel = "jeeb_alerts";
  if (b.target === "owner") {
    if (!u.emailVerified || !(await fs.get(`owners/${u.email}`))) return json(403, { error: "للمالك فقط" });
    tokens = (await fs.list("ownerDevices")).map((d) => ({ token: d.data.token || d.id, path: `ownerDevices/${d.id}` }));
    channel = OWNER_CHANNEL;
  } else {
    tokens = (await fs.list(`users/${u.uid}/fcmTokens`)).map((d) => ({ token: d.data.token || d.id, path: `users/${u.uid}/fcmTokens/${d.id}` }));
  }
  if (!tokens.length) return json(200, { sent: 0, devices: 0, errors: ["لا يوجد أي هاتف مسجّل"] });
  const delay = Math.min(Math.max(Number(b.delaySec) || 0, 0), 15);
  if (delay) await sleep(delay * 1000);
  const r = await sendToTokens(env, fetchFn, fs, tokens, strData({
    id: `test_${Date.now()}`, title: "جيب ✅", body: "وصل الإشعار من الخادم: الإشعارات تعمل حتى والتطبيق مغلق.", type: "test",
  }), channel);
  return json(200, { ...r, devices: tokens.length });
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    try {
      if (request.method === "POST" && pathname === "/checkout") return await handleCheckout(request, env);
      if (request.method === "POST" && pathname === "/webhook") return await handleWebhook(request, env);
      if (request.method === "POST" && pathname === "/paddle-webhook") return await handlePaddleWebhook(request, env);
      if (request.method === "POST" && pathname === "/notify") return await handleNotify(request, env);
      if (request.method === "POST" && pathname === "/notify-owner") return await handleNotifyOwner(request, env);
      if (request.method === "POST" && pathname === "/announce") return await handleAnnounce(request, env);
      if (request.method === "POST" && pathname === "/push-test") return await handlePushTest(request, env);
      if (request.method === "GET" && (pathname === "/" || pathname === "/health")) return new Response("ok");
      return json(404, { error: "not found" });
    } catch (e) {
      console.log("error", pathname, e && e.stack || e);
      return json(500, { error: "خطأ في الخادم، حاول بعد قليل" });
    }
  },
};

// Run: cd billing && npm test   (no dependencies)
import test from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync } from "node:crypto";
import {
  DAY_MS, computeGrant, fromValue, handleCheckout, handleWebhook, hmacHex, mergeConfig, metadataOf, price,
} from "../src/worker.js";

const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
const env = {
  FIREBASE_PROJECT_ID: "demo-jeeb", FIREBASE_WEB_API_KEY: "web-key", CHARGILY_MODE: "test",
  CHARGILY_SECRET_KEY: "test_sk_secret",
  GOOGLE_SERVICE_ACCOUNT: JSON.stringify({ client_email: "billing@demo.iam.gserviceaccount.com", private_key: privateKey.export({ type: "pkcs8", format: "pem" }) }),
};
const NOW = Date.parse("2026-12-12T10:00:00Z");
const cfg = mergeConfig(null);

test("prices: launch, lock-in, partner discount", () => {
  assert.equal(price(cfg, "trader", "month", {}), 290);
  assert.equal(price(cfg, "trader", "year", {}), 1900);
  assert.equal(price(mergeConfig({ launch: { used: 100 } }), "trader", "year", {}), 2900);
  assert.equal(price(mergeConfig({ launch: { used: 100 } }), "trader", "year", { launchLocked: true }), 1900);
  assert.equal(price(cfg, "trader", "month", { partnerCode: "GROS16" }), 261);
  assert.equal(price(cfg, "business", "year", {}), 7900);
  assert.equal(price(mergeConfig({ prices: { trader: { month: 190 } } }), "trader", "month", {}), 190);
  assert.throws(() => price(cfg, "gold", "year", {}));
  // owner's sale: 30 % until a date, combined with the partner discount
  const sale = mergeConfig({ sale: { pct: 30, until: NOW + DAY_MS } });
  assert.equal(price(sale, "trader", "month", {}, NOW), 203);
  assert.equal(price(sale, "trader", "month", { partnerCode: "G" }, NOW), 183);
  assert.equal(price(sale, "trader", "month", {}, NOW + 2 * DAY_MS), 290);
});

test("grant: trial days kept, referral bonus once, upgrades start now", () => {
  const trial = { plan: "trader", planUntil: NOW + 10 * DAY_MS, trial: true };
  assert.equal(computeGrant({ now: NOW, plan: "trader", period: "month", ws: trial }).update.planUntil, NOW + 40 * DAY_MS);
  assert.equal(computeGrant({ now: NOW, plan: "business", period: "month", ws: trial }).update.planUntil, NOW + 30 * DAY_MS);
  const g = computeGrant({ now: NOW, plan: "trader", period: "year", ws: { referredBy: "FRIEND" }, referrer: { plan: "free" }, launch: true });
  assert.equal(g.update.planUntil, NOW + 395 * DAY_MS);
  assert.deepEqual(g.referrerUpdate, { plan: "trader", planUntil: NOW + 30 * DAY_MS });
  assert.equal(g.countLaunch, true);
  const again = computeGrant({ now: NOW, plan: "trader", period: "year", ws: { referredBy: "FRIEND", paidOnce: true, launchLocked: true }, referrer: { plan: "free" }, launch: true });
  assert.equal(again.referrerUpdate, null);
  assert.equal(again.countLaunch, false);
  const active = computeGrant({ now: NOW, plan: "trader", period: "month", ws: { referredBy: "F" }, referrer: { plan: "business", planUntil: NOW + DAY_MS } });
  assert.deepEqual(active.referrerUpdate, { planUntil: NOW + 31 * DAY_MS });
});

test("metadata in either shape", () => {
  assert.deepEqual(metadataOf([{ key: "ws", value: "w1" }]), { ws: "w1" });
  assert.deepEqual(metadataOf({ ws: "w1" }), { ws: "w1" });
  assert.deepEqual(metadataOf(null), {});
});

// ── fake Google + Chargily ───────────────────────────────────────────────────
function fakeCloud(docs) {
  const store = new Map(Object.entries(docs));
  const checkouts = new Map();
  const calls = [];
  const root = `projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/`;
  const toFs = (o) => {
    const v = (x) => x === null ? { nullValue: null } : typeof x === "boolean" ? { booleanValue: x } : typeof x === "number" ? { integerValue: String(x) } : typeof x === "string" ? { stringValue: x } : { mapValue: { fields: toFs(x) } };
    return Object.fromEntries(Object.entries(o).map(([k, x]) => [k, v(x)]));
  };
  const ok = (body) => new Response(JSON.stringify(body), { status: 200 });
  const fetchFn = async (url, init = {}) => {
    calls.push(url);
    if (url.startsWith("https://oauth2.googleapis.com/token")) return ok({ access_token: "ya29", expires_in: 3600 });
    if (url.startsWith("https://identitytoolkit")) {
      const { idToken } = JSON.parse(init.body);
      return idToken.startsWith("good-") ? ok({ users: [{ localId: idToken.slice(5) }] }) : new Response("{}", { status: 400 });
    }
    if (url === "https://pay.chargily.net/test/api/v2/checkouts") {
      assert.equal(init.headers.Authorization, "Bearer test_sk_secret");
      const b = JSON.parse(init.body);
      const id = `chk_${checkouts.size + 1}`;
      checkouts.set(id, { id, status: "pending", amount: b.amount, fees: 0, metadata: b.metadata, payment_method: b.payment_method, livemode: false });
      return ok({ id, checkout_url: `https://pay.chargily.dz/test/checkouts/${id}/pay` });
    }
    if (url.startsWith("https://pay.chargily.net/test/api/v2/checkouts/")) {
      const c = checkouts.get(url.split("/").pop());
      return c ? ok(c) : new Response("{}", { status: 404 });
    }
    if (url.endsWith(":commit")) {
      const { writes } = JSON.parse(init.body);
      const next = new Map([...store].map(([k, v]) => [k, structuredClone(v)]));
      for (const w of writes) {
        if (w.update) {
          const path = w.update.name.slice(root.length);
          const exists = next.has(path);
          if (w.currentDocument?.exists === false && exists) return new Response('{"error":{"status":"FAILED_PRECONDITION"}}', { status: 400 });
          if (w.currentDocument?.exists === true && !exists) return new Response('{"error":{"status":"NOT_FOUND"}}', { status: 404 });
          const fields = fromValue({ mapValue: { fields: w.update.fields } });
          next.set(path, { ...(next.get(path) || {}), ...fields });
        } else if (w.transform) {
          const path = w.transform.document.slice(root.length);
          const d = next.get(path) || {};
          for (const t of w.transform.fieldTransforms) {
            const [a, b] = t.fieldPath.split(".");
            d[a] = d[a] || {}; d[a][b] = (d[a][b] || 0) + Number(t.increment.integerValue);
          }
          next.set(path, d);
        }
      }
      store.clear(); for (const [k, v] of next) store.set(k, v);
      return ok({});
    }
    if (url.includes("firestore.googleapis.com")) {
      const path = decodeURIComponent(url.split("/documents/")[1]);
      const d = store.get(path);
      if (!d) return new Response("{}", { status: 404 });
      const enc = (x) => {
        const o = {};
        for (const [k, v] of Object.entries(x)) {
          if (typeof v === "number" && k === "planUntil") o[k] = { timestampValue: new Date(v).toISOString() };
          else o[k] = toFs({ [k]: v })[k];
        }
        return o;
      };
      return ok({ fields: enc(d) });
    }
    throw new Error(`unexpected fetch ${url}`);
  };
  const pay = (id) => { checkouts.get(id).status = "paid"; };
  return { store, fetchFn, pay, calls };
}

const req = (url, body, headers = {}) => new Request(`https://billing.example.workers.dev${url}`, { method: "POST", body: typeof body === "string" ? body : JSON.stringify(body), headers });
async function signed(event) {
  const raw = JSON.stringify(event);
  return req("/webhook", raw, { signature: await hmacHex(env.CHARGILY_SECRET_KEY, raw) });
}

test("checkout → paid webhook grants the plan, referral and partner commission exactly once", async () => {
  const cloud = fakeCloud({
    "workspaces/w1": { name: "محل", plan: "trader", planUntil: NOW + 5 * DAY_MS, trial: true, referredBy: "FRIEND" },
    "workspaces/w1/members/u1": { role: "admin", status: "active" },
    "workspaces/w1/members/u2": { role: "member", status: "active" },
    "workspaces/w2": { name: "صديق" },
    "referralCodes/FRIEND": { ws: "w2" },
    "config/billing": { launch: { total: 100, used: 7 } },
  });
  // members can't buy, bad tokens are rejected
  assert.equal((await handleCheckout(req("/checkout", { ws: "w1", plan: "trader", period: "year" }, { Authorization: "Bearer good-u2" }), env, cloud.fetchFn)).status, 403);
  assert.equal((await handleCheckout(req("/checkout", { ws: "w1", plan: "trader", period: "year" }, { Authorization: "Bearer bad" }), env, cloud.fetchFn)).status, 401);
  assert.equal((await handleCheckout(req("/checkout", { ws: "w1", plan: "gold", period: "year" }, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn)).status, 400);

  const res = await handleCheckout(req("/checkout", { ws: "w1", plan: "trader", period: "year", method: "cib" }, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn);
  assert.equal(res.status, 200);
  const { url, id, amount } = await res.json();
  assert.equal(amount, 1900);
  assert.match(url, /^https:\/\/pay\.chargily\.dz\//);

  // a forged webhook is refused; a webhook for an unpaid checkout changes nothing
  const forged = req("/webhook", JSON.stringify({ type: "checkout.paid", data: { id } }), { signature: "00" });
  assert.equal((await handleWebhook(forged, env, cloud.fetchFn, NOW)).status, 403);
  await handleWebhook(await signed({ type: "checkout.paid", data: { id } }), env, cloud.fetchFn, NOW);
  assert.equal(cloud.store.get("workspaces/w1").paidOnce, undefined);

  cloud.pay(id);
  const ok = await handleWebhook(await signed({ type: "checkout.paid", data: { id } }), env, cloud.fetchFn, NOW);
  assert.deepEqual((await ok.json()).ok, true);
  const w1 = cloud.store.get("workspaces/w1");
  assert.equal(w1.plan, "trader");
  assert.equal(w1.paidOnce, true);
  assert.equal(w1.trial, false);
  assert.equal(w1.launchLocked, true);
  // 5 trial days kept + 365 + 30 referral bonus
  assert.equal(w1.planUntil, NOW + 400 * DAY_MS);
  assert.equal(cloud.store.get("workspaces/w2").plan, "trader");
  assert.equal(cloud.store.get("workspaces/w2").planUntil, NOW + 30 * DAY_MS);
  assert.equal(cloud.store.get("config/billing").launch.used, 8);
  assert.equal(cloud.store.get(`payments/${id}`).amount, 1900);

  // Chargily retries the webhook: nothing changes
  const dup = await handleWebhook(await signed({ type: "checkout.paid", data: { id } }), env, cloud.fetchFn, NOW + 1000);
  assert.equal((await dup.json()).duplicate, true);
  assert.equal(cloud.store.get("workspaces/w1").planUntil, NOW + 400 * DAY_MS);
  assert.equal(cloud.store.get("config/billing").launch.used, 8);
});

test("partner code: discounted price and recorded commission", async () => {
  const cloud = fakeCloud({
    "workspaces/w3": { name: "محل", partnerCode: "GROS16" },
    "workspaces/w3/members/u3": { role: "admin", status: "active" },
    "partners/GROS16": { name: "جملة", rate: 0.2, active: true },
  });
  const res = await handleCheckout(req("/checkout", { ws: "w3", plan: "business", period: "month" }, { Authorization: "Bearer good-u3" }), env, cloud.fetchFn);
  const { id, amount } = await res.json();
  assert.equal(amount, 711); // 790 − 10 %
  cloud.pay(id);
  await handleWebhook(await signed({ type: "checkout.paid", data: { id } }), env, cloud.fetchFn, NOW);
  assert.equal(cloud.store.get("workspaces/w3").plan, "business");
  assert.equal(cloud.store.get("workspaces/w3").planUntil, NOW + 30 * DAY_MS);
  assert.deepEqual(
    { commission: cloud.store.get(`partners/GROS16/earnings/${id}`).commission, paid: cloud.store.get(`partners/GROS16/earnings/${id}`).paid },
    { commission: 142, paid: false },
  );
});

test("other events are acknowledged and ignored", async () => {
  const cloud = fakeCloud({});
  const r = await handleWebhook(await signed({ type: "checkout.failed", data: { id: "x" } }), env, cloud.fetchFn, NOW);
  assert.equal(r.status, 200);
});

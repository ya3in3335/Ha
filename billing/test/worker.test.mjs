// Run: cd billing && npm test   (no dependencies)
import test from "node:test";
import assert from "node:assert/strict";
import { generateKeyPairSync } from "node:crypto";
import {
  DAY_MS, computeGrant, fromValue, handleAnnounce, handleCheckout, handleNotify, handleNotifyOwner, handlePushTest, handlePaddleWebhook, handleWebhook, hmacHex, mergeConfig, metadataOf, price,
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
  const pushes = [];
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
      if (idToken === "owner") return ok({ users: [{ localId: "own", email: "Boss@Example.com", emailVerified: true }] });
      return idToken.startsWith("good-") ? ok({ users: [{ localId: idToken.slice(5), email: "x@y.z", emailVerified: true }] }) : new Response("{}", { status: 400 });
    }
    if (url.startsWith("https://fcm.googleapis.com/")) {
      const m = JSON.parse(init.body).message;
      if (m.token === "dead") return new Response('{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}', { status: 404 });
      pushes.push(m);
      return ok({ name: "msg" });
    }
    if (init.method === "DELETE") { store.delete(decodeURIComponent(url.split("/documents/")[1])); return ok({}); }
    if (url.includes("?pageSize=")) {
      const col = decodeURIComponent(url.split("/documents/")[1].split("?")[0]);
      const documents = [...store].filter(([k]) => k.startsWith(col + "/") && !k.slice(col.length + 1).includes("/"))
        .map(([k, v]) => ({ name: root + k, fields: toFs(v) }));
      return ok({ documents });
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
    if (url === "https://sandbox-api.paddle.com/transactions") {
      assert.equal(init.headers.Authorization, "Bearer pdl_sdbx_apikey_x");
      const b = JSON.parse(init.body);
      const id = `txn_${checkouts.size + 1}`;
      checkouts.set(id, { id, status: "ready", currency_code: "USD", custom_data: b.custom_data, details: { totals: { total: b.items[0].price.unit_price.amount, fee: "70" } } });
      return ok({ data: { id, checkout: { url: `https://jeeb.example/pay?_ptxn=${id}` } } });
    }
    if (url.startsWith("https://sandbox-api.paddle.com/transactions/")) {
      const c = checkouts.get(url.split("/").pop());
      return c ? ok({ data: c }) : new Response("{}", { status: 404 });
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
          if (typeof v === "number" && ["planUntil", "createdAt", "lastAt", "pushedAt", "ownerPushedAt"].includes(k)) o[k] = { timestampValue: new Date(v).toISOString() };
          else o[k] = toFs({ [k]: v })[k];
        }
        return o;
      };
      return ok({ fields: enc(d) });
    }
    throw new Error(`unexpected fetch ${url}`);
  };
  const pay = (id) => { const c = checkouts.get(id); c.status = id.startsWith("txn_") ? "completed" : "paid"; };
  return { store, fetchFn, pay, calls, pushes };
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

test("USD through Paddle: priced in cents, signed webhook grants once", async () => {
  const penv = { ...env, PADDLE_API_KEY: "pdl_sdbx_apikey_x", PADDLE_WEBHOOK_SECRET: "pdl_ntfset_secret" };
  const cloud = fakeCloud({
    "workspaces/w9": { name: "Shop Paris" },
    "workspaces/w9/members/u9": { role: "admin", status: "active" },
    "config/billing": { usdEnabled: true },
  });
  const res = await handleCheckout(req("/checkout", { ws: "w9", plan: "trader", period: "year", method: "paddle" }, { Authorization: "Bearer good-u9" }), penv, cloud.fetchFn);
  const { id, amount, currency, url } = await res.json();
  assert.deepEqual([amount, currency], [3900, "usd"]); // no DZD launch price in dollars
  assert.match(url, /_ptxn=txn_/);
  cloud.pay(id);
  const raw = JSON.stringify({ event_type: "transaction.completed", data: { id } });
  const ts = Math.floor(Date.now() / 1000);
  const sig = `ts=${ts};h1=${await hmacHex("pdl_ntfset_secret", `${ts}:${raw}`)}`;
  const bad = new Request("https://b.example/paddle-webhook", { method: "POST", body: raw, headers: { "Paddle-Signature": `ts=${ts};h1=00` } });
  assert.equal((await handlePaddleWebhook(bad, penv, cloud.fetchFn)).status, 403);
  const good = () => new Request("https://b.example/paddle-webhook", { method: "POST", body: raw, headers: { "Paddle-Signature": sig } });
  const r = await handlePaddleWebhook(good(), penv, cloud.fetchFn);
  assert.equal((await r.json()).ok, true);
  assert.equal(cloud.store.get("workspaces/w9").plan, "trader");
  assert.equal(cloud.store.get(`payments/${id}`).currency, "usd");
  assert.equal((await (await handlePaddleWebhook(good(), penv, cloud.fetchFn)).json()).duplicate, true);
  // USD disabled by the owner → refused
  const off = fakeCloud({ "workspaces/w9": { name: "x" }, "workspaces/w9/members/u9": { role: "admin", status: "active" } });
  assert.equal((await handleCheckout(req("/checkout", { ws: "w9", plan: "trader", period: "year", method: "paddle" }, { Authorization: "Bearer good-u9" }), penv, off.fetchFn)).status, 503);
});

// ── push notifications ───────────────────────────────────────────────────────
test("notify: only the sender, once, recent, respecting the recipient's prefs; dead tokens removed", async () => {
  const cloud = fakeCloud({
    "users/u2": { notificationPrefs: { enabled: true, itemAdded: true, listCompleted: false } },
    "users/u2/fcmTokens/t1": { token: "t1" },
    "users/u2/fcmTokens/dead": { token: "dead" },
    "users/u2/notifications/n1": { type: "itemAdded", title: "سكر", body: "أضاف", workspaceId: "w1", listId: "l1", senderUid: "u1", createdAt: NOW - 1000 },
    "users/u2/notifications/n2": { type: "listCompleted", title: "x", body: "", workspaceId: "w1", senderUid: "u1", createdAt: NOW },
    "users/u2/notifications/n3": { type: "itemAdded", title: "old", body: "", workspaceId: "w1", senderUid: "u1", createdAt: NOW - 3600_000 },
    "users/u2/notifications/n4": { type: "itemAdded", title: "forged", body: "", workspaceId: "w1", senderUid: "u9", createdAt: NOW },
  });
  const paths = ["users/u2/notifications/n1", "users/u2/notifications/n2", "users/u2/notifications/n3", "users/u2/notifications/n4", "workspaces/w1"];
  assert.equal((await handleNotify(req("/notify", { paths }, { Authorization: "Bearer bad" }), env, cloud.fetchFn, NOW)).status, 401);
  const res = await handleNotify(req("/notify", { paths }, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn, NOW);
  assert.equal((await res.json()).sent, 1);
  assert.equal(cloud.pushes.length, 1);
  assert.deepEqual(cloud.pushes[0].data, { id: "n1", title: "سكر", body: "أضاف", type: "itemAdded", workspaceId: "w1", listId: "l1" });
  assert.equal(cloud.pushes[0].android.priority, "HIGH");
  // shown by Android itself even if the app can't start; same tag as the in-app copy
  assert.deepEqual(cloud.pushes[0].notification, { title: "سكر", body: "أضاف" });
  assert.equal(cloud.pushes[0].android.notification.channel_id, "jeeb_alerts");
  assert.equal(cloud.pushes[0].android.notification.tag, "n1");
  assert.equal(cloud.store.has("users/u2/fcmTokens/dead"), false);
  assert.ok(cloud.store.get("users/u2/notifications/n1").pushedAt);
  // asking again sends nothing
  await handleNotify(req("/notify", { paths }, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn, NOW);
  assert.equal(cloud.pushes.length, 1);
});

test("notify-owner: a new support message reaches the owner's devices once", async () => {
  const cloud = fakeCloud({
    "support/u1": { uid: "u1", username: "ali", lastText: "فعّل لي", lastFrom: "user", lastAt: NOW - 500 },
    "support/u2": { uid: "u2", username: "b", lastText: "رد", lastFrom: "owner", lastAt: NOW },
    "ownerDevices/d1": { token: "d1" },
  });
  const r = await handleNotifyOwner(req("/notify-owner", {}, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn, NOW);
  assert.equal((await r.json()).sent, 1);
  assert.equal(cloud.pushes[0].data.type, "support");
  assert.equal(cloud.pushes[0].data.uid, "u1");
  assert.equal(cloud.pushes[0].android.notification.channel_id, "jeeb_admin_support");
  assert.equal(cloud.pushes[0].notification.title, "💬 @ali");
  assert.equal(cloud.pushes[0].data.body, "فعّل لي");
  await handleNotifyOwner(req("/notify-owner", {}, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn, NOW);
  await handleNotifyOwner(req("/notify-owner", {}, { Authorization: "Bearer good-u2" }), env, cloud.fetchFn, NOW);
  assert.equal(cloud.pushes.length, 1);
});

test("announce: owner only, to the 'all' topic", async () => {
  const cloud = fakeCloud({ "owners/boss@example.com": { email: "boss@example.com" } });
  const body = { id: "ann_1765530000000", title: "جديد", body: "ميزة" };
  assert.equal((await handleAnnounce(req("/announce", body, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn)).status, 403);
  assert.equal((await handleAnnounce(req("/announce", { ...body, id: "x" }, { Authorization: "Bearer owner" }), env, cloud.fetchFn)).status, 400);
  assert.equal((await handleAnnounce(req("/announce", body, { Authorization: "Bearer owner" }), env, cloud.fetchFn)).status, 200);
  assert.equal(cloud.pushes.length, 1);
  assert.equal(cloud.pushes[0].topic, "all");
  assert.equal(cloud.pushes[0].data.type, "announcement");
});

test("push-test: reports devices, Google errors, and checks the owner", async () => {
  const cloud = fakeCloud({
    "users/u1/fcmTokens/t1": { token: "t1" },
    "owners/boss@example.com": { email: "boss@example.com" },
    "ownerDevices/d1": { token: "d1" },
  });
  const noSleep = async () => {};
  const r1 = await (await handlePushTest(req("/push-test", { delaySec: 5 }, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn, noSleep)).json();
  assert.deepEqual(r1, { sent: 1, errors: [], devices: 1 });
  const r2 = await (await handlePushTest(req("/push-test", {}, { Authorization: "Bearer good-u9" }), env, cloud.fetchFn, noSleep)).json();
  assert.equal(r2.devices, 0);
  assert.equal((await handlePushTest(req("/push-test", { target: "owner" }, { Authorization: "Bearer good-u1" }), env, cloud.fetchFn, noSleep)).status, 403);
  const r3 = await (await handlePushTest(req("/push-test", { target: "owner" }, { Authorization: "Bearer owner" }), env, cloud.fetchFn, noSleep)).json();
  assert.equal(r3.sent, 1);
  assert.equal(cloud.pushes.at(-1).token, "d1");
});

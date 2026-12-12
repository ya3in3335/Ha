// Jeeb — owner panel. Plain JS + Firebase Web SDK, no build step.
// Access is decided by Firestore rules: only a verified Google email listed in owners/{email}.
import { initializeApp } from "https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js";
import {
  getAuth, onAuthStateChanged, signInWithPopup, signInWithRedirect, signOut, GoogleAuthProvider,
  connectAuthEmulator, signInWithCredential,
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js";
import {
  getFirestore, connectFirestoreEmulator, doc, getDoc, getDocs, setDoc, updateDoc, collection, query, where,
  orderBy, limit, writeBatch, serverTimestamp, Timestamp, increment, getCountFromServer,
} from "https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js";

const DAY = 86_400_000;
const LIFETIME = Date.parse("2100-01-01T00:00:00Z");
const PLAN = { free: "مجاني", trader: "تاجر", business: "أعمال" };
const PERIOD = { month: "شهر", year: "عام" };
const $ = (s, el = document) => el.querySelector(s);
const esc = (v) => String(v ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const ms = (v) => (v && typeof v.toMillis === "function" ? v.toMillis() : typeof v === "number" ? v : null);
const fmtDate = (t) => (t ? new Date(t).toLocaleDateString("ar-DZ", { year: "numeric", month: "short", day: "numeric" }) : "—");
const money = (amount, currency) => (currency === "usd" ? `$${(amount / 100).toFixed(amount % 100 ? 2 : 0)}` : `${Number(amount || 0).toLocaleString("fr-DZ")} دج`);

function toast(text) {
  const t = $("#toast"); t.textContent = text; t.classList.add("on");
  clearTimeout(toast.timer); toast.timer = setTimeout(() => t.classList.remove("on"), 3200);
}
async function act(btn, fn) {
  if (btn) btn.disabled = true;
  try { await fn(); } catch (e) { console.error(e); toast(e.code === "permission-denied" ? "مرفوض من قواعد الأمان" : `خطأ: ${e.message || e}`); }
  finally { if (btn) btn.disabled = false; }
}

// ── Firebase ────────────────────────────────────────────────────────────────
const params = new URLSearchParams(location.search);
const EMULATOR = params.has("emulator");
async function loadConfig() {
  if (EMULATOR) return { apiKey: "demo", projectId: params.get("project") || "demo-jeeb", authDomain: "localhost", appId: "demo" };
  for (const url of ["config.json", "/__/firebase/init.json"]) {
    try { const r = await fetch(url, { cache: "no-store" }); if (r.ok) return await r.json(); } catch { /* next */ }
  }
  throw new Error("لا توجد إعدادات Firebase للوحة (شغّل scripts/cloudshell-admin.sh)");
}
const app = initializeApp(await loadConfig());
const auth = getAuth(app);
const db = getFirestore(app);
if (EMULATOR) {
  connectAuthEmulator(auth, "http://127.0.0.1:9099", { disableWarnings: true });
  connectFirestoreEmulator(db, "127.0.0.1", 8080);
}
auth.languageCode = "ar";

// ── sign-in ─────────────────────────────────────────────────────────────────
const show = (id) => ["login", "denied", "app"].forEach((x) => $(`#${x}`).classList.toggle("hidden", x !== id));
$("#signin").onclick = async () => {
  $("#loginErr").textContent = "";
  try {
    if (EMULATOR) {
      const email = params.get("email") || "owner@example.com";
      await signInWithCredential(auth, GoogleAuthProvider.credential(JSON.stringify({ sub: email, email, email_verified: true })));
      return;
    }
    const p = new GoogleAuthProvider(); p.setCustomParameters({ prompt: "select_account" });
    try { await signInWithPopup(auth, p); } catch (e) {
      if (/popup/.test(e.code || "")) await signInWithRedirect(auth, p); else throw e;
    }
  } catch (e) { $("#loginErr").textContent = `تعذّر الدخول: ${e.code || e.message}`; }
};
$("#switch").onclick = () => signOut(auth);

onAuthStateChanged(auth, async (user) => {
  $("#who").innerHTML = "";
  if (!user) return show("login");
  $("#who").innerHTML = `<span class="ltr">${esc(user.email)}</span><button id="out">خروج</button>`;
  $("#out").onclick = () => signOut(auth);
  try {
    const own = await getDoc(doc(db, "owners", user.email));
    if (!own.exists()) return show("denied");
  } catch { return show("denied"); }
  show("app");
  openTab(location.hash.slice(1) || "dash");
});

// ── data helpers ────────────────────────────────────────────────────────────
const cache = { shops: null, users: new Map() };
async function shops(force = false) {
  if (!cache.shops || force) {
    const snap = await getDocs(query(collection(db, "workspaces"), limit(2000)));
    cache.shops = snap.docs.map((d) => ({ id: d.id, ...d.data() })).sort((a, b) => (ms(b.createdAt) || 0) - (ms(a.createdAt) || 0));
  }
  return cache.shops;
}
async function user(uid) {
  if (!uid) return null;
  if (!cache.users.has(uid)) {
    const s = await getDoc(doc(db, "users", uid)).catch(() => null);
    cache.users.set(uid, s?.exists() ? { uid, ...s.data() } : null);
  }
  return cache.users.get(uid);
}
async function billingConfig() {
  const s = await getDoc(doc(db, "config", "billing"));
  return s.exists() ? s.data() : {};
}
function effective(ws, now = Date.now()) {
  const until = ms(ws.planUntil);
  return ws.plan && ws.plan !== "free" && until && until > now ? ws.plan : "free";
}
function planBadges(ws) {
  const eff = effective(ws);
  const until = ms(ws.planUntil);
  let html = `<span class="badge b-${eff}">${PLAN[eff]}</span>`;
  if (eff !== "free" && ws.gift) html += ` <span class="badge b-gift">🎁 هدية</span>`;
  else if (eff !== "free" && ws.trial) html += ` <span class="badge b-trial">تجربة</span>`;
  else if (eff !== "free" && ws.paidOnce) html += ` <span class="badge b-ok">مدفوع</span>`;
  if (eff !== "free") html += ` <span class="small muted">${until > LIFETIME - DAY ? "مدى الحياة" : `حتى ${fmtDate(until)}`}</span>`;
  return html;
}

// ── tabs ────────────────────────────────────────────────────────────────────
const views = { dash, shops: shopsView, users: usersView, offers, partners, payments, announce };
$("#tabs").onclick = (e) => { const t = e.target.closest("button")?.dataset.tab; if (t) openTab(t); };
async function openTab(name) {
  if (!views[name]) name = "dash";
  history.replaceState(null, "", `#${name}`);
  document.querySelectorAll("#tabs button").forEach((b) => b.classList.toggle("on", b.dataset.tab === name));
  const v = $("#view"); v.innerHTML = `<div class="empty">جارٍ التحميل…</div>`;
  try { await views[name](v); } catch (e) { console.error(e); v.innerHTML = `<div class="card err">تعذّر التحميل: ${esc(e.message || e)}</div>`; }
}

// ── dashboard ───────────────────────────────────────────────────────────────
async function dash(v) {
  const [all, usersCount, pays, pending, cfg] = await Promise.all([
    shops(true),
    getCountFromServer(collection(db, "users")).then((c) => c.data().count).catch(() => "—"),
    getDocs(query(collection(db, "payments"), orderBy("createdAt", "desc"), limit(1000))).then((s) => s.docs.map((d) => d.data())),
    getDocs(query(collection(db, "paymentRequests"), where("status", "==", "pending"))).then((s) => s.size),
    billingConfig(),
  ]);
  const by = { free: 0, trader: 0, business: 0 }; let gifts = 0, trials = 0;
  all.forEach((w) => { const e = effective(w); by[e]++; if (e !== "free" && w.gift) gifts++; else if (e !== "free" && w.trial) trials++; });
  const monthStart = new Date(); monthStart.setDate(1); monthStart.setHours(0, 0, 0, 0);
  const sum = (list, cur) => list.filter((p) => (p.currency || "dzd") === cur).reduce((a, p) => a + Number(p.amount || 0), 0);
  const thisMonth = pays.filter((p) => (ms(p.createdAt) || 0) >= monthStart.getTime());
  const launch = cfg.launch || {};
  v.innerHTML = `
    <div class="grid">
      <div class="stat"><b>${esc(usersCount)}</b><span>مستخدم</span></div>
      <div class="stat"><b>${all.length}</b><span>محل (مساحة عمل)</span></div>
      <div class="stat"><b>${by.trader + by.business - gifts - trials}</b><span>مشترك يدفع</span></div>
      <div class="stat"><b>${trials}</b><span>في التجربة</span></div>
      <div class="stat"><b>${gifts}</b><span>🎁 هدايا</span></div>
      <div class="stat"><b>${money(sum(thisMonth, "dzd"), "dzd")}</b><span>مداخيل هذا الشهر${sum(thisMonth, "usd") ? ` + ${money(sum(thisMonth, "usd"), "usd")}` : ""}</span></div>
      <div class="stat"><b>${money(sum(pays, "dzd"), "dzd")}</b><span>كل المداخيل${sum(pays, "usd") ? ` + ${money(sum(pays, "usd"), "usd")}` : ""}</span></div>
      <div class="stat"><b>${(launch.total ?? 100) - (launch.used ?? 0)}</b><span>أماكن سعر الإطلاق الباقية</span></div>
    </div>
    ${pending ? `<div class="card"><div class="spread"><div><h3>💳 ${pending} تحويل ينتظر التأكيد</h3><span class="muted small">BaridiMob / CCP</span></div><button class="btn primary" data-go="payments">تأكيد</button></div></div>` : ""}
    <div class="card"><h3>توزيع الخطط</h3>
      <div class="row"><span class="badge b-free">مجاني ${by.free}</span><span class="badge b-trader">تاجر ${by.trader}</span><span class="badge b-business">أعمال ${by.business}</span></div>
    </div>
    <div class="card"><h3>آخر المحلات</h3><div class="list">${all.slice(0, 6).map((w) => `<div class="item spread"><b>${esc(w.name)}</b><span>${planBadges(w)}</span></div>`).join("") || `<div class="empty">لا شيء بعد</div>`}</div></div>`;
  v.querySelector("[data-go]")?.addEventListener("click", () => openTab("payments"));
}

// ── shops ───────────────────────────────────────────────────────────────────
async function shopsView(v) {
  const all = await shops(true);
  v.innerHTML = `
    <div class="card row"><input id="q" placeholder="ابحث باسم المحل…" style="flex:1;margin:0">
      <select id="f" style="width:auto;margin:0"><option value="">الكل</option><option value="paid">مدفوع</option><option value="trial">تجربة</option><option value="gift">هدية</option><option value="free">مجاني</option></select></div>
    <div id="list"></div>`;
  const render = async () => {
    const q = $("#q").value.trim().toLowerCase(), f = $("#f").value;
    const list = all.filter((w) => {
      const e = effective(w);
      if (q && !String(w.name || "").toLowerCase().includes(q)) return false;
      if (f === "free") return e === "free";
      if (f === "gift") return e !== "free" && w.gift;
      if (f === "trial") return e !== "free" && w.trial && !w.gift;
      if (f === "paid") return e !== "free" && w.paidOnce && !w.gift;
      return true;
    }).slice(0, 150);
    const owners = await Promise.all(list.map((w) => user(w.ownerUid)));
    $("#list").innerHTML = list.map((w, i) => shopCard(w, owners[i])).join("") || `<div class="empty">لا توجد نتائج</div>`;
  };
  $("#q").oninput = render; $("#f").onchange = render;
  $("#list").onclick = (e) => shopAction(e, render);
  await render();
}
function shopCard(w, owner) {
  return `<div class="card" data-ws="${esc(w.id)}">
    <div class="spread"><div><h3>${esc(w.name)}</h3>
      <div class="small muted">المالك: ${owner ? `<span class="ltr">@${esc(owner.username)}</span> · <span class="ltr">${esc(owner.email)}</span>` : "—"} · أنشئ ${fmtDate(ms(w.createdAt))}</div>
      ${w.giftNote ? `<div class="small muted">🎁 ${esc(w.giftNote)}</div>` : ""}
      ${w.partnerCode ? `<div class="small muted">شريك: ${esc(w.partnerCode)}</div>` : ""}${w.referredBy ? `<div class="small muted">برمز: ${esc(w.referredBy)}</div>` : ""}
    </div><div>${planBadges(w)}</div></div>
    <div class="row" style="margin-top:10px">
      <button class="btn primary" data-a="gift">🎁 هدية / تمديد</button>
      <button class="btn" data-a="members">الأعضاء</button>
      ${effective(w) !== "free" ? `<button class="btn bad" data-a="free">إرجاع للمجاني</button>` : ""}
    </div><div class="members small"></div></div>`;
}
async function shopAction(e, rerender) {
  const btn = e.target.closest("button[data-a]"); if (!btn) return;
  const card = btn.closest("[data-ws]"); const id = card.dataset.ws;
  const w = cache.shops.find((x) => x.id === id);
  if (btn.dataset.a === "gift") {
    const res = await giftDialog(`المحل: ${w.name}`);
    if (res) await act(btn, async () => { await updateDoc(doc(db, "workspaces", id), giftFields(res)); Object.assign(w, giftLocal(res)); toast("🎁 تمّت الهدية"); await rerender(); });
  } else if (btn.dataset.a === "free") {
    if (!confirm(`إرجاع «${w.name}» للخطة المجانية؟`)) return;
    await act(btn, async () => {
      await updateDoc(doc(db, "workspaces", id), { plan: "free", planUntil: null, gift: false, updatedAt: serverTimestamp() });
      Object.assign(w, { plan: "free", planUntil: null, gift: false }); toast("رجع للمجاني"); await rerender();
    });
  } else if (btn.dataset.a === "members") {
    await act(btn, async () => {
      const s = await getDocs(collection(db, "workspaces", id, "members"));
      card.querySelector(".members").innerHTML = `<div class="list" style="margin-top:8px">${s.docs.map((d) => {
        const m = d.data(); return `<div class="item"><span class="ltr">@${esc(m.username)}</span> — ${m.role === "admin" ? "مسؤول" : "عضو"}</div>`;
      }).join("")}</div>`;
    });
  }
}

// ── gift dialog ─────────────────────────────────────────────────────────────
const dlg = $("#giftDlg");
dlg.querySelector("[name=dur]").onchange = (e) => $("#giftDateRow").classList.toggle("hidden", e.target.value !== "date");
function giftDialog(target) {
  $("#giftTarget").textContent = target;
  const form = $("#giftForm"); form.reset(); $("#giftDateRow").classList.add("hidden");
  return new Promise((resolve) => {
    dlg.onclose = () => {
      if (dlg.returnValue !== "ok") return resolve(null);
      const f = new FormData(form);
      let until;
      if (f.get("dur") === "life") until = LIFETIME;
      else if (f.get("dur") === "date") until = Date.parse(f.get("date") || "");
      else until = Date.now() + Number(f.get("dur")) * DAY;
      if (!until || until <= Date.now()) { toast("تاريخ غير صالح"); return resolve(null); }
      resolve({ plan: f.get("plan"), until, note: String(f.get("note") || "").trim().slice(0, 80) });
    };
    dlg.showModal();
  });
}
const giftFields = (g) => ({ plan: g.plan, planUntil: Timestamp.fromMillis(g.until), gift: true, giftNote: g.note || "هدية من الإدارة", updatedAt: serverTimestamp() });
const giftLocal = (g) => ({ plan: g.plan, planUntil: g.until, gift: true, giftNote: g.note || "هدية من الإدارة" });

// ── users ───────────────────────────────────────────────────────────────────
async function usersView(v) {
  v.innerHTML = `
    <div class="card"><h3>إعطاء هدية لمستخدم</h3>
      <p class="muted small">اكتب الإيميل (أو اسم المستخدم) كما سجّل به في التطبيق. الهدية تُطبَّق على كل المحلات اللي هو مالكها.</p>
      <div class="row"><input id="uq" class="ltr" placeholder="name@gmail.com أو username" style="flex:1;margin:0"><button id="ufind" class="btn primary">بحث</button></div>
    </div>
    <div id="ures"></div>
    <div class="card"><h3>آخر المسجّلين</h3><div id="recent" class="list"><div class="empty">…</div></div></div>`;
  const all = await shops();
  const userCard = (u) => {
    const owned = all.filter((w) => w.ownerUid === u.uid);
    return `<div class="card" data-uid="${esc(u.uid)}">
      <div class="spread"><div><h3>${esc(u.displayName || u.username || "—")}</h3>
        <div class="small"><span class="ltr">${esc(u.email || "")}</span> · <span class="ltr">@${esc(u.username || "—")}</span></div>
        <div class="small muted">سجّل ${fmtDate(ms(u.createdAt))} · ${u.trialUsedAt ? "استعمل التجربة" : "لم يستعمل التجربة"}</div></div></div>
      <div class="list small" style="margin-top:8px">${owned.map((w) => `<div class="item spread"><span>🏪 ${esc(w.name)}</span><span>${planBadges(w)}</span></div>`).join("") || `<div class="muted">ليس مالكاً لأي محل بعد</div>`}</div>
      ${owned.length ? `<div class="row" style="margin-top:10px"><button class="btn primary" data-a="giftuser">🎁 هدية لكل محلاته (${owned.length})</button></div>` : ""}
    </div>`;
  };
  const find = async () => {
    const raw = $("#uq").value.trim(); if (!raw) return;
    const q = raw.replace(/^@/, "");
    const tries = [query(collection(db, "users"), where("email", "==", q.toLowerCase())), query(collection(db, "users"), where("usernameNormalized", "==", q.toLowerCase()))];
    if (q !== q.toLowerCase()) tries.push(query(collection(db, "users"), where("email", "==", q)));
    const found = new Map();
    for (const t of tries) (await getDocs(t)).docs.forEach((d) => found.set(d.id, { uid: d.id, ...d.data() }));
    $("#ures").innerHTML = [...found.values()].map(userCard).join("") || `<div class="card empty">ما لقيناش مستخدم بهذا الإيميل. لازم يكون سجّل الدخول للتطبيق مرة على الأقل.</div>`;
  };
  $("#ufind").onclick = () => act($("#ufind"), find);
  $("#uq").onkeydown = (e) => { if (e.key === "Enter") act($("#ufind"), find); };
  v.onclick = async (e) => {
    const btn = e.target.closest("button[data-a=giftuser]"); if (!btn) return;
    const uid = btn.closest("[data-uid]").dataset.uid;
    const owned = all.filter((w) => w.ownerUid === uid);
    const res = await giftDialog(`${owned.length} محل`);
    if (!res) return;
    await act(btn, async () => {
      const b = writeBatch(db);
      owned.forEach((w) => { b.update(doc(db, "workspaces", w.id), giftFields(res)); Object.assign(w, giftLocal(res)); });
      await b.commit(); toast("🎁 تمّت الهدية"); await find();
    });
  };
  const recent = await getDocs(query(collection(db, "users"), orderBy("createdAt", "desc"), limit(30)));
  $("#recent").innerHTML = recent.docs.map((d) => {
    const u = d.data();
    return `<div class="item spread"><span><span class="ltr">@${esc(u.username || "—")}</span> · <span class="ltr small">${esc(u.email || "")}</span></span><span class="small muted">${fmtDate(ms(u.createdAt))}</span></div>`;
  }).join("") || `<div class="empty">لا أحد بعد</div>`;
  $("#recent").onclick = (e) => { const t = e.target.closest(".item")?.querySelector(".ltr")?.textContent; if (t) { $("#uq").value = t; act($("#ufind"), find); } };
}

// ── offers & prices ─────────────────────────────────────────────────────────
async function offers(v) {
  const c = await billingConfig();
  const p = c.prices || {}, u = c.pricesUsd || {}, l = c.launch || {}, s = c.sale || {}, b = c.baridi || {};
  const num = (x, d) => (typeof x === "number" ? x : d);
  const usd = (x, d) => (num(x, d) / 100).toString();
  const saleUntil = ms(s.until);
  v.innerHTML = `<form id="of" class="card">
    <fieldset><legend>الأسعار بالدينار (دج)</legend>
      <div class="two"><label>تاجر / شهر<input type="number" min="0" name="tm" value="${num(p.trader?.month, 290)}"></label><label>تاجر / عام<input type="number" min="0" name="ty" value="${num(p.trader?.year, 2900)}"></label></div>
      <div class="two"><label>أعمال / شهر<input type="number" min="0" name="bm" value="${num(p.business?.month, 790)}"></label><label>أعمال / عام<input type="number" min="0" name="by" value="${num(p.business?.year, 7900)}"></label></div>
    </fieldset>
    <fieldset><legend>سعر الإطلاق («تاجر» سنوي)</legend>
      <div class="two"><label>السعر<input type="number" min="0" name="lp" value="${num(l.price, 1900)}"></label><label>لأول كم محل<input type="number" min="0" name="lt" value="${num(l.total, 100)}"></label></div>
      <div class="small muted">استُعمل: ${num(l.used, 0)} مكان</div>
    </fieldset>
    <fieldset><legend>🏷️ عرض لمدة محددة</legend>
      <div class="two"><label>نسبة التخفيض %<input type="number" min="0" max="90" name="sp" value="${num(s.pct, 0)}"></label><label>ينتهي في<input type="date" name="su" value="${saleUntil ? new Date(saleUntil).toISOString().slice(0, 10) : ""}"></label></div>
      <label>اسم العرض<input name="sl" maxlength="40" placeholder="مثلاً: عرض رمضان" value="${esc(s.label || "")}"></label>
      <label>رسالة العرض في صفحة الخطط (اختياري)<textarea name="promo" maxlength="200" placeholder="مثلاً: اشترك هذا الأسبوع وخذ شهر زيادة">${esc(c.promo || "")}</textarea></label>
      <div class="small muted">0% = بلا عرض. التخفيض يطبَّق على كل الخطط وفي الدفع فعلاً.</div>
    </fieldset>
    <fieldset><legend>الشركاء</legend>
      <label>تخفيض المحل اللي يدخل رمز شريك %<input type="number" min="0" max="50" name="pd" value="${num(c.partnerDiscountPct, 10)}"></label>
    </fieldset>
    <fieldset><legend>تحويل BaridiMob / CCP (يدوي)</legend>
      <label>الاسم<input name="bn" maxlength="60" value="${esc(b.name || "")}"></label>
      <label>RIP<input name="br" class="ltr" maxlength="40" value="${esc(b.rip || "")}" placeholder="00799999…"></label>
      <label>ملاحظة للزبون (اختياري)<input name="bt" maxlength="120" value="${esc(b.note || "")}" placeholder="اكتب اسم محلك في الملاحظة"></label>
      <div class="small muted">اترك RIP فارغاً لإخفاء هذه الطريقة.</div>
    </fieldset>
    <fieldset><legend>الأسعار بالدولار (لخارج الجزائر)</legend>
      <label class="row"><input type="checkbox" name="ue" style="width:auto;margin:0" ${c.usdEnabled ? "checked" : ""}> تفعيل الدفع بالدولار (Paddle)</label>
      <div class="two"><label>تاجر / شهر $<input type="number" min="0" step="0.01" name="utm" value="${usd(u.trader?.month, 400)}"></label><label>تاجر / عام $<input type="number" min="0" step="0.01" name="uty" value="${usd(u.trader?.year, 3900)}"></label></div>
      <div class="two"><label>أعمال / شهر $<input type="number" min="0" step="0.01" name="ubm" value="${usd(u.business?.month, 900)}"></label><label>أعمال / عام $<input type="number" min="0" step="0.01" name="uby" value="${usd(u.business?.year, 8900)}"></label></div>
    </fieldset>
    <label class="row"><input type="checkbox" name="en" style="width:auto;margin:0" ${c.enabled !== false ? "checked" : ""}> الاشتراكات مفتوحة (إلغاء التحديد يوقف كل الدفع)</label>
    <div class="row end"><button class="btn primary big" id="save">حفظ</button></div>
  </form>`;
  $("#of").onsubmit = (e) => {
    e.preventDefault();
    const f = new FormData(e.target);
    const n = (k) => Math.max(0, Math.round(Number(f.get(k) || 0)));
    const cents = (k) => Math.max(0, Math.round(Number(f.get(k) || 0) * 100));
    const until = f.get("su") ? Timestamp.fromMillis(Date.parse(`${f.get("su")}T23:59:59`)) : null;
    const data = {
      prices: { trader: { month: n("tm"), year: n("ty") }, business: { month: n("bm"), year: n("by") } },
      pricesUsd: { trader: { month: cents("utm"), year: cents("uty") }, business: { month: cents("ubm"), year: cents("uby") } },
      launch: { price: n("lp"), total: n("lt") },
      sale: { pct: Math.min(90, n("sp")), until, label: String(f.get("sl") || "").trim() },
      promo: String(f.get("promo") || "").trim(),
      partnerDiscountPct: Math.min(50, n("pd")),
      baridi: { name: String(f.get("bn") || "").trim(), rip: String(f.get("br") || "").replace(/\s+/g, ""), note: String(f.get("bt") || "").trim() },
      usdEnabled: f.get("ue") === "on",
      enabled: f.get("en") === "on",
      updatedAt: serverTimestamp(),
    };
    act($("#save"), async () => { await setDoc(doc(db, "config", "billing"), data, { merge: true }); toast("✅ تم الحفظ — يظهر في التطبيق فوراً"); });
  };
}

// ── partners ────────────────────────────────────────────────────────────────
async function partners(v) {
  const snap = await getDocs(collection(db, "partners"));
  const list = await Promise.all(snap.docs.map(async (d) => {
    const e = await getDocs(collection(db, "partners", d.id, "earnings"));
    return { code: d.id, ...d.data(), earnings: e.docs.map((x) => ({ id: x.id, ...x.data() })) };
  }));
  v.innerHTML = `
    <form id="pf" class="card"><h3>➕ شريك جديد (تاجر جملة)</h3>
      <div class="two"><label>الرمز (حروف لاتينية وأرقام)<input name="code" class="ltr" required pattern="[A-Za-z0-9]{4,12}" placeholder="GROS16"></label><label>العمولة %<input name="rate" type="number" min="0" max="50" value="20"></label></div>
      <div class="two"><label>الاسم<input name="name" required maxlength="80"></label><label>الهاتف<input name="phone" class="ltr" maxlength="20"></label></div>
      <div class="row end"><button class="btn primary">إضافة</button></div>
    </form>
    ${list.map((p) => {
      const unpaid = p.earnings.filter((e) => !e.paid);
      const due = (cur) => unpaid.filter((e) => (e.currency || "dzd") === cur).reduce((a, e) => a + Number(e.commission || 0), 0);
      return `<div class="card" data-code="${esc(p.code)}">
        <div class="spread"><div><h3>${esc(p.name)} <span class="small muted ltr">${esc(p.code)}</span></h3>
          <div class="small muted">${Math.round((p.rate || 0) * 100)}% · ${esc(p.phone || "")} · ${p.earnings.length} اشتراك</div></div>
          <span class="badge ${p.active ? "b-ok" : "b-bad"}">${p.active ? "نشط" : "موقوف"}</span></div>
        <div style="margin:8px 0"><b>مستحق له: ${money(due("dzd"), "dzd")}${due("usd") ? ` + ${money(due("usd"), "usd")}` : ""}</b></div>
        <div class="list small">${p.earnings.map((e) => `<div class="item spread"><span>${money(e.amount, e.currency)} → عمولة ${money(e.commission, e.currency)} · ${fmtDate(ms(e.createdAt))}</span>
          ${e.paid ? `<span class="badge b-ok">مدفوعة</span>` : `<button class="btn" data-pay="${esc(e.id)}">علّم مدفوعة</button>`}</div>`).join("")}</div>
        <div class="row" style="margin-top:8px"><button class="btn ${p.active ? "bad" : ""}" data-toggle="1">${p.active ? "إيقاف" : "تفعيل"}</button></div>
      </div>`;
    }).join("") || `<div class="card empty">لا يوجد شركاء بعد</div>`}`;
  $("#pf").onsubmit = (e) => {
    e.preventDefault();
    const f = new FormData(e.target);
    const code = String(f.get("code")).toUpperCase();
    act(e.submitter, async () => {
      await setDoc(doc(db, "partners", code), { name: String(f.get("name")).trim(), phone: String(f.get("phone") || "").trim(), rate: Math.min(50, Number(f.get("rate") || 0)) / 100, active: true, createdAt: serverTimestamp() });
      toast(`✅ الشريك ${code} جاهز — يعطي الرمز للمحلات`); openTab("partners");
    });
  };
  v.onclick = (e) => {
    const card = e.target.closest("[data-code]"); if (!card) return;
    const code = card.dataset.code; const p = list.find((x) => x.code === code);
    const pay = e.target.closest("[data-pay]");
    if (pay) act(pay, async () => { await updateDoc(doc(db, "partners", code, "earnings", pay.dataset.pay), { paid: true, paidAt: serverTimestamp() }); openTab("partners"); });
    const tg = e.target.closest("[data-toggle]");
    if (tg) act(tg, async () => { await setDoc(doc(db, "partners", code), { name: p.name, phone: p.phone || "", rate: p.rate, active: !p.active, createdAt: p.createdAt || serverTimestamp() }); openTab("partners"); });
  };
}

// ── payments & transfer confirmation ────────────────────────────────────────
async function payments(v) {
  const [reqs, pays, cfg] = await Promise.all([
    getDocs(query(collection(db, "paymentRequests"), orderBy("createdAt", "desc"), limit(200))).then((s) => s.docs.map((d) => ({ id: d.id, ...d.data() }))),
    getDocs(query(collection(db, "payments"), orderBy("createdAt", "desc"), limit(200))).then((s) => s.docs.map((d) => ({ id: d.id, ...d.data() }))),
    billingConfig(),
  ]);
  const all = await shops();
  const name = (id) => all.find((w) => w.id === id)?.name || id;
  const pending = reqs.filter((r) => r.status === "pending");
  v.innerHTML = `
    <div class="card"><h3>💳 تحويلات تنتظر التأكيد (${pending.length})</h3>
      <p class="small muted">تأكد في BaridiMob أن المبلغ وصل برقم العملية، ثم أكّد — الخطة تتفعّل للمحل فوراً.</p>
      <div class="list">${pending.map((r) => `<div class="item" data-req="${esc(r.id)}">
        <div class="spread"><div><b>${esc(name(r.ws))}</b> · <span class="ltr">@${esc(r.username || "")}</span><div class="small">«${PLAN[r.plan]}» ${PERIOD[r.period]} — <b>${money(r.amount, "dzd")}</b></div>
          <div class="small muted">رقم العملية: <span class="ltr">${esc(r.reference)}</span> · ${fmtDate(ms(r.createdAt))}</div></div>
          <div class="row"><button class="btn ok" data-ok="1">تأكيد ✓</button><button class="btn bad" data-no="1">رفض</button></div></div></div>`).join("") || `<div class="empty">لا شيء</div>`}</div></div>
    <div class="card"><h3>كل المدفوعات</h3><div class="list">${pays.map((p) => `<div class="item spread small">
      <span><b>${esc(name(p.ws))}</b> · «${PLAN[p.plan] || p.plan}» ${PERIOD[p.period] || ""} · ${esc(p.method || "")}</span>
      <span>${money(p.amount, p.currency || "dzd")} · ${fmtDate(ms(p.createdAt))}</span></div>`).join("") || `<div class="empty">لا مدفوعات بعد</div>`}</div></div>
    <div class="card"><h3>تحويلات سابقة</h3><div class="list">${reqs.filter((r) => r.status !== "pending").map((r) => `<div class="item spread small">
      <span>${esc(name(r.ws))} · <span class="ltr">${esc(r.reference)}</span></span><span class="badge ${r.status === "confirmed" ? "b-ok" : "b-bad"}">${r.status === "confirmed" ? "مؤكد" : "مرفوض"}</span></div>`).join("") || `<div class="empty">—</div>`}</div></div>`;
  v.onclick = (e) => {
    const item = e.target.closest("[data-req]"); if (!item) return;
    const r = reqs.find((x) => x.id === item.dataset.req);
    if (e.target.closest("[data-ok]")) act(e.target, async () => { await confirmTransfer(r, cfg); toast("✅ تأكد الدفع وتفعّلت الخطة"); openTab("payments"); });
    if (e.target.closest("[data-no]")) {
      const note = prompt("سبب الرفض (يظهر للمحل):", "ما وصلش التحويل بهذا الرقم");
      if (note !== null) act(e.target, async () => { await updateDoc(doc(db, "paymentRequests", r.id), { status: "rejected", note: note.slice(0, 120), decidedAt: serverTimestamp() }); openTab("payments"); });
    }
  };
}

/** Same grant as the billing server (billing/src/worker.js computeGrant), for a confirmed transfer. */
async function confirmTransfer(r, cfg) {
  const now = Date.now();
  const wsSnap = await getDoc(doc(db, "workspaces", r.ws));
  if (!wsSnap.exists()) throw new Error("المحل غير موجود");
  const ws = wsSnap.data();
  const until = ms(ws.planUntil);
  const base = ws.plan === r.plan && until && until > now ? until : now;
  const firstPayment = ws.paidOnce !== true;
  const b = writeBatch(db);
  let bonus = 0;
  if (firstPayment && ws.referredBy) {
    const code = await getDoc(doc(db, "referralCodes", ws.referredBy));
    const refWs = code.exists() ? code.data().ws : null;
    if (refWs && refWs !== r.ws) {
      bonus = 30;
      const ref = (await getDoc(doc(db, "workspaces", refWs))).data() || {};
      const refUntil = ms(ref.planUntil);
      b.update(doc(db, "workspaces", refWs), refUntil && refUntil > now && ref.plan && ref.plan !== "free"
        ? { planUntil: Timestamp.fromMillis(refUntil + 30 * DAY), updatedAt: serverTimestamp() }
        : { plan: "trader", planUntil: Timestamp.fromMillis(now + 30 * DAY), updatedAt: serverTimestamp() });
    }
  }
  const launch = cfg.launch || {};
  const launchNow = r.plan === "trader" && r.period === "year" && ws.launchLocked !== true
    && (launch.total ?? 100) - (launch.used ?? 0) > 0 && r.amount <= (launch.price ?? 1900);
  const days = (r.period === "year" ? 365 : 30) + bonus;
  b.update(doc(db, "paymentRequests", r.id), { status: "confirmed", decidedAt: serverTimestamp() });
  b.update(doc(db, "workspaces", r.ws), {
    plan: r.plan, planUntil: Timestamp.fromMillis(base + days * DAY), trial: false, paidOnce: true, gift: false,
    ...(launchNow ? { launchLocked: true } : {}), updatedAt: serverTimestamp(),
  });
  b.set(doc(db, "payments", `bm_${r.id}`), {
    ws: r.ws, uid: r.uid, plan: r.plan, period: r.period, amount: r.amount, currency: "dzd", method: "baridimob",
    reference: r.reference, launch: launchNow, referredBy: ws.referredBy || null, partnerCode: ws.partnerCode || null, createdAt: serverTimestamp(),
  });
  if (launchNow) b.update(doc(db, "config", "billing"), { "launch.used": increment(1), updatedAt: serverTimestamp() });
  if (ws.partnerCode) {
    const partner = await getDoc(doc(db, "partners", ws.partnerCode));
    if (partner.exists() && partner.data().active !== false) {
      const rate = partner.data().rate ?? 0.2;
      b.set(doc(db, "partners", ws.partnerCode, "earnings", `bm_${r.id}`), { ws: r.ws, amount: r.amount, currency: "dzd", rate, commission: Math.round(r.amount * rate), paid: false, createdAt: serverTimestamp() });
    }
  }
  await b.commit();
  cache.shops = null;
}

// ── announcements ───────────────────────────────────────────────────────────
async function announce(v) {
  v.innerHTML = `<form id="af" class="card"><h3>📣 إشعار لكل المستخدمين</h3>
    <p class="small muted">يظهر في صفحة الإشعارات داخل التطبيق، وكإشعار على الهاتف لمن يكون التطبيق مفتوحاً عنده.</p>
    <label>العنوان<input name="title" required maxlength="160" placeholder="عرض خاص 🎉"></label>
    <label>النص<textarea name="body" maxlength="600" placeholder="تخفيض 30% على كل الخطط حتى نهاية الشهر"></textarea></label>
    <div class="row end"><button class="btn primary big">إرسال للجميع</button></div><p id="aprog" class="muted"></p></form>`;
  $("#af").onsubmit = (e) => {
    e.preventDefault();
    const f = new FormData(e.target);
    const title = String(f.get("title")).trim(), body = String(f.get("body") || "").trim();
    if (!confirm(`إرسال «${title}» لكل المستخدمين؟`)) return;
    act(e.submitter, async () => {
      const users = (await getDocs(collection(db, "users"))).docs.map((d) => d.id);
      const me = auth.currentUser.uid;
      for (let i = 0; i < users.length; i += 200) {
        const b = writeBatch(db);
        users.slice(i, i + 200).forEach((uid) => b.set(doc(collection(db, "users", uid, "notifications")), {
          type: "announcement", title, body, workspaceId: null, listId: null, read: false, createdAt: serverTimestamp(), senderUid: me,
        }));
        await b.commit();
        $("#aprog").textContent = `أُرسل ${Math.min(i + 200, users.length)} / ${users.length}`;
      }
      toast(`✅ أُرسل لـ ${users.length} مستخدم`); e.target.reset();
    });
  };
}

if ("serviceWorker" in navigator && !EMULATOR) navigator.serviceWorker.register("sw.js").catch(() => {});

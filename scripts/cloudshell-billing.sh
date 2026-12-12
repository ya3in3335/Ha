#!/usr/bin/env bash
# Turn on payments (Chargily Pay: البطاقة الذهبية / CIB) — run once in Google Cloud Shell,
# after scripts/cloudshell-setup.sh:
#   bash ~/Ha/scripts/cloudshell-billing.sh
#
# What it does
#   1. creates a service account "jeeb-billing" (Firestore read/write only) and its key
#   2. deploys the billing server (billing/src/worker.js) as a free Cloudflare Worker
#   3. stores the Chargily secret key and the service-account key as Worker secrets
#   4. creates config/billing (prices, launch places) and publishes the rules + paid.html
#   5. saves the Worker URL in ~/.jeeb-billing-url, used by the setup/release scripts
# You type two secrets in this terminal (hidden): the Chargily secret key and a Cloudflare API
# token. Never paste them in a chat. Run again at any time to switch from test to live keys.
set -euo pipefail
c_ok()   { printf '\033[1;32m✔ %s\033[0m\n' "$*"; }
c_step() { printf '\n\033[1;36m▶ %s\033[0m\n' "$*"; }
c_warn() { printf '\033[1;33m⚠ %s\033[0m\n' "$*"; }
die()    { printf '\033[1;31m✘ %s\033[0m\n' "$*" >&2; exit 1; }

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_DIR"
[ -f firebase/.firebaserc ] && [ -f app/google-services.json ] || die "شغّل سكربت الإعداد أولاً: bash ~/Ha/scripts/cloudshell-setup.sh"
PROJECT_ID=$(node -e "console.log(JSON.parse(require('fs').readFileSync('firebase/.firebaserc')).projects.default)")
[ "$PROJECT_ID" = "medk-app-261126-7730" ] && die "هذا مشروع MED-K وليس مشروع جيب"
WEB_API_KEY=$(node -e "const g=JSON.parse(require('fs').readFileSync('app/google-services.json'));console.log(g.client[0].api_key[0].current_key)")
SA_NAME="jeeb-billing"
SA_EMAIL="$SA_NAME@$PROJECT_ID.iam.gserviceaccount.com"
SA_KEY="$HOME/.jeeb-billing-sa.json"
c_ok "المشروع: $PROJECT_ID"

# ── 1. service account ──────────────────────────────────────────────────────
c_step "حساب الخدمة (Firestore فقط)"
gcloud services enable iam.googleapis.com firestore.googleapis.com fcm.googleapis.com --project "$PROJECT_ID" >/dev/null
if ! gcloud iam service-accounts describe "$SA_EMAIL" --project "$PROJECT_ID" >/dev/null 2>&1; then
  gcloud iam service-accounts create "$SA_NAME" --project "$PROJECT_ID" --display-name "Jeeb billing (Cloudflare Worker)" >/dev/null
fi
for ROLE in roles/datastore.user roles/firebasecloudmessaging.admin; do  # Firestore + push notifications
  gcloud projects add-iam-policy-binding "$PROJECT_ID" --member "serviceAccount:$SA_EMAIL" --role "$ROLE" --condition=None >/dev/null
done
if [ ! -s "$SA_KEY" ]; then
  gcloud iam service-accounts keys create "$SA_KEY" --iam-account "$SA_EMAIL" --project "$PROJECT_ID" \
    || die "تعذّر إنشاء مفتاح حساب الخدمة (قد تمنعه سياسة المؤسسة على هذا الحساب)"
  chmod 600 "$SA_KEY"
fi
c_ok "$SA_EMAIL"

# ── 2. secrets typed here (hidden) ─────────────────────────────────────────
c_step "المفاتيح (تُكتب هنا فقط، لا تظهر على الشاشة)"
echo "مفتاح Chargily السري: من لوحة Chargily ← Developers Corner ← API keys"
echo "  للتجربة يبدأ بـ test_sk_ ، وللدفع الحقيقي بـ live_sk_"
read -r -s -p "Chargily secret key: " CHARGILY_KEY </dev/tty; echo
[[ "$CHARGILY_KEY" =~ ^(test|live)_sk_ ]] || die "المفتاح يجب أن يبدأ بـ test_sk_ أو live_sk_"
MODE=test; [[ "$CHARGILY_KEY" == live_sk_* ]] && MODE=live
if [ -z "${CLOUDFLARE_API_TOKEN:-}" ]; then
  echo "رمز Cloudflare: dash.cloudflare.com ← My Profile ← API Tokens ← Create Token ← قالب «Edit Cloudflare Workers»"
  read -r -s -p "Cloudflare API token: " CLOUDFLARE_API_TOKEN </dev/tty; echo
fi
export CLOUDFLARE_API_TOKEN
[ -n "$CLOUDFLARE_API_TOKEN" ] || die "رمز Cloudflare مطلوب"
c_ok "الوضع: $MODE"

# ── 3. deploy the Worker ────────────────────────────────────────────────────
c_step "نشر خادم الدفع على Cloudflare (مجاني)"
cd "$REPO_DIR/billing"
W="npx -y wrangler@3"
DEPLOY_LOG=$(mktemp)
$W deploy --var "FIREBASE_PROJECT_ID:$PROJECT_ID" --var "FIREBASE_WEB_API_KEY:$WEB_API_KEY" \
  --var "CHARGILY_MODE:$MODE" --var "SUCCESS_URL:https://$PROJECT_ID.web.app/paid.html" 2>&1 | tee "$DEPLOY_LOG" \
  || die "فشل النشر. إذا كان لحسابك أكثر من حساب Cloudflare: export CLOUDFLARE_ACCOUNT_ID=... ثم أعد التشغيل"
URL=$(grep -oE 'https://[a-zA-Z0-9.-]+\.workers\.dev' "$DEPLOY_LOG" | head -1 || true)
[ -n "$URL" ] || die "لم أجد رابط الخادم في مخرجات النشر (فعّل workers.dev في لوحة Cloudflare ← Workers)"
printf '%s' "$CHARGILY_KEY" | $W secret put CHARGILY_SECRET_KEY >/dev/null
$W secret put GOOGLE_SERVICE_ACCOUNT < "$SA_KEY" >/dev/null
unset CHARGILY_KEY
printf '%s\n' "$URL" > "$HOME/.jeeb-billing-url"
for i in 1 2 3 4 5 6; do curl -fsS "$URL/health" >/dev/null 2>&1 && break; sleep 5; done
curl -fsS "$URL/health" >/dev/null || c_warn "الخادم لم يرد بعد على /health (قد يحتاج دقيقة)"
c_ok "الخادم: $URL"

# ── 3b. Paddle (optional: card payments in US dollars for shops outside Algeria) ─────────
c_step "الدفع بالدولار عبر Paddle (اختياري)"
read -r -p "هل تريد إعداد Paddle الآن؟ (y/N): " WANT_PADDLE </dev/tty || WANT_PADDLE=n
if [[ "$WANT_PADDLE" == [yY]* ]]; then
  echo "مفتاح API: Paddle ← Developer tools ← Authentication ← API keys"
  echo "  للتجربة (sandbox) يبدأ بـ pdl_sdbx_ ، وللدفع الحقيقي بـ pdl_live_"
  read -r -s -p "Paddle API key: " PADDLE_KEY </dev/tty; echo
  [[ "$PADDLE_KEY" =~ ^pdl_(sdbx|live)_ ]] || die "مفتاح Paddle يجب أن يبدأ بـ pdl_sdbx_ أو pdl_live_"
  PMODE=sandbox; [[ "$PADDLE_KEY" == pdl_live_* ]] && PMODE=live
  echo "أنشئ وجهة إشعارات: Paddle ← Developer tools ← Notifications ← New destination"
  echo "  URL:   $URL/paddle-webhook"
  echo "  Event: transaction.completed"
  echo "ثم انسخ «Secret key» الخاص بها (يبدأ بـ pdl_ntfset_)"
  read -r -s -p "Paddle webhook secret: " PADDLE_SECRET </dev/tty; echo
  [[ "$PADDLE_SECRET" == pdl_ntfset_* ]] || die "سر الإشعارات يجب أن يبدأ بـ pdl_ntfset_"
  printf '%s' "$PADDLE_KEY" | $W secret put PADDLE_API_KEY >/dev/null
  printf '%s' "$PADDLE_SECRET" | $W secret put PADDLE_WEBHOOK_SECRET >/dev/null
  printf '%s' "$PMODE" | $W secret put PADDLE_MODE >/dev/null
  unset PADDLE_KEY PADDLE_SECRET
  c_ok "Paddle ($PMODE) — فعّل usdEnabled في config/billing"
  c_warn "Paddle يشترط «Default payment link» معتمد: Checkout ← Checkout settings (ضع https://$PROJECT_ID.web.app/paid.html)"
else
  c_ok "تخطّيت Paddle (يمكنك تشغيل السكربت لاحقاً)"
fi
cd "$REPO_DIR"

# ── 4. config/billing (only if missing — edit prices later in the Firebase console) ─────────
c_step "الأسعار (config/billing)"
TOKEN=$(gcloud auth print-access-token)
DOC="https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/config/billing"
CODE=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" "$DOC")
if [ "$CODE" = 404 ]; then
  curl -fsS -X PATCH -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" "$DOC?currentDocument.exists=false" -d '{
    "fields": {
      "enabled": {"booleanValue": true},
      "partnerDiscountPct": {"integerValue": "10"},
      "prices": {"mapValue": {"fields": {
        "trader":   {"mapValue": {"fields": {"month": {"integerValue": "290"}, "year": {"integerValue": "2900"}}}},
        "business": {"mapValue": {"fields": {"month": {"integerValue": "790"}, "year": {"integerValue": "7900"}}}}}}},
      "launch": {"mapValue": {"fields": {"price": {"integerValue": "1900"}, "total": {"integerValue": "100"}, "used": {"integerValue": "0"}}}}
    }}' >/dev/null
  c_ok "تم إنشاء الأسعار الافتراضية: تاجر 290/2900، أعمال 790/7900، إطلاق 1900 لأول 100 محل"
else
  c_ok "الأسعار موجودة من قبل (لم أغيّرها)"
fi
# The app and the owner app find the server here (push notifications).
curl -fsS -X PATCH -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  "$DOC?updateMask.fieldPaths=serverUrl" -d "{\"fields\":{\"serverUrl\":{\"stringValue\":\"$URL\"}}}" >/dev/null \
  && c_ok "serverUrl = $URL"

# ── 5. rules + paid.html (keep the live update.json) ─────────────────────────
c_step "نشر قواعد Firestore وصفحة نجاح الدفع"
if [ ! -s firebase/hosting/update.json ]; then
  curl -fsS "https://$PROJECT_ID.web.app/update.json?t=$(date +%s)" -o firebase/hosting/update.json 2>/dev/null || rm -f firebase/hosting/update.json
fi
( cd firebase && timeout 300 firebase deploy --only firestore:rules,hosting --project "$PROJECT_ID" --force --non-interactive </dev/null )
c_ok "تم"

cat <<EOF

✅ الدفع جاهز ($MODE)
  خادم الدفع:   $URL
  صفحة النجاح:  https://$PROJECT_ID.web.app/paid.html

الخطوة التالية: انشر نسخة من التطبيق فيها زر الدفع:
  bash ~/Ha/scripts/cloudshell-release.sh "الخطط والاشتراك" "الدفع بالبطاقة الذهبية و CIB"

تطبيق المالك (الأسعار، العروض، الهدايا، الشركاء، الدعم والتفعيل):
  bash ~/Ha/scripts/cloudshell-admin.sh <بريدك>

شريك (تاجر جملة): في Firebase console ← Firestore أنشئ partners/<الرمز> مثلاً partners/GROS16
  بالحقول: name (نص)، rate (رقم، مثلاً 0.2)، active (true). عمولته تُسجَّل في partners/<الرمز>/earnings.
للانتقال للدفع الحقيقي: أعد تشغيل هذا السكربت وأدخل مفتاح live_sk_ .
EOF

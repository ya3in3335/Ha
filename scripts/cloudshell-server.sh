#!/usr/bin/env bash
# Notifications that drop down even when the app is closed (push, like Instagram) — run once in
# Google Cloud Shell, after scripts/cloudshell-setup.sh:
#   bash ~/Ha/scripts/cloudshell-server.sh
#
# What it does (everything stays free: Firebase Spark plan + Cloudflare Workers free plan)
#   1. a service account "jeeb-billing" allowed to read/write Firestore and send push messages (FCM)
#   2. deploys the Jeeb server (billing/src/worker.js) as a Cloudflare Worker, with that key as a secret
#   3. writes its address to config/billing.serverUrl: the app and the owner app find it there
#   4. publishes the Firestore rules
# You type one secret in this terminal (hidden): a Cloudflare API token. Never paste it in a chat.
# Online card payments (Chargily) are separate and optional: scripts/cloudshell-billing.sh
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

# ── 1. service account: Firestore + push ─────────────────────────────────────
c_step "حساب الخدمة (Firestore + الإشعارات)"
gcloud services enable iam.googleapis.com firestore.googleapis.com fcm.googleapis.com --project "$PROJECT_ID" >/dev/null
if ! gcloud iam service-accounts describe "$SA_EMAIL" --project "$PROJECT_ID" >/dev/null 2>&1; then
  gcloud iam service-accounts create "$SA_NAME" --project "$PROJECT_ID" --display-name "Jeeb server (Cloudflare Worker)" >/dev/null
fi
for ROLE in roles/datastore.user roles/firebasecloudmessaging.admin; do
  gcloud projects add-iam-policy-binding "$PROJECT_ID" --member "serviceAccount:$SA_EMAIL" --role "$ROLE" --condition=None >/dev/null
done
if [ ! -s "$SA_KEY" ]; then
  gcloud iam service-accounts keys create "$SA_KEY" --iam-account "$SA_EMAIL" --project "$PROJECT_ID" \
    || die "تعذّر إنشاء مفتاح حساب الخدمة (قد تمنعه سياسة المؤسسة على هذا الحساب)"
  chmod 600 "$SA_KEY"
fi
c_ok "$SA_EMAIL"

# ── 2. deploy the Worker ────────────────────────────────────────────────────
c_step "نشر خادم جيب على Cloudflare (مجاني)"
if [ -z "${CLOUDFLARE_API_TOKEN:-}" ]; then
  echo "حساب Cloudflare مجاني: dash.cloudflare.com/sign-up"
  echo "ثم: My Profile ← API Tokens ← Create Token ← قالب «Edit Cloudflare Workers» ← Continue ← Create"
  read -r -s -p "Cloudflare API token (لن يظهر): " CLOUDFLARE_API_TOKEN </dev/tty; echo
fi
export CLOUDFLARE_API_TOKEN
[ -n "$CLOUDFLARE_API_TOKEN" ] || die "رمز Cloudflare مطلوب"
cd "$REPO_DIR/billing"
W="npx -y wrangler@3"
DEPLOY_LOG=$(mktemp)
$W deploy --var "FIREBASE_PROJECT_ID:$PROJECT_ID" --var "FIREBASE_WEB_API_KEY:$WEB_API_KEY" \
  --var "CHARGILY_MODE:test" --var "SUCCESS_URL:https://$PROJECT_ID.web.app/paid.html" 2>&1 | tee "$DEPLOY_LOG" \
  || die "فشل النشر. إذا كان لحسابك أكثر من حساب Cloudflare: export CLOUDFLARE_ACCOUNT_ID=... ثم أعد التشغيل"
URL=$(grep -oE 'https://[a-zA-Z0-9.-]+\.workers\.dev' "$DEPLOY_LOG" | head -1 || true)
[ -n "$URL" ] || die "لم أجد رابط الخادم في مخرجات النشر (فعّل workers.dev في لوحة Cloudflare ← Workers)"
$W secret put GOOGLE_SERVICE_ACCOUNT < "$SA_KEY" >/dev/null
printf '%s\n' "$URL" > "$HOME/.jeeb-billing-url"
for i in 1 2 3 4 5 6; do curl -fsS "$URL/health" >/dev/null 2>&1 && break; sleep 5; done
curl -fsS "$URL/health" >/dev/null || c_warn "الخادم لم يرد بعد على /health (قد يحتاج دقيقة)"
cd "$REPO_DIR"
c_ok "الخادم: $URL"

# ── 3. config/billing.serverUrl (other fields untouched) ─────────────────────
c_step "تسجيل عنوان الخادم في config/billing"
TOKEN=$(gcloud auth print-access-token)
DOC="https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/config/billing"
curl -fsS -X PATCH -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  "$DOC?updateMask.fieldPaths=serverUrl" -d "{\"fields\":{\"serverUrl\":{\"stringValue\":\"$URL\"}}}" >/dev/null \
  || die "تعذّر الكتابة في Firestore"
c_ok "serverUrl = $URL"

# ── 4. rules ────────────────────────────────────────────────────────────────
c_step "نشر قواعد Firestore"
( cd firebase && timeout 300 firebase deploy --only firestore:rules --project "$PROJECT_ID" --force --non-interactive </dev/null )
c_ok "تم"

cat <<EOT

✅ الإشعارات جاهزة
  الخادم: $URL

باقي خطوتان:
  1. انشر نسخة جديدة من تطبيق جيب (فيها استقبال الإشعارات والتطبيق مغلق):
       bash ~/Ha/scripts/cloudshell-release.sh "إشعارات فورية" "الإشعارات تصلك حتى والتطبيق مغلق"
  2. حمّل آخر نسخة من تطبيق المالك وافتحه مرة واحدة (يسجّل هاتفك لاستقبال رسائل الزبائن):
       https://github.com/ya3in3335/Ha/releases/download/admin-latest/jeeb-admin.apk
EOT

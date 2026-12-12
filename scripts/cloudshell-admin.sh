#!/usr/bin/env bash
# Owner app (تطبيق المالك) — run once in Google Cloud Shell, after scripts/cloudshell-setup.sh:
#   bash ~/Ha/scripts/cloudshell-admin.sh you@gmail.com
#
# The owner app is a separate Android app (folder admin/), built by GitHub Actions
# (.github/workflows/admin-app.yml) and published as the GitHub release "admin-latest".
#
# What this script does
#   1. registers the Android app com.jeeb.admin in your Firebase project, with the fingerprint of the
#      signing key GitHub uses (app/debug.keystore), so Google sign-in works
#   2. downloads its google-services.json (admin/google-services.json, never committed)
#   3. makes the given Google account the owner: owners/<email> in Firestore. Clients can never write
#      owners/*, so only this script (your gcloud login) can add an owner.
#   4. publishes the Firestore rules
#   5. stores google-services.json as the GitHub secret ADMIN_GOOGLE_SERVICES and starts the build
#      (with the GitHub CLI; if it is not signed in, it tells you how to add the secret by hand)
set -euo pipefail
c_ok()   { printf '\033[1;32m✔ %s\033[0m\n' "$*"; }
c_step() { printf '\n\033[1;36m▶ %s\033[0m\n' "$*"; }
c_warn() { printf '\033[1;33m⚠ %s\033[0m\n' "$*"; }
die()    { printf '\033[1;31m✘ %s\033[0m\n' "$*" >&2; exit 1; }

OWNER=$(printf '%s' "${1:-}" | tr '[:upper:]' '[:lower:]' | tr -d '[:space:]')
[[ "$OWNER" =~ ^[^@]+@[^@]+\.[^@]+$ ]] || die "اكتب بريدك: bash ~/Ha/scripts/cloudshell-admin.sh you@gmail.com"

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_DIR"
[ -f firebase/.firebaserc ] || die "شغّل سكربت الإعداد أولاً: bash ~/Ha/scripts/cloudshell-setup.sh"
PROJECT_ID=$(node -e "console.log(JSON.parse(require('fs').readFileSync('firebase/.firebaserc')).projects.default)")
[ "$PROJECT_ID" = "medk-app-261126-7730" ] && die "هذا مشروع MED-K وليس مشروع جيب"
json() { node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>{const o=JSON.parse(s);console.log(($1)??'')})"; }
c_ok "المشروع: $PROJECT_ID"

# The owner app accepts only this account (it compares a SHA-256 of the email; the email is not in the repo).
HASH=$(printf '%s' "$OWNER" | sha256sum | cut -d' ' -f1)
BUILT_HASH=$(sed -nE 's/.*\?: "([0-9a-f]{64})".*/\1/p' admin/build.gradle.kts | head -1)
if [ "$HASH" != "$BUILT_HASH" ]; then
  c_warn "تطبيق المالك مبني ليقبل بريداً آخر: سأضبط متغيّر GitHub OWNER_EMAIL_SHA256 ليقبل $OWNER"
  c_warn "  (يدوياً: GitHub ← Settings ← Secrets and variables ← Actions ← Variables ← OWNER_EMAIL_SHA256 = $HASH)"
fi

# ── 1. Android app + fingerprints ────────────────────────────────────────────
c_step "تسجيل تطبيق المالك (com.jeeb.admin) في Firebase"
PACKAGE=com.jeeb.admin
APP_ID=$(firebase apps:list ANDROID --project "$PROJECT_ID" --json | json "(o.result.find(a=>a.packageName==='$PACKAGE')||{}).appId")
if [ -z "$APP_ID" ]; then
  APP_ID=$(firebase apps:create ANDROID "Jeeb Admin" --package-name "$PACKAGE" --project "$PROJECT_ID" --json | json "o.result.appId")
fi
[ -n "$APP_ID" ] || die "تعذّر إنشاء تطبيق Android للمالك"
KS="$REPO_DIR/app/debug.keystore"
for KIND in SHA1 SHA256; do
  FP=$(keytool -list -v -keystore "$KS" -alias androiddebugkey -storepass android 2>/dev/null | sed -nE "s/^\s*$KIND: (.*)$/\1/p")
  [ -n "$FP" ] && firebase apps:android:sha:create "$APP_ID" "$FP" --project "$PROJECT_ID" >/dev/null 2>&1 || true
done
c_ok "App ID $APP_ID"

# ── 2. google-services.json (needs Google sign-in enabled, done by the setup script) ─────────
c_step "إعداد Firebase لتطبيق المالك"
GS="$REPO_DIR/admin/google-services.json"; TMP_GS="$(mktemp)"
for i in $(seq 1 20); do
  rm -f "$TMP_GS"
  firebase apps:sdkconfig ANDROID "$APP_ID" --project "$PROJECT_ID" --out "$TMP_GS" --non-interactive >/dev/null 2>&1 </dev/null || true
  grep -q '"client_type": *3' "$TMP_GS" 2>/dev/null && break
  [ "$i" = 1 ] && echo "  أنتظر تفعيل تسجيل الدخول بـ Google لهذا التطبيق… (إن طال: Firebase console ← Authentication ← Sign-in method ← Google ← Enable)"
  sleep 15
done
grep -q '"client_type": *3' "$TMP_GS" 2>/dev/null || die "لم يظهر Web client في الإعداد. فعّل Google في Authentication ثم أعد التشغيل."
mv "$TMP_GS" "$GS"
c_ok "admin/google-services.json"

# ── 3. owner ────────────────────────────────────────────────────────────────
c_step "تعيين المالك: $OWNER"
gcloud services enable firestore.googleapis.com --project "$PROJECT_ID" >/dev/null
TOKEN=$(gcloud auth print-access-token)
DOC="https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/owners/$OWNER"
CODE=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" "$DOC")
if [ "$CODE" = 404 ]; then
  curl -fsS -X PATCH -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    "$DOC?currentDocument.exists=false" -d "{\"fields\":{\"addedAt\":{\"timestampValue\":\"$(date -u +%Y-%m-%dT%H:%M:%SZ)\"}}}" >/dev/null \
    || die "تعذّر إنشاء owners/$OWNER"
  c_ok "صار $OWNER مالكاً"
elif [ "$CODE" = 200 ]; then
  c_ok "$OWNER مالك من قبل"
else
  die "Firestore ردّ بـ $CODE"
fi

# ── 4. rules ────────────────────────────────────────────────────────────────
c_step "نشر قواعد Firestore"
( cd firebase && timeout 300 firebase deploy --only firestore:rules --project "$PROJECT_ID" --force --non-interactive </dev/null )
c_ok "تم"

# ── 5. GitHub secret + build ────────────────────────────────────────────────
c_step "البناء على GitHub"
REPO=$(git remote get-url origin | sed -E 's#(git@github.com:|https://github.com/)##; s#\.git$##')
BRANCH=$(git rev-parse --abbrev-ref HEAD)
B64=$(base64 -w0 "$GS")
if command -v gh >/dev/null 2>&1 && { gh auth status >/dev/null 2>&1 || { echo "سجّل الدخول لـ GitHub (مرة واحدة):"; gh auth login -h github.com -p https -w </dev/tty; }; }; then
  printf '%s' "$B64" | gh secret set ADMIN_GOOGLE_SERVICES -R "$REPO"
  [ "$HASH" != "$BUILT_HASH" ] && gh variable set OWNER_EMAIL_SHA256 -R "$REPO" -b "$HASH" || true
  gh workflow run admin-app.yml -R "$REPO" --ref "$BRANCH"
  c_ok "بدأ البناء (حوالي 5 دقائق)"
  RELEASE="https://github.com/$REPO/releases/tag/admin-latest"
else
  SECRET_FILE="$HOME/jeeb-admin-secret.txt"
  printf '%s\n' "$B64" > "$SECRET_FILE"; chmod 600 "$SECRET_FILE"
  c_warn "GitHub CLI غير مسجّل. أضف السر يدوياً:"
  echo "  1. افتح https://github.com/$REPO/settings/secrets/actions/new"
  echo "  2. Name: ADMIN_GOOGLE_SERVICES"
  echo "  3. Secret: محتوى الملف (انسخه بـ: cat $SECRET_FILE)"
  echo "  4. ثم https://github.com/$REPO/actions/workflows/admin-app.yml ← Run workflow"
  RELEASE="https://github.com/$REPO/releases/tag/admin-latest"
fi

cat <<MSG

✅ تطبيق المالك جاهز
  التحميل (بعد انتهاء البناء):  $RELEASE  ← jeeb-admin.apk
  ادخل بحساب Google:  $OWNER   (أي حساب آخر يُرفض)

ثبّت jeeb-admin.apk على هاتفك (اسمح بالتثبيت من مصادر غير معروفة إن طلب).
أول شيء: «العروض» ← اكتب رقم واتساب الدعم واحفظ.
MSG

#!/usr/bin/env bash
# Owner panel (لوحة المالك) — run once in Google Cloud Shell, after scripts/cloudshell-setup.sh:
#   bash ~/Ha/scripts/cloudshell-admin.sh you@gmail.com
#
# What it does
#   1. makes sure the Firebase project has a Web app, writes firebase/hosting/admin/config.json
#      (public web config; kept out of git)
#   2. makes the given Google account the owner: creates owners/<email> in Firestore.
#      Clients can never write owners/*, so only this script (your gcloud login) can add an owner.
#   3. publishes the Firestore rules and Hosting (the panel lives at /admin/), keeping the live
#      update.json
# Run it again with another email to add a second owner. Remove one in the Firebase console.
set -euo pipefail
c_ok()   { printf '\033[1;32m✔ %s\033[0m\n' "$*"; }
c_step() { printf '\n\033[1;36m▶ %s\033[0m\n' "$*"; }
die()    { printf '\033[1;31m✘ %s\033[0m\n' "$*" >&2; exit 1; }

OWNER="${1:-}"
OWNER=$(printf '%s' "$OWNER" | tr '[:upper:]' '[:lower:]' | tr -d '[:space:]')
[[ "$OWNER" =~ ^[^@]+@[^@]+\.[^@]+$ ]] || die "اكتب بريدك: bash ~/Ha/scripts/cloudshell-admin.sh you@gmail.com"

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_DIR"
[ -f firebase/.firebaserc ] || die "شغّل سكربت الإعداد أولاً: bash ~/Ha/scripts/cloudshell-setup.sh"
PROJECT_ID=$(node -e "console.log(JSON.parse(require('fs').readFileSync('firebase/.firebaserc')).projects.default)")
[ "$PROJECT_ID" = "medk-app-261126-7730" ] && die "هذا مشروع MED-K وليس مشروع جيب"
c_ok "المشروع: $PROJECT_ID"

# ── 1. web app config ─────────────────────────────────────────────────────────
c_step "إعداد تطبيق الويب للوحة"
APP_ID=$(firebase apps:list WEB --project "$PROJECT_ID" --json 2>/dev/null \
  | node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>{try{const r=JSON.parse(s).result||[];console.log(r[0]?r[0].appId:'')}catch{console.log('')}})")
if [ -z "$APP_ID" ]; then
  firebase apps:create WEB "Jeeb Admin" --project "$PROJECT_ID" >/dev/null
  APP_ID=$(firebase apps:list WEB --project "$PROJECT_ID" --json \
    | node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>console.log((JSON.parse(s).result||[])[0].appId))")
fi
[ -n "$APP_ID" ] || die "تعذّر إنشاء تطبيق الويب"
firebase apps:sdkconfig WEB "$APP_ID" --project "$PROJECT_ID" --json \
  | node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>{const j=JSON.parse(s);const c=(j.result&&(j.result.sdkConfig||j.result))||{};
      if(!c.apiKey) process.exit(1);
      require('fs').writeFileSync('firebase/hosting/admin/config.json', JSON.stringify(c,null,2)+'\n')})" \
  || die "تعذّر قراءة إعداد تطبيق الويب"
c_ok "config.json ($APP_ID)"

# ── 2. owner ──────────────────────────────────────────────────────────────────
c_step "تعيين المالك: $OWNER"
gcloud services enable firestore.googleapis.com --project "$PROJECT_ID" >/dev/null
TOKEN=$(gcloud auth print-access-token)
DOC="https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/owners/$OWNER"
CODE=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" "$DOC")
if [ "$CODE" = 404 ]; then
  NOW=$(date -u +%Y-%m-%dT%H:%M:%SZ)
  curl -fsS -X PATCH -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
    "$DOC?currentDocument.exists=false" -d "{\"fields\":{\"addedAt\":{\"timestampValue\":\"$NOW\"}}}" >/dev/null \
    || die "تعذّر إنشاء owners/$OWNER"
  c_ok "صار $OWNER مالكاً"
elif [ "$CODE" = 200 ]; then
  c_ok "$OWNER مالك من قبل"
else
  die "Firestore ردّ بـ $CODE"
fi

# ── 3. deploy ─────────────────────────────────────────────────────────────────
c_step "نشر القواعد واللوحة"
if [ ! -s firebase/hosting/update.json ]; then
  curl -fsS "https://$PROJECT_ID.web.app/update.json?t=$(date +%s)" -o firebase/hosting/update.json 2>/dev/null || rm -f firebase/hosting/update.json
fi
( cd firebase && timeout 300 firebase deploy --only firestore:rules,hosting --project "$PROJECT_ID" --force --non-interactive </dev/null )
c_ok "تم"

cat <<MSG

✅ لوحة المالك جاهزة
  الرابط:  https://$PROJECT_ID.web.app/admin/
  ادخل بحساب Google نفسه: $OWNER

تثبيتها كتطبيق على الهاتف: افتح الرابط في Chrome ← ⋮ ← «إضافة إلى الشاشة الرئيسية» (أو «تثبيت التطبيق»).
أول شيء: «العروض» ← ضع اسمك ورقم RIP بريدي موب حتى يظهر الدفع بالتحويل في التطبيق.
MSG

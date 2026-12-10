#!/usr/bin/env bash
# ─────────────────────────────────────────────────────────────────────────────
#  Jeeb App — one-shot setup for Google Cloud Shell (https://shell.cloud.google.com)
#
#  Creates/uses a Firebase project, links billing (Blaze), enables APIs, creates Firestore,
#  registers the Android app + signing key, deploys rules/indexes/functions/hosting,
#  installs the Android SDK, builds a signed release APK and publishes it at
#  https://<project>.web.app/jeeb.apk so you can install it straight from your phone.
#
#  Usage:   bash scripts/cloudshell-setup.sh [PROJECT_ID]
#  Safe to re-run: every step checks what already exists and continues from there.
#  One manual step: enabling "Google" sign-in in the Firebase console (the script waits for it).
# ─────────────────────────────────────────────────────────────────────────────
set -euo pipefail
trap 'printf "\n\033[1;31m✘ توقف السكربت عند السطر %s (الأمر: %s). أرسل هذه الرسالة كما هي.\033[0m\n" "$LINENO" "$BASH_COMMAND" >&2' ERR

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
KEYS_DIR="$HOME/jeeb-keys"          # keystore + chosen project id live here (back this folder up!)
PACKAGE="com.jeeb.app"
FIRESTORE_LOCATION="eur3"           # functions run in europe-west1
SDK_DIR="${ANDROID_HOME:-$HOME/android-sdk}"

c_ok()   { printf '\033[1;32m✔ %s\033[0m\n' "$*"; }
c_step() { printf '\n\033[1;36m▶ %s\033[0m\n' "$*"; }
c_warn() { printf '\033[1;33m! %s\033[0m\n' "$*"; }
die()    { printf '\033[1;31m✘ %s\033[0m\n' "$*" >&2; exit 1; }
json()   { node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>{try{const o=JSON.parse(s);const v=($1);if(v!==undefined&&v!==null)console.log(v)}catch(e){}})"; }

mkdir -p "$KEYS_DIR"

# ── 0. tools ────────────────────────────────────────────────────────────────
c_step "التحقق من الأدوات / Checking tools"
command -v gcloud >/dev/null || die "gcloud غير موجود — شغّل هذا السكربت داخل Google Cloud Shell."
command -v node >/dev/null   || die "Node.js غير موجود."
# Functions run on Node 24, which needs a recent Firebase CLI (v14+).
FB_MAJOR=$(firebase --version 2>/dev/null | cut -d. -f1 || true)
if [ -z "$FB_MAJOR" ] || [ "$FB_MAJOR" -lt 14 ]; then
  c_warn "تحديث Firebase CLI…"
  npm install -g firebase-tools@latest >/dev/null 2>&1 || sudo npm install -g firebase-tools@latest >/dev/null
  hash -r
fi
JAVA_MAJOR=$(java -version 2>&1 | sed -nE 's/.*version "([0-9]+).*/\1/p' | head -1 || true)
if [ -z "${JAVA_MAJOR}" ] || [ "${JAVA_MAJOR}" -lt 17 ]; then
  c_warn "تثبيت JDK 17…"
  sudo apt-get update -qq && sudo apt-get install -y -qq openjdk-17-jdk-headless >/dev/null
  export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64; export PATH="$JAVA_HOME/bin:$PATH"
fi
c_ok "gcloud, node $(node -v), firebase $(firebase --version), java $(java -version 2>&1 | sed -n 1p)"

# ── 1. firebase login ───────────────────────────────────────────────────────
c_step "تسجيل الدخول إلى Firebase CLI"
if ! firebase projects:list --json >/dev/null 2>&1; then
  c_warn "افتح الرابط الذي سيظهر، وافق، ثم الصق الرمز هنا."
  firebase login --no-localhost
fi
c_ok "Firebase CLI جاهز"

# ── 2. project ──────────────────────────────────────────────────────────────
PROJECT_ID="${1:-$(cat "$KEYS_DIR/project" 2>/dev/null || true)}"
if [ -z "$PROJECT_ID" ]; then
  # Reuse a Jeeb project created by an earlier run (Cloud Shell's home folder may have been reset).
  PROJECT_ID=$(gcloud projects list --filter='projectId~^jeeb- AND lifecycleState=ACTIVE' --format='value(projectId)' --sort-by=createTime 2>/dev/null | sed -n 1p || true)
  [ -n "$PROJECT_ID" ] && c_ok "وُجد مشروع سابق: $PROJECT_ID — سيُعاد استخدامه"
fi
if [ -z "$PROJECT_ID" ]; then
  PROJECT_ID="jeeb-$(node -e "const c='abcdefghijklmnopqrstuvwxyz0123456789';const b=require('crypto').randomBytes(6);let s='';for(const x of b)s+=c[x%c.length];console.log(s)")"
fi
echo "$PROJECT_ID" > "$KEYS_DIR/project"
c_step "المشروع: $PROJECT_ID"
if ! gcloud projects describe "$PROJECT_ID" >/dev/null 2>&1; then
  # gcloud creates the Cloud project (clear error messages), then Firebase is added on top.
  if ! gcloud projects create "$PROJECT_ID" --name="Jeeb App"; then
    rm -f "$KEYS_DIR/project"
    die "تعذّر إنشاء مشروع Google Cloud (انظر السبب بالأعلى). إن كان السبب حدّ عدد المشاريع فاحذف مشروعاً قديماً من https://console.cloud.google.com/cloud-resource-manager أو أعد التشغيل مع اسم مشروع موجود: bash ~/Ha/scripts/cloudshell-setup.sh <PROJECT_ID>"
  fi
  sleep 10
  for attempt in 1 2 3; do
    firebase projects:addfirebase "$PROJECT_ID" && break
    if [ "$attempt" = 3 ]; then
      tail -n 15 firebase-debug.log 2>/dev/null || true
      die "تعذّر إضافة Firebase للمشروع. افتح https://console.firebase.google.com مرة واحدة ووافق على الشروط، ثم أعد تشغيل نفس الأمر."
    fi
    sleep 20
  done
elif ! firebase projects:list --json | json "o.result.map(p=>p.projectId).join('\n')" | grep -qx "$PROJECT_ID"; then
  firebase projects:addfirebase "$PROJECT_ID"
fi
gcloud config set project "$PROJECT_ID" >/dev/null 2>&1
c_ok "المشروع جاهز"

# ── 3. billing (Blaze — Cloud Functions requires it) ────────────────────────
c_step "ربط الفوترة (خطة Blaze مطلوبة للدوال السحابية؛ الاستخدام الصغير يبقى غالباً ضمن الحصة المجانية)"
if [ "$(gcloud billing projects describe "$PROJECT_ID" --format='value(billingEnabled)' 2>/dev/null)" != "True" ]; then
  find_billing() { gcloud billing accounts list --filter='open=true' --format='value(name)' 2>/dev/null | sed -n 1p || true; }
  BILLING=$(find_billing)
  if [ -z "$BILLING" ]; then
    echo
    echo "  ┌────────────────────────────────────────────────────────────────────────────┐"
    echo "  │ لا يوجد حساب فوترة. افتح الرابط التالي وأنشئ حساباً (بطاقة Visa أو Mastercard).     │"
    echo "  │ Google تعطي رصيداً تجريبياً، والاستخدام الصغير يبقى غالباً مجانياً ضمن الحصة المجانية. │"
    echo "  └────────────────────────────────────────────────────────────────────────────┘"
    echo "  https://console.cloud.google.com/billing/create"
    echo
    echo "  السكربت ينتظر ويتحقق تلقائياً كل 20 ثانية… (لا تغلق هذه النافذة)"
    until [ -n "$BILLING" ]; do sleep 20; printf '.'; BILLING=$(find_billing); done; echo
  fi
  gcloud billing projects link "$PROJECT_ID" --billing-account="${BILLING##*/}" >/dev/null
fi
c_ok "الفوترة مفعّلة"

# ── 4. APIs ─────────────────────────────────────────────────────────────────
c_step "تفعيل واجهات Google Cloud (قد يستغرق دقيقة)"
gcloud services enable --project "$PROJECT_ID" \
  firestore.googleapis.com cloudfunctions.googleapis.com cloudbuild.googleapis.com \
  artifactregistry.googleapis.com run.googleapis.com eventarc.googleapis.com pubsub.googleapis.com \
  fcm.googleapis.com identitytoolkit.googleapis.com firebaseappcheck.googleapis.com \
  firebasehosting.googleapis.com storage.googleapis.com >/dev/null
c_ok "الواجهات مفعّلة"

# ── 5. Firestore ────────────────────────────────────────────────────────────
c_step "قاعدة بيانات Firestore"
if ! gcloud firestore databases describe --database='(default)' --project "$PROJECT_ID" >/dev/null 2>&1; then
  gcloud firestore databases create --location="$FIRESTORE_LOCATION" --project "$PROJECT_ID" >/dev/null
fi
c_ok "Firestore ($FIRESTORE_LOCATION)"

# ── 6. signing key ──────────────────────────────────────────────────────────
c_step "مفتاح التوقيع"
KS="$KEYS_DIR/release.jks"; KS_PASS_FILE="$KEYS_DIR/password"
if [ ! -f "$KS" ]; then
  echo "$(node -e "const c='ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789';const b=require('crypto').randomBytes(24);let s='';for(const x of b)s+=c[x%c.length];console.log(s)")" > "$KS_PASS_FILE"
  keytool -genkeypair -keystore "$KS" -alias jeeb -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$(cat "$KS_PASS_FILE")" -keypass "$(cat "$KS_PASS_FILE")" -dname "CN=Jeeb App" >/dev/null 2>&1
fi
KS_PASS=$(cat "$KS_PASS_FILE")
cat > "$REPO_DIR/keystore.properties" <<EOF
storeFile=$KS
storePassword=$KS_PASS
keyAlias=jeeb
keyPassword=$KS_PASS
EOF
SHA1=$(keytool -list -v -keystore "$KS" -alias jeeb -storepass "$KS_PASS" | sed -nE 's/^\s*SHA1: (.*)$/\1/p')
SHA256=$(keytool -list -v -keystore "$KS" -alias jeeb -storepass "$KS_PASS" | sed -nE 's/^\s*SHA256: (.*)$/\1/p')
[ -n "$SHA1" ] && [ -n "$SHA256" ] || die "تعذّرت قراءة بصمة المفتاح"
c_ok "SHA-1 $SHA1"

# ── 7. Android app in Firebase ──────────────────────────────────────────────
c_step "تسجيل تطبيق Android في Firebase"
APP_ID=$(firebase apps:list ANDROID --project "$PROJECT_ID" --json | json "(o.result.find(a=>a.packageName==='$PACKAGE')||{}).appId")
if [ -z "$APP_ID" ]; then
  APP_ID=$(firebase apps:create ANDROID "Jeeb App" --package-name "$PACKAGE" --project "$PROJECT_ID" --json | json "o.result.appId")
fi
[ -n "$APP_ID" ] || die "تعذّر إنشاء تطبيق Android"
for SHA in "$SHA1" "$SHA256"; do
  firebase apps:android:sha:create "$APP_ID" "$SHA" --project "$PROJECT_ID" >/dev/null 2>&1 || true
done
c_ok "App ID $APP_ID"

# ── 8. Google sign-in (the one manual step) + google-services.json ──────────
c_step "تفعيل تسجيل الدخول بـ Google"
GS="$REPO_DIR/app/google-services.json"; TMP_GS="$(mktemp)"
has_web_client() {
  rm -f "$TMP_GS"
  firebase apps:sdkconfig ANDROID "$APP_ID" --project "$PROJECT_ID" --out "$TMP_GS" --non-interactive >/dev/null 2>&1 </dev/null \
    && grep -q '"client_type": *3' "$TMP_GS"
}
if ! has_web_client; then
  echo
  echo "  ┌──────────────────────────────────────────────────────────────────────────┐"
  echo "  │ خطوة يدوية واحدة: افتح الرابط التالي ← Add new provider ← Google ← Enable ← Save │"
  echo "  └──────────────────────────────────────────────────────────────────────────┘"
  echo "  https://console.firebase.google.com/project/$PROJECT_ID/authentication/providers"
  echo
  echo "  السكربت ينتظر ويتحقق تلقائياً كل 15 ثانية…"
  until has_web_client; do sleep 15; printf '.'; done; echo
fi
mv "$TMP_GS" "$GS"
c_ok "app/google-services.json"

# ── 9. Android SDK + build ──────────────────────────────────────────────────
c_step "Android SDK"
if [ ! -x "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" ]; then
  mkdir -p "$SDK_DIR/cmdline-tools"; TMPZ="$(mktemp -d)"
  curl -fsSL -o "$TMPZ/tools.zip" https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q "$TMPZ/tools.zip" -d "$TMPZ" && rm -rf "$SDK_DIR/cmdline-tools/latest" && mv "$TMPZ/cmdline-tools" "$SDK_DIR/cmdline-tools/latest"
  rm -rf "$TMPZ"
fi
export ANDROID_HOME="$SDK_DIR"
yes | "$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null 2>&1 || true
"$SDK_DIR/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0" "platform-tools" >/dev/null
echo "sdk.dir=$SDK_DIR" > "$REPO_DIR/local.properties"
c_ok "SDK في $SDK_DIR"

c_step "بناء APK الموقّع (5–10 دقائق في أول مرة)"
MEM_MB=$(awk '/MemTotal/{print int($2/1024)}' /proc/meminfo); HEAP=$(( MEM_MB * 55 / 100 )); [ "$HEAP" -gt 4096 ] && HEAP=4096
( cd "$REPO_DIR" && ./gradlew --no-daemon --console=plain assembleRelease \
    -Pjeeb.inviteHost="$PROJECT_ID.web.app" \
    -Pjeeb.updateManifestUrl="https://$PROJECT_ID.web.app/update.json" \
    -Dorg.gradle.jvmargs="-Xmx${HEAP}m -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process )
APK="$REPO_DIR/app/build/outputs/apk/release/app-release.apk"
[ -f "$APK" ] || die "فشل البناء"
cp "$APK" "$REPO_DIR/firebase/hosting/jeeb.apk"
# Forced-update manifest for this build: every installed copy older than this versionCode must update.
VERSION_CODE=$(grep -oP 'versionCode = \K[0-9]+' "$REPO_DIR/app/build.gradle.kts")
VERSION_NAME=$(grep -oP 'versionName = "\K[^"]+' "$REPO_DIR/app/build.gradle.kts")
node -e "require('fs').writeFileSync('$REPO_DIR/firebase/hosting/update.json', JSON.stringify({versionCode:$VERSION_CODE,versionName:'$VERSION_NAME',apkUrl:'https://$PROJECT_ID.web.app/jeeb.apk',force:true,notes:[]},null,2)+'\n')"
c_ok "APK: $(du -h "$APK" | cut -f1)"

# ── 10. deploy backend ──────────────────────────────────────────────────────
c_step "نشر القواعد والفهارس والدوال والاستضافة"
cd "$REPO_DIR/firebase"
echo "{ \"projects\": { \"default\": \"$PROJECT_ID\" } }" > .firebaserc
# Side-loaded APKs can't pass Play Integrity, so App Check is not enforced on functions (Auth + rules still apply).
echo "ENFORCE_APP_CHECK=false" > functions/.env
node -e "const f='hosting/.well-known/assetlinks.json';const fs=require('fs');const a=JSON.parse(fs.readFileSync(f));a[0].target.sha256_cert_fingerprints=['$SHA256'];fs.writeFileSync(f,JSON.stringify(a,null,2)+'\n')"
( cd functions && npm ci --silent >/dev/null )
firebase hosting:sites:create "$PROJECT_ID" --project "$PROJECT_ID" >/dev/null 2>&1 || true
for attempt in 1 2 3 4; do
  if firebase deploy --only firestore,functions,hosting --project "$PROJECT_ID" --force --non-interactive; then break; fi
  [ "$attempt" = 4 ] && die "فشل النشر. أعد تشغيل نفس الأمر بعد دقائق (أذونات Eventarc تحتاج أحياناً وقتاً في أول نشر)."
  c_warn "إعادة المحاولة بعد 60 ثانية (طبيعي في أول نشر للدوال)…"; sleep 60
done
c_ok "تم النشر"

# ── done ────────────────────────────────────────────────────────────────────
cat <<EOF

════════════════════════════════════════════════════════════════════════════
  ✅ جاهز!

  📱 نزّل التطبيق على هاتفك من:   https://$PROJECT_ID.web.app/jeeb.apk
     (اسمح بالتثبيت من مصادر غير معروفة عند الطلب)

  🔗 روابط الدعوة ستكون بالشكل:  https://$PROJECT_ID.web.app/invite/…
  🛠  لوحة Firebase:              https://console.firebase.google.com/project/$PROJECT_ID

  ℹ️  إن كانت النسخة التجريبية مثبتة على هاتفك فاحذفها أولاً (مفتاح توقيع مختلف).

  ⚠️  احتفظ بنسخة من المجلد $KEYS_DIR (مفتاح التوقيع وكلمة سره).
     بدونه لا يمكنك إصدار تحديثات تُثبَّت فوق النسخة الحالية.
     تنزيله:  cloudshell download $KS
════════════════════════════════════════════════════════════════════════════
EOF
command -v cloudshell >/dev/null && cloudshell download "$APK" 2>/dev/null || true

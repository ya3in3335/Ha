#!/usr/bin/env bash
# Publish a new version: every installed copy then shows the forced-update screen.
#   bash ~/Ha/scripts/cloudshell-release.sh "ميزة جديدة" "إصلاح مشكلة" ...
# Builds a signed APK with the next versionCode, uploads it as a GitHub release asset
# (free Firebase Hosting refuses APK files), checks the download works, then publishes
# update.json on Firebase Hosting. Run scripts/cloudshell-setup.sh once before this.
set -euo pipefail
c_ok()   { printf '\033[1;32m✔ %s\033[0m\n' "$*"; }
c_step() { printf '\n\033[1;36m▶ %s\033[0m\n' "$*"; }
die()    { printf '\033[1;31m✘ %s\033[0m\n' "$*" >&2; exit 1; }

REPO_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
GH_REPO="ya3in3335/Ha"
cd "$REPO_DIR"
[ -f keystore.properties ] && [ -f app/google-services.json ] && [ -f firebase/.firebaserc ] \
  || die "شغّل سكربت الإعداد أولاً: bash ~/Ha/scripts/cloudshell-setup.sh"
PROJECT_ID=$(node -e "console.log(JSON.parse(require('fs').readFileSync('firebase/.firebaserc')).projects.default)")
SDK_DIR=$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null || true)
export ANDROID_HOME="${SDK_DIR:-$HOME/android-sdk}"

# ── GitHub CLI (one-time sign-in) ───────────────────────────────────────────
c_step "GitHub"
if ! command -v gh >/dev/null; then
  mkdir -p "$HOME/bin"; export PATH="$HOME/bin:$PATH"
  URL=$(curl -fsSL https://api.github.com/repos/cli/cli/releases/latest | grep -oP '"browser_download_url": "\K[^"]+linux_amd64\.tar\.gz')
  curl -fsSL "$URL" | tar xz -C /tmp && cp /tmp/gh_*_linux_amd64/bin/gh "$HOME/bin/gh"
fi
if ! gh auth status -h github.com >/dev/null 2>&1; then
  echo "افتح https://github.com/login/device من هاتفك وأدخل الرمز الذي سيظهر الآن:"
  gh auth login -h github.com -p https -w </dev/null || die "لم يكتمل تسجيل الدخول إلى GitHub"
fi
c_ok "GitHub: $(gh api user --jq .login)"

# ── next version ────────────────────────────────────────────────────────────
LIVE_CODE=$(curl -fsS "https://$PROJECT_ID.web.app/update.json?t=$(date +%s)" 2>/dev/null \
  | node -e "let s='';process.stdin.on('data',d=>s+=d).on('end',()=>{try{console.log(JSON.parse(s).versionCode||0)}catch(e){console.log(0)}})")
BASE_CODE=$(grep -oP 'versionCode = .*\?: \K[0-9]+' app/build.gradle.kts)
CODE=$(( (LIVE_CODE > BASE_CODE ? LIVE_CODE : BASE_CODE) + 1 ))
NAME="1.$((CODE - 1)).0"
TAG="v$CODE"
c_ok "الإصدار الجديد: $NAME (code $CODE)"

# ── build ───────────────────────────────────────────────────────────────────
c_step "بناء APK الموقّع"
MEM_MB=$(awk '/MemTotal/{print int($2/1024)}' /proc/meminfo); HEAP=$(( MEM_MB * 55 / 100 )); [ "$HEAP" -gt 4096 ] && HEAP=4096
./gradlew --no-daemon --console=plain :app:assembleRelease \
  -Pjeeb.versionCode="$CODE" -Pjeeb.versionName="$NAME" \
  -Pjeeb.inviteHost="$PROJECT_ID.web.app" \
  -Pjeeb.updateManifestUrl="https://$PROJECT_ID.web.app/update.json" \
  -Pjeeb.billingUrl="$(cat "$HOME/.jeeb-billing-url" 2>/dev/null || true)" \
  -Dorg.gradle.jvmargs="-Xmx${HEAP}m -Dfile.encoding=UTF-8" -Pkotlin.compiler.execution.strategy=in-process
OUT="$(mktemp -d)"; cp app/build/outputs/apk/release/app-release.apk "$OUT/jeeb.apk"; cp "$OUT/jeeb.apk" "$HOME/jeeb.apk"
c_ok "APK: $(du -h "$OUT/jeeb.apk" | cut -f1)"

# ── upload to GitHub releases ───────────────────────────────────────────────
c_step "رفع التطبيق إلى GitHub"
NOTES_MD=$(printf -- '- %s\n' "$@"); [ $# -eq 0 ] && NOTES_MD="تحسينات وإصلاحات"
gh release create "$TAG" "$OUT/jeeb.apk" --repo "$GH_REPO" --target "$(git rev-parse --abbrev-ref HEAD)" \
  --title "جيب $NAME" --notes "$NOTES_MD"
APK_URL="https://github.com/$GH_REPO/releases/download/$TAG/jeeb.apk"
for i in 1 2 3 4 5 6; do curl -fsSIL -o /dev/null "$APK_URL" && break; [ "$i" = 6 ] && die "رابط التحميل لا يعمل: $APK_URL (لم يُنشر التحديث)"; sleep 10; done
c_ok "$APK_URL"

# ── publish the manifest: this is what triggers the forced update ───────────
c_step "نشر إشعار التحديث الإجباري"
node -e '
const [code, name, url, ...notes] = process.argv.slice(1);
require("fs").writeFileSync("firebase/hosting/update.json",
  JSON.stringify({versionCode: +code, versionName: name, apkUrl: url, force: true, notes}, null, 2) + "\n");
' "$CODE" "$NAME" "$APK_URL" "$@"
( cd firebase && firebase deploy --only firestore:rules,hosting --project "$PROJECT_ID" --force --non-interactive )
c_ok "تم"
cat <<EOF

════════════════════════════════════════════════════════════════════════════
  ✅ نُشر الإصدار $NAME
  كل من يفتح التطبيق الآن تظهر له شاشة التحديث الإجباري ويثبّت النسخة الجديدة.
  رابط التحميل المباشر: $APK_URL
════════════════════════════════════════════════════════════════════════════
EOF

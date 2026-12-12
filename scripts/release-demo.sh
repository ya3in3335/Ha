#!/usr/bin/env bash
# Publish a new demo version. Every installed copy then shows the forced-update card.
# Usage: scripts/release-demo.sh 1.2.0 "ميزة جديدة" "إصلاح مشكلة" ...
set -euo pipefail
cd "$(dirname "$0")/.."
NAME="${1:?usage: release-demo.sh <versionName> [note ...]}"; shift
GRADLE=app/build.gradle.kts
CODE=$(( $(grep -oP 'versionCode = .*\?: \K[0-9]+' "$GRADLE") + 1 ))
sed -i -E "s/(versionCode = .*\?: )[0-9]+/\1$CODE/; s/(versionName = .*\?: )\"[^\"]*\"/\1\"$NAME\"/" "$GRADLE"
./gradlew --no-daemon :app:assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk demo/jeeb-demo.apk
BRANCH=$(git rev-parse --abbrev-ref HEAD)
python3 - "$CODE" "$NAME" "$BRANCH" "$@" <<'PY'
import json, sys
code, name, branch, *notes = sys.argv[1:]
m = {"versionCode": int(code), "versionName": name,
     "apkUrl": f"https://github.com/ya3in3335/Ha/raw/{branch}/demo/jeeb-demo.apk",
     "force": True, "notes": notes}
open("demo/update.json", "w", encoding="utf-8").write(json.dumps(m, ensure_ascii=False, indent=2) + "\n")
PY
echo "✅ v$NAME (code $CODE) جاهز. ادفع الـ APK و update.json معًا: git add demo $GRADLE && git commit && git push"

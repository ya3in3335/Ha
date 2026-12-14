#!/usr/bin/env bash
# Desktop end-to-end check of the engine layer: runs the exact yt-dlp command lines that the app's
# RequestFactory builds (written by the unit tests to app/build/engine-commands/*.args) with a desktop
# yt-dlp + ffmpeg, then verifies with ffprobe that the output exists and the streams were copied.
#
#   ./gradlew :app:testDebugUnitTest && scripts/engine-e2e.sh 480 audio_original audio_mp3
set -euo pipefail
cd "$(dirname "$0")/.."
presets=("${@:-480}")
for p in "${presets[@]}"; do
  args="app/build/engine-commands/$p.args"
  [ -f "$args" ] || { echo "missing $args (run the unit tests first)"; exit 1; }
  dir=$(sed -n 2p "$args")
  rm -rf "$dir"; mkdir -p "$dir"
  echo "== $p"
  mapfile -t cmd < "$args"
  yt-dlp -v "${cmd[@]}" > "$dir.log" 2>&1 || { tail -5 "$dir.log"; exit 1; }
  out=$(tail -n1 "$dir/filepath.txt")
  [ -f "$out" ] || { echo "no output file"; exit 1; }
  echo "   file : $(basename "$out") ($(du -h "$out" | cut -f1))"
  echo "   title: $(head -n1 "$dir/title.txt")"
  ffprobe -v error -show_entries stream=codec_type,codec_name,width,height -of compact=p=0 "$out" | sed 's/^/   /'
  grep -E "ffmpeg command line" "$dir.log" | grep -v -- "-c copy" | grep -E -- "-c:v|-vcodec" && { echo "   RE-ENCODE DETECTED"; exit 1; } || true
done
echo "OK"

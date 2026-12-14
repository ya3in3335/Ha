# SafiSave — universal video downloader for Android

> **بالعربية:** SafiSave تطبيق أندرويد مستقل (داخل مجلد `safisave/`) ينزّل الفيديو من أي رابط
> بالجودة الأصلية الحقيقية: يجلب أفضل بث فيديو وأفضل بث صوت كلٌّ على حدة ثم يدمجهما بـ ffmpeg
> **دون إعادة ترميز** (`-c copy`). المحرك (Python + yt-dlp + ffmpeg + aria2c) مدمج داخل التطبيق،
> فلا يحتاج أي خادم. الواجهة بالعربية والإنجليزية والفرنسية مع دعم كامل للاتجاه من اليمين لليسار.

SafiSave is a standalone Android app (Java, Material 3) living in its own Gradle project inside
this repository. It is independent of the Jeeb app at the repository root: it has its own
`settings.gradle`, wrapper, package name (`com.safisave.app`) and CI workflow.

It downloads videos from any link that [yt-dlp](https://github.com/yt-dlp/yt-dlp) supports (YouTube,
TikTok, Instagram, X, Facebook, Vimeo, Reddit, SoundCloud and about 1,800 other sites) at **true original
quality**, using yt-dlp running **on the device** through
[youtubedl-android](https://github.com/JunkFood02/youtubedl-android). There is no server and no third-party API.

## Why "original quality" is different here

Above 720p, YouTube and most sites serve **separate** video-only and audio-only streams (DASH).
Most downloaders take the single pre-merged 720p file. SafiSave instead:

1. downloads the best video stream **and** the best audio stream separately;
2. merges them with ffmpeg using **stream copy only** (`-c copy`). Nothing is ever re-encoded;
3. uses **MKV** by default, because MKV accepts every codec combination (AV1 + Opus, VP9 + Opus,
   H.264 + AAC) with zero re-encoding. MP4 is available as a "maximum compatibility" option.

| Preset | yt-dlp format | Output |
|---|---|---|
| Original / Maximum | `-f "bv*+ba/b" --merge-output-format mkv` | MKV, untouched streams |
| Best MP4 (compatible) | `-f "bv*[vcodec^=avc1]+ba[ext=m4a]/b[ext=mp4]/b" --merge-output-format mp4` | H.264 + AAC MP4 |
| 1080p / 720p / 480p | `-f "bv*[height<=N]+ba/b[height<=N]"` | MKV (or MP4) |
| Audio — original | `-f "ba/b" -x` (no `--audio-format`: the AAC/Opus stream is copied) | .m4a / .opus |
| Audio — MP3 320 | `-x --audio-format mp3 --audio-quality 0` | .mp3 |

Every download also gets `--embed-thumbnail --embed-metadata --embed-subs --embed-chapters`
and `--concurrent-fragments 8`. Turbo mode adds the bundled aria2c (`--downloader libaria2c.so`,
16 connections). If a container can't hold a cover image (e.g. WebM audio), the job is retried
automatically without `--embed-thumbnail`.

The format picker also lists **the real streams** the site offers, with resolution, fps, codec,
bitrate and estimated size, so you can check the true maximum before downloading. A video-only
stream you pick is merged with the best audio (`<id>+ba`).

## Features

- **Share sheet**: share a link from TikTok / YouTube / Instagram / a browser into SafiSave (`ACTION_SEND text/plain`),
  or "open with" for links of common video sites (`ACTION_VIEW http/https`).
- **Clipboard detection**: a copied link is offered when the app opens.
- **Download queue** in a foreground service: 1–3 jobs at once, pause / resume / cancel / retry,
  per-job notifications with progress, speed, ETA and Pause / Cancel actions.
  Cancelling kills yt-dlp **and** its ffmpeg / aria2c child processes (found through `/proc` by the job's working directory).
  Jobs interrupted by a process death resume from their `.part` files; jobs that failed because the
  network dropped are retried automatically when it comes back.
- **Playlists**: pick the items, they download one after another into a folder named after the playlist.
- **Batch mode**: paste many links (one per line) and queue them all.
- **Saving**: `Movies/SafiSave` (videos) or `Music/SafiSave` (audio) through MediaStore on Android 10+,
  so files appear in the gallery and music apps, or a folder of your choice (Storage Access Framework).
- **History** (Room): tap to play, long-press to share, delete the file or remove the entry.
- **Cookies**: import a Netscape `cookies.txt` for private, age-restricted or Instagram content (`--cookies`).
- **Custom commands**: run raw yt-dlp flags and save them as templates.
- **Subtitles**: choose languages (including original-language auto captions); they are downloaded and embedded.
- **SponsorBlock** (optional): `--sponsorblock-remove sponsor,selfpromo`.
- Readable errors: geo-blocked, private video, login required, unsupported link, no storage space, network lost.
- English, **Arabic** (full RTL) and French. All strings are resources, generated from one table
  (`scripts/gen_strings.py`) so the three languages never drift apart.

### Interface

Material 3 with dynamic colour (Android 12+), dark mode by default, and motion everywhere:

- an animated **aurora mesh gradient** drifting slowly behind all screens (`MeshGradientView`);
- translucent "glass" cards with layered, primary-tinted shadows that **tilt in 3D toward your finger**,
  sink slightly when pressed and spring back (`TiltCardView`);
- the Home screen is a **MotionLayout** scene (idle → preview) whose progress is driven by a real
  `SpringAnimation`, not a fixed tween;
- **shared-element container transforms**: link preview card → format picker header, and the
  Download button → queue screen, with a spring interpolator (`SpringInterpolator`);
- a circular **progress ring with a glowing gradient sweep** that moves on a spring, speed and ETA
  counters that glide instead of snapping (`SmoothCounterView`), and a **success morph** (ring closes,
  check mark draws itself) with haptic feedback when a download finishes (`ProgressRingView`).

## Architecture

```
safisave/app/src/main/java/com/safisave/app/
├── SafiSaveApp.java          Application: theme, dynamic colour, engine init
├── engine/                   yt-dlp wrapper (no UI)
│   ├── EngineManager         init YoutubeDL + FFmpeg + Aria2c off the main thread, updates, weekly check
│   ├── Preset                quality presets → yt-dlp format selectors
│   ├── RequestFactory        builds the full yt-dlp command for a job
│   ├── InfoFetcher           --dump-single-json → MediaInfo (formats, subtitles, playlists)
│   ├── ProgressParser        yt-dlp / aria2c console lines → overall progress, speed, ETA, phase
│   ├── ErrorMapper           yt-dlp errors → readable, translated messages
│   └── ProcessKiller         kills ffmpeg / aria2c children of a cancelled job
├── service/                  DownloadService (foreground queue), MediaSaver, notifications, ProgressBus
├── data/                     Room database (downloads, command templates), Settings
└── ui/                       MainActivity, Home / Format / Playlist / Queue / History / Settings, Commands
    └── widget/               MeshGradientView, TiltCardView, ProgressRingView, SmoothCounterView, springs
```

## Build

Requirements: JDK 17+ and the Android SDK (platform 35). Android Studio (Ladybug or newer) opens
the **`safisave/`** folder directly, with no manual steps.

```bash
cd safisave
./gradlew :app:assembleDebug        # or assembleRelease
# APKs: app/build/outputs/apk/<debug|release>/SafiSave-<version>-<abi>.apk
./gradlew :app:testDebugUnitTest    # engine unit tests
```

Debug and release builds are both signed with the repository key `app/safisave-debug.jks`
(password `safisave`), so every build can be installed over the previous one. For a public release,
replace it with your own key.

CI: `.github/workflows/safisave.yml` builds on every push to `safisave/**`, runs the tests and publishes
the APKs as the GitHub release **`safisave-latest`**.

### ABI splits and APK size

The engine bundles Python, yt-dlp, ffmpeg, ffprobe, aria2c and QuickJS as native libraries for four
ABIs. A single APK with all of them is about **228 MB**, so the build produces **one APK per ABI**
plus a universal one:

| APK | Size (v1.0.0) | For |
|---|---|---|
| `arm64-v8a` | ~67 MB | almost all phones from 2017 onwards: **use this one** |
| `armeabi-v7a` | ~60 MB | older 32-bit phones |
| `x86_64` / `x86` | ~70 / ~66 MB | emulators, Chromebooks |
| `universal` | ~228 MB | any device, if unsure |

Each split gets its own `versionCode` (`base × 10 + abi`) so updates install cleanly.
`android:extractNativeLibs="true"` and `useLegacyPackaging` are required: the binaries must be
extracted to disk to be executed. On first launch the app unpacks Python (a few seconds, shown as
"Preparing engine…"); after that it starts instantly.

## Updating yt-dlp

Sites change their APIs often, and an outdated yt-dlp is the most common reason downloads fail.

- **In the app**: Settings → Engine → *Update yt-dlp now*. It calls
  `YoutubeDL.getInstance().updateYoutubeDL(app, UpdateChannel.STABLE)` and downloads the latest
  stable yt-dlp into private storage. No app update is needed.
- **Automatically**: when *Check for updates weekly* is on (the default), the app checks once a week at start-up.
- **Bundled version**: bump `io.github.junkfood02.youtubedl-android:*` in `app/build.gradle`.

## Testing

1. **Unit tests** (`./gradlew :app:testDebugUnitTest`): progress parsing on real yt-dlp / aria2c lines,
   error classification, format parsing on real `--dump-single-json` output, and the exact command line
   produced for every preset (written to `app/build/engine-commands/*.args`).
2. **Desktop engine end-to-end** (`scripts/engine-e2e.sh 480 audio_original audio_mp3`): runs those exact
   command lines with a desktop yt-dlp + ffmpeg on a public DASH stream (separate video and audio tracks),
   then checks with ffprobe that the file exists and that the merge used `-c copy`.
3. **On a device**: Settings → Engine → *Engine self-test* queues *Big Buck Bunny* (Blender Foundation, CC BY 3.0,
   4K60) with the Original preset, which tests download + merge on the phone itself.

## Licence and distribution (read before publishing)

- **GPL-3.0.** youtubedl-android is GPL-3.0 and SafiSave links it, so SafiSave is released under the
  **GNU GPL v3.0** (see [`LICENSE`](LICENSE)). If you distribute the APK you must also make the
  complete source code available under the same licence. yt-dlp itself is released under the Unlicense,
  and ffmpeg is LGPL/GPL.
- **Not for Google Play.** Google Play's Developer Policy prohibits apps that download content from YouTube
  in violation of YouTube's Terms of Service, and such apps are routinely removed. Plan to distribute
  SafiSave as a **sideloaded APK, on F-Droid, or through GitHub Releases** (which the CI workflow already does).
- **Use it responsibly.** On first launch the app reminds users to download only content they own,
  content they have permission to download, or content under a licence that allows it, and to respect
  copyright and each site's terms.

# Glass fork — دليل هذا الـ fork

هذا المجلد (`glass-music/`) نسخة شخصية من [MetrolistGroup/Metrolist](https://github.com/MetrolistGroup/Metrolist)
(GPL-3.0) بواجهة زجاجية. المواصفة الكاملة في [`docs/glass/BRIEF.md`](docs/glass/BRIEF.md) — اقرأها قبل أي تعديل،
ثم `CLAUDE.md` و `AGENTS.md` الأصليين (قواعد الكود والنصوص فيهما سارية هنا، باستثناء رفض "Liquid Glass UI"
الذي هو قرار صيانة للمشروع الأم: واجهتنا فرق دائم لن يُدمج في الأعلى، ولا نفتح PR نحو الأصل).

## موقع المشروع داخل المستودع

- المستودع `ya3in3335/Ha` يحمل تطبيق «جيب» في الجذر. هذا المجلد منفصل عنه تمامًا: Gradle مستقل، لا يشارك شيئًا.
- الأصل مستورد كـ **git subtree** (مضغوط) من فرع `main` للأصل، فيبقى سحب التحديثات ممكنًا.
- الوحدتان الفرعيتان `metroproto` و `libopus` مسجّلتان في `.gitmodules` بجذر المستودع.

```bash
# بعد الاستنساخ
git submodule update --init glass-music/metroproto glass-music/opusDecoder/src/main/jni/libopus

# سحب تحديثات الأصل (شهريًا)
git subtree pull --prefix=glass-music https://github.com/MetrolistGroup/Metrolist.git main --squash
# ثم حدّث مؤشري الوحدتين الفرعيتين إلى ما يشير إليه الأصل إن تغيّرا.
# ثم أعد تطبيق إزالة اسم YouTube Music من النصوص (عند تضارب في strings.xml خذ نسخة الأصل ثم شغّل هذا):
python3 glass-music/scripts/glass_debrand.py
```

## الخطوط الحمراء (مختصر — التفصيل في BRIEF.md)

- لا تعديل على `innertubex` إلا برفع `innerTubeXVersion` في `gradle.properties`.
- لا لمس لـ playback / MusicService / Media3 / DataSource / التخزين المؤقت.
- لا مصادر بث أخرى، لا إعلانات، لا تتبّع، لا Crashlytics. نبني نكهة `foss` فقط (بلا Sentry وبلا مُحدِّث).
- لا تغيير لمخطط قاعدة البيانات إلا بـ migration مختبَرة.
- لا حذف لميزة قائمة دون سؤال. لا رفع لـ minSdk فوق 24. لا حذف لـ LICENSE أو النسب.
- أسماء حزم الكود `com.metrolist.*` تبقى كما هي.

## أين تذهب تعديلاتنا (لتقليل تضارب الدمج)

| ماذا | أين |
| --- | --- |
| الأيقونة | `androidApp/src/foss/res/drawable/` — ملفات جديدة تتجاوز أيقونة الأصل بآلية دمج الموارد |
| واجهتنا (كل الشاشات) | ملفات جديدة تحت `androidApp/src/main/kotlin/com/metrolist/android/glass/` — تستعمل المحرّك فقط: `PlayerConnection` و ViewModels المشتركة وقاعدة البيانات و `SongDownloadManager` |
| نظام الزجاج | `shared/src/commonMain/kotlin/com/metrolist/shared/ui/glass/` و `ui/theme/GlassTokens.kt` |
| النصوص | `values/` و `values-ar/` و `values-fr/` بمفاتيح تبدأ بـ `glass_` |
| تعديلات ملفات الأصل | بأقل عدد أسطر ممكن، وكل واحد مسجّل في الجدول أدناه |

### تعديلات ملفات الأصل (permanent diff)

| الملف | التعديل | المرحلة |
| --- | --- | --- |
| `androidApp/build.gradle.kts` | `applicationId` → `com.glassmusic.player` | 1 |
| `shared/src/commonMain/composeResources/values/strings.xml` | `app_name` / `app_name_debug` | 1 |
| `gradle/libs.versions.toml` · `shared/build.gradle.kts` | اعتمادية `haze` و `haze-glass` 2.2.0 | 2 |
| `settings/Settings.kt` · `constants/PreferenceKeys.kt` | تفضيل `glassIntensity`؛ افتراضيات اللون: أخضر `#1DB954`، لوحة VIBRANT، Material You معطّل (والأخضر نفسه مفروض على الأزرار في `GlassApp`) | 3 |
| `androidApp/.../MainActivity.kt` | استدعاء `GlassApp` بدل `MetrolistApp` (سطر واحد تقريبًا) | 3 |
| `composeResources/values{,-ar,-fr}/strings.xml` | مفاتيح `glass_*` في آخر الملف | 2 |
| `composeResources/values*/strings.xml` (كل اللغات) | إزالة اسم «YouTube Music» من النصوص — يولّدها `scripts/glass_debrand.py` | 2 |

## الواجهة

`MainActivity` يرسم `GlassApp` (واجهتنا) بدل `MetrolistApp`. كود واجهة الأصل باقٍ في الملفات دون استدعاء
(يحذفه R8 من الـ APK) — لا نحذفه فعليًا لأن المحرّك يستورد منه أجزاء ولأن حذفه يجعل كل سحب شهري تضاربًا.
شاشة تسجيل الدخول (WebView) هي الوحيدة المأخوذة من الأصل كما هي.

الشاشات: الرئيسية، البحث، المكتبة، الإعدادات (تبويبات) + صفحات الألبوم والقائمة والفنان والمعجبات والتنزيلات
(`GlassDetailScreens.kt`) + المشغّل الكامل والمصغّر (`GlassPlayer.kt`). ألوان الخلفيات تُستخرج من غلاف الأغنية
(`rememberArtworkColor`)، والأخضر `#1DB954` للعناصر النشطة.

## البناء

يحتاج JDK 25 (≥ 25.0.5.1) و Android SDK Platform 37.2 (`scripts/deps.sh` يجهّزهما). النكهة الوحيدة التي نبنيها:

```bash
cd glass-music
./gradlew :androidApp:assembleFossRelease
# الناتج: androidApp/build/outputs/apk/foss/release/
```

التوقيع عبر متغيرات البيئة التي يقرؤها الأصل أصلًا: `KEYSTORE_PATH` `KEYSTORE_PASSWORD` `KEY_ALIAS` `KEY_PASSWORD`.
لا يُرفع أي مفتاح توقيع إلى المستودع (المستودع عام).

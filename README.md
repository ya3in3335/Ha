# جيب حتى يفرغ الجيب — Jeeb App

تطبيق Android لفرق المحلات: جهّز قائمة ما يجب جلبه غداً، مقسّمة حسب الفروع/الأقسام، وشاركها مع فريقك
لحظياً، ثم تابع الاستلام سلعةً بسلعة — حتى مع انقطاع الإنترنت.

*An Android app for shop teams to prepare tomorrow's shopping/order list by branch, share it in real time,
and track receiving item by item — online or offline.*

<p>
<img src="docs/screenshots/06_list_details.png" width="200">
<img src="docs/screenshots/04_home.png" width="200">
<img src="docs/screenshots/08_add_item.png" width="200">
<img src="docs/screenshots/07_list_details_dark.png" width="200">
</p>

> اللقطات أعلاه مولّدة آلياً من الشاشات الحقيقية عبر Robolectric مع **بيانات اختبار** (`ScreenshotTest`) — ليست بيانات حقيقية.

---

## الميزات

- **تسجيل دخول إلزامي** بحساب Google (Google Identity Services / Credential Manager + Firebase Auth).
- **اسم مستخدم فريد** بعد أول دخول: إنجليزي/أرقام/`_`، غير حساس لحالة الأحرف، أسماء محجوزة ممنوعة،
  يُحجز ذرّياً على الخادم، ولا يمكن تجاوزه.
- **مساحات عمل معزولة** — مستخدم واحد يمكن أن ينتمي لعدة محلات ويبدّل بينها.
- **أدوار وصلاحيات**: مسؤول / عضو، مع 8 صلاحيات قابلة للتخصيص لكل عضو. لا يمكن إزالة آخر مسؤول.
- **دعوات آمنة**: رمز عشوائي (يُخزَّن مجزّأً SHA-256 فقط)، رابط + مشاركة واتساب، انتهاء صلاحية اختياري،
  حد استخدامات، إلغاء وإعادة توليد، ومنع الانضمام المكرر.
- **فروع ديناميكية**: إضافة/تعديل/حذف/ترتيب/وصف، ونقل السلع بين الفروع.
- **القوائم**: عنوان، تاريخ، منشئ، فروع متعددة، ملاحظات، حالة؛ أرشفة مع تحميل صفحات.
- **السلع**: اسم، كمية، وحدة (جاهزة + مخصصة)، فرع، وصف، ملاحظات، أولوية (عادية/مهمة/عاجلة)، و7 حالات.
- **عرض «وثيقة طلبية»**: أقسام فروع مرقّمة، جدول سلعة/كمية/حالة، إجمالي السلع، ملاحظات، ومشاركة نصية.
- **الاستلام الجزئي** مع حساب الكمية المتبقية تلقائياً.
- **لوحة رئيسية**، **بحث وفلاتر**، **سجل نشاطات** لا يمكن للأعضاء التلاعب به.
- **إشعارات تهبط من الفوق** حتى والتطبيق مغلق (FCM عبر خادم Cloudflare مجاني: `scripts/cloudshell-server.sh`)، مع تفضيلات لكل مستخدم.
- **العمل دون اتصال** (Room) مع مزامنة ومعالجة تعارضات — لا يُعتبر التعديل متزامناً إلا بعد تأكيد الخادم.
- **عربي كامل RTL**، وضع فاتح/داكن/حسب النظام.
- **خطط** (مجاني / تاجر / أعمال) مع تجربة 30 يوماً، إحالات ورموز شركاء؛ **التفعيل بالمراسلة** (واتساب أو دردشة دعم داخل التطبيق).
- **شركات التوصيل** (اشتراك «شركة توصيل» مدفوع): المدير ينشئ «حساب شركة» ويدعو السائقين **باسم المستخدم فقط** —
  تصل الدعوة داخل التطبيق (مع إشعار) فيقبل أو يرفض. السائقون يسجّلون الزبائن الأوفياء: الاسم، الهاتف، العنوان،
  ملاحظات، و**الموقع بالضبط** (من «موقعي الحالي» أو بتحريك الخريطة). خريطة بألوان التطبيق (فاتحة/داكنة) بعرض **3D** ومبانٍ مجسّمة وأسماء بالعربية (MapLibre + بيانات OpenStreetMap عبر OpenFreeMap، مجانية بلا مفتاح) لكل الزبائن،
  واتصال وطريق Google Maps بضغطة، ومشاركة الموقع. التفعيل بالمراسلة كباقي الخطط.
- **تطبيق المالك** (`admin/`): تطبيق Android مستقل يُبنى على GitHub، لحساب المالك فقط — الدعم والتفعيل، الهدايا، العروض، الشركاء، الإعلانات.
  انظر [docs/FIREBASE_SETUP.md](docs/FIREBASE_SETUP.md#تطبيق-المالك-android-مستقل-يُبنى-على-github).

## البنية

```
app/src/main/java/com/jeeb/app/
├── domain/        نماذج نقية، واجهات المستودعات، حالات الاستخدام (التحقق من الاسم، بناء وثيقة القائمة، الكميات)
├── data/
│   ├── local/     Room: الكيانات، DAOs، صندوق الصادر (PendingOp) وسجل فشل المزامنة
│   ├── remote/    Firestore mappers/paths، استدعاءات Cloud Functions
│   ├── sync/      LocalMutations (كتابة ذرّية محلياً + outbox)، SyncWorker/OutboxProcessor، WorkspaceSyncManager
│   ├── repository/ تطبيقات المستودعات
│   ├── prefs/     DataStore
│   └── messaging/ خدمة FCM
├── di/            وحدات Hilt
└── ui/            Compose + Material 3: theme, components, navigation, screens/* (ViewModel لكل شاشة)
firebase/
├── firestore.rules, firestore.indexes.json
├── functions/     Cloud Functions قديمة (مرجع فقط، لا تُنشر — التطبيق يعمل على الخطة المجانية)
├── hosting/       صفحة فتح الدعوة + assetlinks.json
└── tests/         اختبارات قواعد الأمان على المحاكي
```

**MVVM + Clean Architecture**، Kotlin Coroutines/StateFlow، Hilt، Navigation Compose (مسارات type-safe)،
Room كمصدر حقيقة وحيد للواجهة، WorkManager للمزامنة.
البيانات الحساسة (الأعضاء، الدعوات، السجل، أسماء المستخدمين، الإشعارات) تُكتب **حصراً** عبر Cloud Functions؛
القواعد تمنع الكتابة المباشرة من العميل. تفاصيل المخطط: [docs/DATA_MODEL.md](docs/DATA_MODEL.md).

### الشاشات

بوابة الإعداد (Firebase غير مُعدّ) · البداية · تسجيل الدخول · اختيار اسم المستخدم · البدء (إنشاء/انضمام) ·
إنشاء مساحة عمل · الانضمام بدعوة · الرئيسية · القوائم (نشطة/أرشيف) · إنشاء/تعديل قائمة · تفاصيل القائمة (وثيقة الطلبية) ·
إضافة/تعديل سلعة · الفروع · الفريق · تعديل عضو وصلاحياته · الدعوات · الإشعارات · سجل النشاطات · البحث · الملف الشخصي · الإعدادات.

## التشغيل

**أسرع طريقة:** في [Google Cloud Shell](https://shell.cloud.google.com) الصق:

```bash
git clone https://github.com/ya3in3335/Ha.git ~/Ha 2>/dev/null || git -C ~/Ha pull; bash ~/Ha/scripts/cloudshell-setup.sh
```

يُعدّ كل شيء ويعطيك رابط تنزيل APK لهاتفك (التفاصيل في دليل الإعداد). أو يدوياً:

1. اتبع **[docs/FIREBASE_SETUP.md](docs/FIREBASE_SETUP.md)** (مشروع Firebase، `google-services.json`، النشر، App Check).
2. ثم:
   ```bash
   ./gradlew installDebug
   ```

بدون `app/google-services.json` يعمل التطبيق في **وضع العرض**: دخول تجريبي وبيانات تجريبية محلية موسومة بوضوح على كل شاشة، وتُمسح عند إغلاق التطبيق. لتجربته مباشرة: [`demo/jeeb-demo.apk`](demo/jeeb-demo.apk).

خصائص Gradle الاختيارية:

| الخاصية | الافتراضي | الوظيفة |
|---|---|---|
| `jeeb.inviteHost` | `jeeb-app.web.app` | نطاق روابط الدعوة (ضع نطاق Hosting لمشروعك) |
| `jeeb.useEmulators` | `false` | توجيه التطبيق إلى Firebase Emulator Suite |
| `robolectric.repoUrl` | — | مرآة Maven لتنزيل ملفات Robolectric إن تعذّر الوصول لـ Maven Central |

## الاختبارات

```bash
# Android: وحدات + Robolectric (Room دون اتصال، صندوق الصادر) + لقطات الشاشات (تُحفظ في app/build/screenshots)
./gradlew testDebugUnitTest

# قواعد أمان Firestore (42 اختبار) على المحاكي
cd firebase/tests && npm ci && npx firebase emulators:exec --only firestore --project demo-jeeb "npm test"

```

## الإصدار

`./gradlew assembleRelease` / `bundleRelease` — التوقيع من `keystore.properties` (انظر دليل الإعداد).

## ملاحظات وحدود معروفة

- تسجيل الدخول بـ Google والإشعارات يتطلبان مشروع Firebase حقيقياً ومفتاح توقيع مسجّلاً؛ لا يعملان في نسخة بلا إعداد.
- قوائم الأرشيف وسجل النشاطات الأقدم تُحمَّل بصفحات من الخادم وتتطلب اتصالاً.
- حل التعارضات على مستوى الحقل: آخر كاتب يفوز لكل حقل، مع إعادة حساب الكمية المتبقية على الخادم من الحالة المدمجة.

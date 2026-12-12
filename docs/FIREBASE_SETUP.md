# إعداد Firebase — Firebase setup

هذا الدليل يحوّل المستودع إلى تطبيق يعمل فعلياً على مشروع Firebase الخاص بك.
بدون هذه الخطوات يُبنى التطبيق ويعمل، لكنه يعرض شاشة «Firebase غير مُعدّ» بدل تسجيل الدخول.

> المتطلبات: Node.js 20+، Firebase CLI (`npm i -g firebase-tools`)، JDK 17، Android SDK 35،
> ومشروع Firebase على الخطة **المجانية Spark** — لا حاجة لحساب فوترة ولا لـ Cloud Functions.

## ⚡ الطريق السريع: أمر واحد في Google Cloud Shell

افتح https://shell.cloud.google.com والصق:

```bash
git clone https://github.com/ya3in3335/Ha.git ~/Ha 2>/dev/null || git -C ~/Ha pull; bash ~/Ha/scripts/cloudshell-setup.sh
```

السكربت `scripts/cloudshell-setup.sh` يُنشئ المشروع (أو يستعمل مشروعاً موجوداً)، ويفعّل الواجهات، ويُنشئ Firestore،
ويولّد مفتاح توقيع، ويسجّل التطبيق وبصماته، وينشر كل شيء، ويبني APK موقّعاً وينشره على
`~/jeeb.apk` في Cloud Shell (يُنزَّل تلقائياً؛ خطة Spark تمنع استضافة ملفات apk على Firebase Hosting، لذا تُنشر التحديثات كإصدار GitHub باسم `jeeb.apk`). الخطوة اليدوية الوحيدة: تفعيل Google في صفحة تسجيل الدخول (السكربت ينتظرك).
يمكن إعادة تشغيله بأمان، ويكمل من حيث توقف. لاستخدام مشروع موجود: `bash ~/Ha/scripts/cloudshell-setup.sh my-project-id`.

> **بدون Cloud Functions:** كل العمليات (اسم المستخدم، مساحات العمل، الدعوات، الأعضاء، سجل النشاط، الإشعارات)
> يقوم بها التطبيق مباشرة، وقواعد الأمان في `firebase/firestore.rules` تتحقق من كل جزء. الإشعارات تظهر
> عندما يكون التطبيق مفتوحاً (لا يوجد خادم لإرسال إشعارات push والتطبيق مغلق).

---

الخطوات اليدوية بالتفصيل (إن لم تستخدم السكربت):

## 1. إنشاء المشروع وتطبيق Android

1. من [Firebase Console](https://console.firebase.google.com) أنشئ مشروعاً جديداً.
2. **Project settings → Your apps → Add app → Android**
   - Package name: `com.jeeb.app`
   - أضف بصمتي **SHA-1** و **SHA-256** لمفتاح التوقيع (debug و release كلاهما):
     ```bash
     # مفتاح debug
     keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
     # مفتاح release
     keytool -list -v -keystore /path/to/release.jks -alias <alias>
     ```
     إن كنت تنشر عبر Google Play مع Play App Signing فأضف أيضاً بصمات «App signing key» من Play Console.

## 2. تفعيل تسجيل الدخول بـ Google

1. **Authentication → Sign-in method → Google → Enable** واختر بريد الدعم.
2. بعد التفعيل وإضافة SHA-1 **أعد تنزيل** `google-services.json` — يجب أن يحتوي على
   `oauth_client` بقيمة `"client_type": 3` (Web client). التطبيق يقرأ منه `default_web_client_id`
   الذي تحتاجه Google Identity Services (Credential Manager).
3. ضع الملف في: `app/google-services.json` (مُتجاهَل في git — انظر `app/google-services.json.example`).

عند وجود الملف يُفعَّل إضافة `com.google.gms.google-services` تلقائياً و`BuildConfig.FIREBASE_CONFIGURED = true`.

## 3. Firestore

**Firestore Database → Create database** (Production mode). المنطقة المقترحة: `eur3` أو قريبة من `europe-west1`.

## 4. نشر القواعد والفهارس والاستضافة

```bash
cd firebase
cp .firebaserc.example .firebaserc        # ثم ضع معرّف مشروعك بدل YOUR_FIREBASE_PROJECT_ID
firebase login
firebase deploy --only firestore:rules,firestore:indexes
firebase deploy --only hosting            # صفحة الدعوات + assetlinks.json
```

> بناء الفهارس (خصوصاً فهرس collection group لـ `items`) قد يستغرق دقائق؛ قبل اكتماله تفشل الاستعلامات المعنية.


## 5. روابط الدعوة (App Links)

روابط الدعوة بالشكل: `https://<inviteHost>/invite/<token>`.

1. اضبط النطاق في `gradle.properties` (أو `~/.gradle/gradle.properties`):
   ```properties
   jeeb.inviteHost=YOUR_PROJECT_ID.web.app
   ```
2. في `firebase/hosting/.well-known/assetlinks.json` استبدل `REPLACE_WITH_YOUR_SIGNING_CERT_SHA256`
   ببصمة SHA-256 لمفتاح التوقيع (بصيغة `AB:CD:...`). يمكن وضع أكثر من بصمة (debug + release + Play).
3. أعد نشر الاستضافة. تحقّق: `https://YOUR_PROJECT_ID.web.app/.well-known/assetlinks.json`.

إذا لم يُثبت التحقق، تفتح الصفحة `invite.html` في المتصفح وتعرض زر «فتح في التطبيق» (`jeeb://invite/<token>`)
مع إمكانية نسخ الرمز ولصقه في شاشة «الانضمام إلى مساحة عمل».

## 6. App Check

الدوال تفرض App Check (`enforceAppCheck: true`) خارج المحاكي، لذلك:

1. **App Check → Apps → Android → Play Integrity → Register**.
2. **إصدار debug** يستخدم `DebugAppCheckProviderFactory`. عند أول تشغيل يُطبع في Logcat سطر مثل:
   `Enter this debug secret into the allow list in the Firebase Console for your project: xxxxxxxx-...`
   أضفه من **App Check → Apps → ⋮ → Manage debug tokens**.
3. بعد التأكد من عمل التطبيق، فعّل **Enforce** لـ Cloud Firestore أيضاً من تبويب APIs في App Check.

## 7. الإشعارات (FCM)

لا يلزم إعداد إضافي: التطبيق يسجّل رمز FCM في `users/{uid}/fcmTokens/{token}`، والدوال ترسل الإشعارات
حسب تفضيلات كل مستخدم وتحذف الرموز غير الصالحة. على Android 13+ يُطلب إذن الإشعارات عند تفعيلها من شاشة الإعدادات.

## 8. التوقيع والإصدار

أنشئ `keystore.properties` في جذر المشروع (مُتجاهَل في git):

```properties
storeFile=release.jks
storePassword=...
keyAlias=jeeb
keyPassword=...
```

```bash
./gradlew assembleRelease     # app/build/outputs/apk/release/app-release.apk
./gradlew bundleRelease       # لـ Google Play
```

بدون `keystore.properties` يُوقَّع إصدار release بمفتاح debug (للتجربة فقط).

---

## التطوير المحلي باستخدام Emulator Suite

```bash
cd firebase
firebase emulators:start --only auth,firestore,hosting --project demo-jeeb
```

ثم ابنِ التطبيق موجهاً إلى المحاكيات (العنوان `10.0.2.2` من محاكي Android):

```bash
./gradlew installDebug -Pjeeb.useEmulators=true
```

> ما زال `app/google-services.json` مطلوباً لتهيئة SDK، لكن الطلبات تذهب إلى المحاكيات.
> تسجيل الدخول بـ Google الحقيقي لا يعمل مع محاكي Auth؛ استخدم واجهة المحاكي (http://localhost:4000) لإنشاء مستخدمين تجريبيين أو جرّب على مشروع حقيقي.

### اختبارات قواعد الأمان

```bash
cd firebase/tests && npm ci
npx firebase emulators:exec --only firestore --project demo-jeeb "npm test"
```

---

## قائمة تحقق سريعة

- [ ] `app/google-services.json` موجود ويحتوي `client_type: 3`
- [ ] SHA-1/SHA-256 مضافة في Firebase (و Play App Signing إن وُجد)
- [ ] Google sign-in مفعّل
- [ ] القواعد والفهارس والدوال والاستضافة منشورة
- [ ] `jeeb.inviteHost` مضبوط و`assetlinks.json` يحتوي البصمة الصحيحة
- [ ] App Check مسجّل، ورمز debug مضاف لنسخ التطوير

## نشر تحديث إجباري (بعد الإعداد)

```bash
cd ~/Ha && git pull -q && bash scripts/cloudshell-release.sh "ميزة جديدة" "إصلاح مشكلة"
```

يبني APK موقّعاً برقم إصدار أعلى، ويرفعه كإصدار GitHub (`releases/download/vN/jeeb.apk`) لأن خطة Spark
تمنع ملفات apk على Firebase Hosting، ويتحقق أن رابط التحميل يعمل، ثم ينشر `update.json` على
`https://<project>.web.app/update.json`. عندها تظهر شاشة التحديث الإجباري لكل نسخة أقدم.
أول مرة فقط يطلب تسجيل الدخول إلى GitHub عبر https://github.com/login/device.

## الخطط والدفع (Chargily: البطاقة الذهبية / CIB)

| الخطة | السعر | الحدود |
|---|---|---|
| مجاني | 0 | 3 أعضاء، فرعان، 5 قوائم مفتوحة |
| تاجر | 290 دج/شهر أو 2900/عام (سعر الإطلاق 1900/عام لأول 100 محل، يبقى عند التجديد) | 10 أعضاء، فروع وقوائم بلا حدود |
| أعمال | 790 دج/شهر أو 7900/عام | بلا حدود |

- **تجربة مجانية:** أول مساحة عمل لكل مستخدم تبدأ بـ«تاجر» 30 يوماً بلا بطاقة (أو من صفحة الخطط لمساحة قديمة). مرة واحدة لكل مستخدم ولكل مساحة.
- **عرّض محل:** لكل مساحة رمز. إذا أدخله محل آخر ثم دفع أول مرة، يأخذ الاثنان 30 يوماً إضافية.
- **رمز الشريك (تاجر الجملة):** يُنشأ يدوياً في `partners/<الرمز>` بالحقول `name` و`rate` (مثلاً 0.2) و`active: true`. المحل الذي يدخله يأخذ تخفيض `partnerDiscountPct`% (افتراضياً 10)، وتُسجَّل عمولة الشريك عند كل دفع في `partners/<الرمز>/earnings/<checkoutId>` (`paid: false` حتى تدفعها له).
- **الأسعار والعروض:** تُعدَّل من **لوحة المالك** (`/admin/`) ← «الأسعار والعروض»، وتُحفظ في `config/billing`. التطبيق والخادم يقرآنها فوراً.

### التفعيل

1. أنشئ حساباً في [Chargily Pay](https://pay.chargily.com) وخذ **المفتاح السري للتجربة** (`test_sk_…`) من Developers Corner.
2. أنشئ حساباً مجانياً في Cloudflare، ثم API Token بقالب «Edit Cloudflare Workers».
3. في Cloud Shell:
   ```bash
   cd ~/Ha && git pull -q && bash scripts/cloudshell-billing.sh
   ```
   يطلب المفتاحين في الطرفية (مخفيين)، ينشر خادم الدفع `billing/src/worker.js` على Cloudflare Workers (مجاني)،
   ينشئ حساب خدمة لا يملك إلا Firestore، ويحفظ رابط الخادم في `~/.jeeb-billing-url`.
4. انشر نسخة جديدة من التطبيق (سكربت الإصدار يمرّر رابط الخادم تلقائياً):
   ```bash
   bash scripts/cloudshell-release.sh "الخطط والاشتراك"
   ```
5. للدفع الحقيقي: أعد تشغيل `cloudshell-billing.sh` بمفتاح `live_sk_…` (Chargily يطلب سجلاً تجارياً أو بطاقة مقاول ذاتي لتفعيل الحساب الحقيقي).

### كيف يعمل (بدون Cloud Functions)

التطبيق ← `POST /checkout` (رمز Firebase) ← الخادم يتحقق أن المستخدم مسؤول المساحة ويحسب السعر بنفسه ← صفحة دفع Chargily.
بعد الدفع يرسل Chargily `checkout.paid` إلى `/webhook` موقّعاً (HMAC-SHA256)، فيعيد الخادم قراءة الدفع من Chargily
ثم يكتب في Firestore دفعة واحدة ذرية: `payments/<id>` (لا يتكرر) + `plan/planUntil` للمساحة + مكافأة الإحالة + عمولة الشريك.
القواعد تمنع أي عميل من كتابة `plan` أو `planUntil` أو `paidOnce`.

> **ملاحظة صريحة:** حدود الخطة (عدد الأعضاء/الفروع/القوائم) يفرضها التطبيق قبل الإنشاء؛ خطة Spark بلا خادم لا تعدّ الوثائق في القواعد.
> نسخة معدّلة من التطبيق قد تتجاوزها، لكن لا أحد يستطيع منح نفسه خطة مدفوعة.

اختبارات الخادم: `cd billing && npm test`.

## لوحة المالك (`/admin/`)

تطبيق ويب يُثبَّت على الهاتف (PWA)، مستضاف مع Firebase Hosting، بصلاحيات كاملة لصاحب التطبيق:

| القسم | ما يفعله |
|---|---|
| الرئيسية | عدد المستخدمين والمحلات، المشتركون، التجارب، الهدايا، المداخيل، أماكن سعر الإطلاق الباقية، التحويلات المنتظرة |
| المحلات | بحث وتصفية، 🎁 **هدية/تمديد** (تاجر أو أعمال: 30 يوماً، 3 أشهر، عام، تاريخ محدد أو مدى الحياة)، إرجاع للمجاني، الأعضاء |
| المستخدمون | بحث بالإيميل أو اسم المستخدم، هدية لكل المحلات التي يملكها، آخر المسجّلين |
| الأسعار والعروض | الأسعار بالدينار والدولار، سعر الإطلاق، تخفيض مؤقت (نسبة + تاريخ نهاية + عنوان)، نص ترويجي، خصم الشريك، معلومات بريدي موب، تشغيل/إيقاف الدفع والدولار |
| الشركاء | إضافة شريك (تاجر جملة) برمز ونسبة عمولة، إيقافه، تعليم العمولات «مدفوعة» |
| المدفوعات | تأكيد أو رفض تحويلات بريدي موب، وكل المدفوعات |
| إعلان | إشعار داخل التطبيق لكل المستخدمين |

### التفعيل
```bash
cd ~/Ha && git pull -q && bash scripts/cloudshell-admin.sh <بريدك@gmail.com>
```
ينشئ تطبيق ويب في المشروع (إعداده في `firebase/hosting/admin/config.json`، خارج git)، يسجّل بريدك في `owners/<email>`،
وينشر القواعد والاستضافة. افتح `https://<PROJECT>.web.app/admin/` وادخل بنفس حساب Google، ثم في Chrome: ⋮ ← «إضافة إلى الشاشة الرئيسية».

**الأمان:** القواعد تعطي صلاحيات المالك فقط لبريد Google **موثَّق** موجود في `owners/`، ولا يستطيع أي عميل كتابة `owners/`.
حتى المالك لا يكتب في المحل إلا حقول الخطة (`plan`، `planUntil`، `trial`، `gift`، `giftNote`، `paidOnce`، `launchLocked`)، ولا يقرأ قوائم المحلات وموادها.
لإضافة مالك ثانٍ: أعد تشغيل السكربت ببريده. لحذفه: احذف `owners/<email>` من Firebase console.

## الدفع بالتحويل (بريدي موب / CCP) — يعمل الآن بلا سجل تجاري

1. في اللوحة ← «الأسعار والعروض» ← اكتب الاسم ورقم RIP واحفظ. يظهر خيار «تحويل بريدي موب / CCP» في التطبيق.
2. المحل يحوّل المبلغ ويكتب رقم العملية ← يُنشأ `paymentRequests/<id>` بحالة «في الانتظار».
3. أنت تتأكد في BaridiMob أن المبلغ وصل ← اللوحة ← «المدفوعات» ← **تأكيد**: تتفعّل الخطة فوراً بنفس منطق الخادم
   (المدة، مكافأة الإحالة، سعر الإطلاق، عمولة الشريك) أو **رفض** مع سبب يظهر للمحل.

## الدفع بالدولار (Paddle) — للمحلات خارج الجزائر

التطبيق يختار العملة حسب بلد الشريحة/الشبكة (الجزائر ← دينار، غيرها ← دولار)، ويمكن للمستخدم التبديل.
الأسعار الافتراضية: تاجر 4$/شهر أو 39$/عام، أعمال 9$/شهر أو 89$/عام (تُعدَّل من اللوحة).

1. حساب في [Paddle](https://www.paddle.com) (ابدأ بـ sandbox). Paddle هو «البائع الرسمي» (Merchant of Record): يجمع الضرائب ويحوّل لك الأرباح.
2. Checkout ← Checkout settings ← **Default payment link**: `https://<PROJECT>.web.app/paid.html` (يجب أن يعتمده Paddle).
3. `bash scripts/cloudshell-billing.sh` ← أجب `y` على Paddle: يطلب مفتاح API (`pdl_sdbx_…` أو `pdl_live_…`)، ويعطيك رابط
   `…/paddle-webhook` لتضيفه في Developer tools ← Notifications (الحدث `transaction.completed`)، ثم سرّ الإشعارات (`pdl_ntfset_…`).
4. في اللوحة فعّل «الدفع بالدولار».

الخادم يتحقق من توقيع `Paddle-Signature`، ثم يعيد قراءة المعاملة من Paddle ويتأكد أنها مكتملة وبالدولار وبالمبلغ الصحيح قبل تفعيل الخطة.

## الوضع القانوني (ملخص)

- **التحويل اليدوي (بريدي موب):** يعمل الآن. التصريح بالمداخيل مسؤوليتك.
- **Chargily (دينار، بطاقة ذهبية/CIB):** الحساب الحقيقي يطلب **بطاقة المقاول الذاتي** (الأسهل) أو **سجلاً تجارياً**.
- **Paddle (دولار):** يطلب هوية وحساباً لاستلام الأرباح؛ بلدك مدعوم كبائع، وطريقة السحب تُراجع عند التسجيل.
- **بوابة دفع خاصة بك (SATIM مباشرة):** تتطلب سجلاً تجارياً/مقاولاً ذاتياً + NIF + NIS + حساب تاجر في بنك؛ وأن تكون بوابة لغيرك يتطلب ترخيص بنك الجزائر.

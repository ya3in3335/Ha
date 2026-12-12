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
> عندما يكون التطبيق مفتوحاً؛ ولكي تصل والتطبيق مغلق شغّل مرة واحدة `bash ~/Ha/scripts/cloudshell-server.sh` (انظر §7).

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

الإشعارات «تهبط من الفوق» (heads-up، قناة `jeeb_alerts` بأهمية عالية). بدون خادم تظهر فقط والتطبيق يعمل.
لكي تصل **والتطبيق مغلق** (مثل إنستغرام) شغّل مرة واحدة في Cloud Shell:

```bash
bash ~/Ha/scripts/cloudshell-server.sh
```

يحتاج حساب Cloudflare مجاني ورمز API (يُكتب في الطرفية فقط). السكربت ينشر خادم جيب (Cloudflare Worker، `billing/`)
بحساب خدمة له صلاحية Firestore و FCM، ويكتب عنوانه في `config/billing.serverUrl`.

كيف يعمل (بدون Cloud Functions): التطبيق يكتب الإشعار في `users/{uid}/notifications` (القواعد تتحقق منه)، ثم يطلب من
الخادم `POST /notify` إرساله. الخادم يتحقق أن المرسل هو كاتبه (`senderUid`)، وأنه جديد (أقل من 10 دقائق) ولم يُرسل من قبل
(`pushedAt`)، ويحترم تفضيلات المستلم، ثم يرسل رسالة FCM بيانات فقط بأولوية عالية إلى `users/{uid}/fcmTokens` ويحذف الرموز
المنتهية. رسائل الدعم: `POST /notify-owner` إلى هواتف المالك في `ownerDevices/{token}` (تطبيق المالك يسجّلها).
إعلانات المالك: `POST /announce` إلى الموضوع `all` (للمالك فقط). نفس المعرّف للإشعار المحلي و push، فلا يظهر مرتين.
الرسالة تحمل كتلة `notification` (قناة `jeeb_alerts` / `jeeb_admin_support`، tag = معرّف الإشعار) فيعرضها Android
نفسه حتى لو لم يستطع تشغيل التطبيق. على Android 13+ يُطلب إذن الإشعارات.

**التشخيص:** في التطبيق: الإعدادات ← «جرّب إشعاراً من الخادم (والتطبيق مغلق)»، وفي تطبيق المالك: المزيد ← «جرّب إشعاراً».
كلاهما يستدعي `POST /push-test` الذي يرسل بعد 6 ثوانٍ ويُرجع النتيجة بالضبط (عدد الأجهزة، أو خطأ Google).
سجلات الخادم: `cd ~/Ha/billing && npx -y wrangler@3 tail`.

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

## الخطط والتفعيل بالمراسلة

| الخطة | السعر | الحدود |
|---|---|---|
| مجاني | 0 | 3 أعضاء، فرعان، 5 قوائم مفتوحة |
| تاجر | 290 دج/شهر أو 2900/عام (سعر الإطلاق 1900/عام لأول 100 محل، يبقى عند التجديد) | 10 أعضاء، فروع وقوائم بلا حدود |
| أعمال | 790 دج/شهر أو 7900/عام | بلا حدود |

- **تجربة مجانية:** أول مساحة عمل لكل مستخدم تبدأ بـ«تاجر» 30 يوماً بلا بطاقة (أو من صفحة الخطط لمساحة قديمة). مرة واحدة لكل مستخدم ولكل مساحة.
- **عرّض محل:** لكل مساحة رمز. إذا أدخله محل آخر ثم دفع أول مرة، يأخذ الاثنان 30 يوماً إضافية.
- **رمز الشريك (تاجر الجملة):** يُنشأ يدوياً في `partners/<الرمز>` بالحقول `name` و`rate` (مثلاً 0.2) و`active: true`. المحل الذي يدخله يأخذ تخفيض `partnerDiscountPct`% (افتراضياً 10)، وتُسجَّل عمولة الشريك عند كل دفع في `partners/<الرمز>/earnings/<checkoutId>` (`paid: false` حتى تدفعها له).
- **الأسعار والعروض:** تُعدَّل من **تطبيق المالك** ← «العروض»، وتُحفظ في `config/billing`. التطبيق يقرأها فوراً.
- **التفعيل الآن بالمراسلة فقط:** زر «اشترك» يفتح «راسلنا في واتساب» (رسالة جاهزة فيها الخطة والسعر واسم المحل ورقمه)
  أو «رسالة داخل التطبيق» (دردشة الدعم). المالك يفعّل من تطبيق المالك. الدفع الإلكتروني أدناه (Chargily / Paddle / بريدي موب)
  موجود في الكود لكنه **مخفي** من التطبيق حالياً، وسنضيف RedotPay لاحقاً كخيار آخر.

### التفعيل الإلكتروني (معطّل حالياً، للمستقبل)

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

## دردشة الدعم داخل التطبيق

الإعدادات ← «الدعم والمساعدة» (أو من نافذة الاشتراك). الرسائل في `support/<uid>/messages`، وملخص المحادثة في `support/<uid>`
لصندوق الوارد في تطبيق المالك. ردّ المالك يصل للمستخدم في الدردشة وكإشعار داخل التطبيق (`type: "support"`).
طلب التفعيل يُرفق بالرسالة (`request: {ws, plan, period, amount}`) ولا يُقبل إلا من مسؤول ذلك المحل.

## تطبيق المالك (Android مستقل، يُبنى على GitHub)

تطبيق منفصل في مجلد `admin/` (الحزمة `com.jeeb.admin`)، **ليس موقع ويب**. يُبنى بـ GitHub Actions
(`.github/workflows/admin-app.yml`) ويُنشر كإصدار `admin-latest` في صفحة Releases.
يقبل حساب Google واحداً فقط: التطبيق يقارن SHA-256 للبريد (البريد نفسه ليس في المستودع العام)، والقواعد تتحقق من `owners/<email>`.

| القسم | ما يفعله |
|---|---|
| الرئيسية | المستخدمون، المحلات، المشتركون، التجارب، الهدايا، المداخيل، أماكن الإطلاق، رسائل الدعم غير المقروءة |
| الدعم | صندوق الوارد، الرد (مع إشعار)، **✅ تفعيل** طلب المحل بضغطة (المبلغ محسوب مسبقاً)، 🎁 هدية |
| المحلات | بحث بالاسم أو رقم المحل أو الإيميل أو @المستخدم، تصفية، تفعيل مدفوع، هدية (شهر، 3 أشهر، عام، عدد أيام، مدى الحياة)، إرجاع للمجاني، الأعضاء |
| العروض | رقم واتساب الدعم، الأسعار، سعر الإطلاق، تخفيض مؤقت، رسالة ترويجية، خصم الشريك، فتح/غلق الاشتراكات |
| المزيد | الشركاء (إضافة، إيقاف، «دفعت له»)، إشعار لكل المستخدمين، الخروج |

التفعيل المدفوع يطبّق نفس منطق خادم الدفع: يُضاف للمدة الحالية، مكافأة الإحالة لأول دفع، سعر الإطلاق، عمولة الشريك، وسجل في `payments/`.

### الإعداد (مرة واحدة)
```bash
cd ~/Ha && git pull -q && bash scripts/cloudshell-admin.sh <بريدك@gmail.com>
```
يسجّل `com.jeeb.admin` في Firebase مع بصمة مفتاح التوقيع، ينزّل `admin/google-services.json` (خارج git)، يسجّل بريدك في `owners/`،
ينشر القواعد، ثم يحفظ الإعداد كسر GitHub `ADMIN_GOOGLE_SERVICES` ويبدأ البناء (بـ GitHub CLI؛ وإلا يشرح الإضافة اليدوية).
بعد ~5 دقائق حمّل `jeeb-admin.apk` من `https://github.com/<repo>/releases/tag/admin-latest`.

**الأمان:** صلاحيات المالك في القواعد فقط لبريد Google **موثَّق** موجود في `owners/`، ولا يستطيع أي عميل كتابة `owners/`.
حتى المالك لا يكتب في المحل إلا حقول الخطة، ولا يقرأ قوائم المحلات وموادها. ملف الـ APK نفسه بلا فائدة لأي حساب آخر.
إن فعّلت App Check **Enforce** على Firestore لاحقاً، فتطبيق المالك (غير مسجّل في App Check) سيُرفض.

## الدفع بالتحويل (بريدي موب / CCP) — معطّل حالياً في التطبيق

الكود موجود (الطلبات في `paymentRequests/`)، لكن واجهته مخفية الآن لأن التفعيل بالمراسلة. للتذكير، كان المسار:
1. RIP في `config/billing.baridi`.
2. المحل يحوّل المبلغ ويكتب رقم العملية ← يُنشأ `paymentRequests/<id>` بحالة «في الانتظار».
3. المالك يتأكد ويفعّل.

## الدفع بالدولار (Paddle) — معطّل حالياً في التطبيق

الخادم (`billing/src/worker.js`) يدعمه، لكن واجهة الدولار مخفية الآن من التطبيق.
الأسعار الافتراضية: تاجر 4$/شهر أو 39$/عام، أعمال 9$/شهر أو 89$/عام (تُعدَّل من اللوحة).

1. حساب في [Paddle](https://www.paddle.com) (ابدأ بـ sandbox). Paddle هو «البائع الرسمي» (Merchant of Record): يجمع الضرائب ويحوّل لك الأرباح.
2. Checkout ← Checkout settings ← **Default payment link**: `https://<PROJECT>.web.app/paid.html` (يجب أن يعتمده Paddle).
3. `bash scripts/cloudshell-billing.sh` ← أجب `y` على Paddle: يطلب مفتاح API (`pdl_sdbx_…` أو `pdl_live_…`)، ويعطيك رابط
   `…/paddle-webhook` لتضيفه في Developer tools ← Notifications (الحدث `transaction.completed`)، ثم سرّ الإشعارات (`pdl_ntfset_…`).
4. فعّل `usdEnabled` في `config/billing` (وأعد إظهار الواجهة في التطبيق).

الخادم يتحقق من توقيع `Paddle-Signature`، ثم يعيد قراءة المعاملة من Paddle ويتأكد أنها مكتملة وبالدولار وبالمبلغ الصحيح قبل تفعيل الخطة.

## الوضع القانوني (ملخص)

- **التفعيل بالمراسلة + تحويل يدوي:** يعمل الآن. التصريح بالمداخيل مسؤوليتك.
- **العملات الرقمية:** ممنوعة ومجرَّمة في الجزائر (القانون 25-10، جويلية 2025)، لذلك ليست في التطبيق.
- **Chargily (دينار، بطاقة ذهبية/CIB):** الحساب الحقيقي يطلب **بطاقة المقاول الذاتي** (الأسهل) أو **سجلاً تجارياً**.
- **Paddle (دولار):** يطلب هوية وحساباً لاستلام الأرباح؛ بلدك مدعوم كبائع، وطريقة السحب تُراجع عند التسجيل.
- **بوابة دفع خاصة بك (SATIM مباشرة):** تتطلب سجلاً تجارياً/مقاولاً ذاتياً + NIF + NIS + حساب تاجر في بنك؛ وأن تكون بوابة لغيرك يتطلب ترخيص بنك الجزائر.

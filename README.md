# وصل Wasl — تطبيق المحادثات العربي

تطبيق مراسلة عربي (RTL) مبني بـ **Kotlin** و**Jetpack Compose** و**Material Design 3** مع **Firebase Firestore** وتسجيل الدخول عبر **Google Sign-In**.

- **معرّف الحزمة (Application ID):** `com.aistudio.wasl.qmxkrp`
- **مشروع Firebase المرتبط:** `gen-lang-client-0375008769`

---

## طرق نشر وتنزيل التطبيق مجاناً (بدون رسوم Google Play Console)

### 1. استخراج ملف APK مباشرة من AI Studio
1. افتح **قائمة الإعدادات (Settings)** داخل AI Studio.
2. اختر خيار **توليد ملف APK (Generate APK)**.
3. نزّل الملف وشاركه مباشرة مع المستخدمين عبر **Google Drive** أو **Telegram** أو **موقعك**.
   - عند التثبيت على هاتف أندرويد لأول مرة، سيطلب النظام تفعيل خيار **«التثبيت من مصادر غير معروفة»**.

### 2. النشر التلقائي عبر GitHub Releases (الأسهل والموصى به)
تم تجهيز ملف الأتمتة `.github/workflows/build-apk.yml` داخل المشروع ليعمل **تلقائياً دون رفع يدوي لملف APK**:
1. اضغط على زر **GitHub** في المحادثة لعمل **Sync to GitHub**.
2. بعد المزامنة، ادخل إلى مستودعك على GitHub ثم افتح تبويب **Actions** وانتظر حتى يكتمل تشغيل **Build & Release Wasl APK** باللون الأخضر (حوالي 3–5 دقائق).
3. عند الانتهاء، سيظهر التطبيق تلقائياً في قسم **Releases** بصفحة مستودعك تحت اسم **وصل Wasl - أحدث إصدار**.
4. شارك هذا الرابط المباشر مع أي شخص لتنزيل ملف `wasl-app.apk` مباشرة على جواله:
   ```text
   https://github.com/اسم_المستخدم/اسم_المستودع/releases/latest/download/wasl-app.apk
   ```
   *(ويمكنك أيضاً تنزيل الملف من قسم Artifacts داخل تبويب Actions في أي وقت).*

### 3. التوزيع عبر Firebase App Distribution (مجاني للمختبرين)
1. افتح وحدة تحكم Firebase للمشروع `gen-lang-client-0375008769`.
2. من القائمة الجانبية اختر **Release & Monitor** ← **App Distribution**.
3. ارفع ملف APK، وأضف إيميلات المختبرين أو أنشئ رابط دعوة للتثبيت المباشر على هواتف أندرويد.

### 4. النشر على متاجر بديلة مجانية
يمكنك رفع ملف APK على متاجر توفر حساب مطور مجاني مثل:
- **Uptodown**
- **APKPure**
- **Huawei AppGallery**
- **Samsung Galaxy Store**
- **Amazon Appstore**

*(ملاحظة: متجر F-Droid لا يناسب هذا التطبيق لأنه يشترط الاستغناء عن خدمات Google وFirebase).*

---

## ملاحظة مهمة حول تسجيل الدخول عبر Google (SHA-1)

- **نسخة APK الحالية (Debug):** بصمة SHA-1 الخاصة بها (`87:41:1D:00:7B:CC:9B:D5:19:EC:FD:D5:44:16:BE:72:7B:A6:1A:63`) مضافة مسبقاً في إعدادات Firebase، لذلك يعمل تسجيل الدخول عبر Google مباشرة.
- **نسخة Release خاصة بك (إن أنشأت مفتاح توقيع جديد Keystore):**
  1. استخرج بصمة SHA-1 لمفتاحك الجديد:
     ```bash
     keytool -list -v -keystore my-release-key.jks -alias my-key-alias
     ```
  2. أضف البصمة الجديدة في **Firebase Console ← Project Settings ← Your apps (`com.aistudio.wasl.qmxkrp`)**.
  3. نزّل ملف `google-services.json` المحدّث واستبدله في مجلد `app/` قبل بناء ملف APK النهائي.

---

## قائمة التحقق قبل المشاركة
- [x] اسم التطبيق وأيقونته المخصصة جاهزان (`وصل Wasl`).
- [x] قواعد أمان Firestore مُختبرة ومنشورة.
- [x] التطبيق يُبنى بنجاح ومجهز لاستخراج ملف APK.
- [ ] استخراج ملف APK من قائمة الإعدادات ورفعه على GitHub Releases أو Firebase App Distribution أو المتجر الذي تختاره.

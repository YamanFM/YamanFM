# تطبيق إذاعة يمان (Yaman FM, Android)

حزمة التطبيق `pp.ua.yaman.fm` · Java + ExoPlayer (media3 1.3.1) · minSdk 24 · targetSdk 34 · الإصدار الحالي **1.61**.
الراديو والتلفزيون وجدول المباريات في تطبيق واحد. الإذاعات والنصوص تأتي من ملفات الموقع (site.json, stations.json, tv.json) فلا تحتاج بناء نسخة جديدة لتغييرها.

## من أين أبدأ
- نقطة الدخول: `app/src/main/java/pp/ua/yaman/fm/MainActivity.java` — التبويبات، قائمة الراديو، المشغل، شاشة «حول»، شاشة الإدارة، مشغل التلفزيون.
- الإعدادات السريعة: أعلى `MainActivity` (الألوان، أسماء التبويبات، عناوين الموقع).
- شاشة الإدارة: `AdminSite.java` (شاشات الموقع الأصلية فوق `/api/admin/*`) و`AdminPanel.java` (لوحة الويب الاحتياطية).

## خريطة الملفات
| الملف | وظيفته |
|---|---|
| `MainActivity.java` | الشاشة الوحيدة: التبويبات، القوائم، البحث، المفضلة، مؤقت النوم، التسجيل، جدول مباريات ESPN، مشغل القنوات (ExoPlayer + بديل VideoView)، صورة داخل صورة، مدخل الإدارة المخفي (٧ ضغطات على شعار «حول») |
| `AdminSite.java` | شاشات إدارة الموقع أصلية: الإذاعات، القنوات، روابط النسخ، التعليقات الصوتية، الإعلان + جلسة `/api/admin/*` (كوكي `yadm` مشفّر في Keystore) |
| `AdminPanel.java` | لوحة الموقع داخل WebView — باب احتياطي فقط |
| `Mango.java` | ميتا مانجو: دخول، أجهزة، صوتيات، رفع الروابط |
| `PlayerService.java` | خدمة التشغيل في المقدمة (ExoPlayer) والإشعار وأزرار الوسائط |
| `Recorder.java` | تسجيل البث كما هو بلا إعادة ترميز (يكتب ما يقرأه المشغل) |
| `DelayProxy.java` | خادم محلي على 127.0.0.1 يؤخر الصوت بعدد ثوانٍ (تأخير التعليق عن الصورة) |
| `RadioWidget.java` | ودجت الشاشة الرئيسية 4×1 و2×2 |
| `Token.java` | توكن المستمع: البريد، بوت تيليجرام، لصق توكن جاهز |
| `CrashLog.java` | يحفظ آخر انهيار على الجهاز ليُقرأ من شاشة الإدارة بلا logcat |
| `CastOpts.java` | خيارات Chromecast (مستقبل الوسائط الافتراضي CC1AD845، بلا حساب مطوّر) |
| `UpdateChecker.java` | التحديث الداخلي: يقرأ أحدث إصدار من `latest.json`/إصدارات GitHub لمستودع `aymana1993-dev/yamanFM-updates` (ثم مستودع `YamanFM` ثم `yamanfm.pp.ua/app/updates.json` احتياطيًا)، ينزّل الـAPK إلى `cacheDir/updates` ويتحقق من الحجم وSHA-256 وشهادة التوقيع ثم يفتح المثبّت عبر FileProvider (`pp.ua.yaman.fm.files`) |

الموارد: `app/src/main/res/` (قنوات احتياطية في `raw/tv_list.json`، شهادات في `raw/le_yr*.der`، تخطيط الودجت في `layout/` و`xml/`، الشعار في `drawable/logo.png`).

## مصادر البيانات (الموقع)
- `https://yamanfm.pp.ua/api/bootstrap` — **المصدر الأساسي**: نداء واحد يرجع الإذاعات والقنوات وإعدادات الموقع والإعلان والروابط والتعليقات والشعار. التطبيق يتخطى أي مفتاح ناقص بلا انهيار.
- الملفات المفردة التالية هي **الاحتياطي** إن غاب bootstrap أو جاء بلا القوائم: `stations.json` — الإذاعات والأقسام والإعلان.
- `https://yamanfm.pp.ua/site.json` — التبويبات ونصوص الموقع والدوريات وأسماء الأقسام بالإنجليزية.
- `https://yamanfm.pp.ua/tv.json` — القنوات.
- `https://yamanfm.pp.ua/api/commentaries.json` — التعليقات الصوتية + مفتاح ميتا مانجو.
- `https://yamanfm.pp.ua/api/copy-links.json` — روابط النسخ (قسم في تبويب «روابط»).
- `https://yamanfm.pp.ua/brand.json` — شعار الزاوية في مشغل القنوات.
- `https://raw.githubusercontent.com/aymana1993-dev/yamanFM-updates/main/latest.json` — آخر إصدار للتحديث الداخلي (أولًا)، ثم `api.github.com/repos/aymana1993-dev/yamanFM-updates/releases/latest`، ثم مستودع `YamanFM`، ثم `https://yamanfm.pp.ua/app/updates.json` احتياطيًا.
- فحص صامت عند فتح التطبيق وكل 12 ساعة، وزر «تحديث» في شاشة «حول التطبيق» يفحص فورًا ويعرض النتيجة. التنزيل إلى `cacheDir/updates` بتحقق حجم وSHA-256 وشهادة التوقيع، والتثبيت عبر FileProvider مع `REQUEST_INSTALL_PACKAGES`.
- `https://tokens.yamanfm.pp.ua` — خدمة التوكن والمحطات الخاصة.

## البناء والتوقيع
يحتاج: JDK 17، Gradle 8.7، Android SDK Platform 35، Build Tools 34.0.0، ومفتاح التطبيق (alias `yaman`) — لا مفتاح جديد أبداً.

```sh
export JAVA_HOME=~/tool/jdk-17.0.21.1+2
export ANDROID_HOME=~/android
export YFM_KEYSTORE=/path/to/yaman2.keystore
export YFM_PASS_FILE=/path/to/private/password-file   # من خزنة Instinct، لا يُنسخ إلى المشروع
~/tool/gradle-8.7/bin/gradle :app:assembleRelease
```

التحقق قبل التسليم (كلها إلزامية):
```sh
BT=$ANDROID_HOME/build-tools/34.0.0
$BT/aapt2 dump badging app/build/outputs/apk/release/app-release.apk | head -1   # versionCode/versionName
$BT/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk  # SHA-256 = 8597d7ba…5ceb
md5sum app/build/outputs/apk/release/app-release.apk
```

ملاحظات البناء:
- على جهاز بنواة واحدة يستغرق R8 أكثر من مهلة استدعاء واحدة؛ شغّل Gradle بالـdaemon (`org.gradle.daemon=true`) وأعد المحاولة — الـdaemon يكمل المهمة.
- `-dontoptimize` في `proguard-rules.pro` مقصود: تحسين R8 الكامل يحتاج وقتاً أطول من مهلة البناء هنا. تقليل اللغات (`resourceConfigurations` في `app/build.gradle`) هو ما وفّر الحجم.

## مسارات الصوت، إصدار 1.64

- عند عدم وجود اختيار سابق، يفضّل مشغّل Media3 العربية. تظهر قائمة «الصوت» في مشغّلي الراديو والقنوات عند توفر مسارين صوتيين مختلفين قابلين للتشغيل على الجهاز. لا يظهر الزر للبث ذي المسار الواحد، ولا يغيّر التطبيق مساره.
- تعرض القائمة اللغات المعلنة في البث نفسه. الخيار اليدوي يحفظ اللغة لهذا الجهاز ويختارها في بث آخر متعدد المسارات عند توفرها. إذا لم توجد اللغة المحفوظة في البث الحالي يعود الاختيار إلى تفضيل العربية دون مسح التفضيل. «تلقائي (العربية أولًا)» يمسح الاختيار اليدوي. المسار الذي لم يعلن لغة يمكن اختياره مؤقتًا للبث الحالي فقط.
- الميزة لا تغيّر مشغّل القنوات الاحتياطي ولا الصوت على أجهزة Cast؛ الاختيار يخص تشغيل Media3 المحلي. تسجيلات المستخدم والتعليقات الصوتية المنفصلة خارج هذا التعديل.
- يبدأ الكود في `AudioTracks.java`. انظر `verification/README.md` لإعادة تشغيل اختبارات الاختيار والواجهة. أرشيف `deploy/app/updates.json` نسخة مرجعية غير معدلة من الإصدار 1.63 ولا تنشره مع هذه النسخة الخاصة.

## الإصدار والنشر
1. ارفع `versionCode`/`versionName` في `app/build.gradle`.
2. `git add -A && git commit` ثم `git tag -a v<version>`.
3. `git archive --format=tar.gz --prefix=yaman-fm-<version>/ -o yaman-fm-src-<version>.tar.gz HEAD`.
4. النشر ليس من مهام من يبني: ارفع `/app/yaman-fm-<version>.apk` ثم حدّث `/app/updates.json` بالشكل
   `{"code":N,"name":"x.y","notes":"…","apk_url":"https://yamanfm.pp.ua/app/yaman-fm-x.y.apk"}`.

## قواعد ثابتة من صاحب المنتج
- لا `FLAG_SECURE` في أي شاشة (يريد نقل الشاشة).
- لا زر ظاهر للإدارة: المدخل ٧ ضغطات على شعار «حول التطبيق».
- التبويبات السبعة وأسماءها وشاشة الراديو والمشغل لا تُمسّ.
- لا تشخيص ظاهر في واجهة ميتا مانجو؛ سطر الحالة القصير يبقى، والتفاصيل إلى سجل التطبيق.
- قوائم الاستيراد في الذاكرة فقط (لا شيء منها على القرص).
- لا تحذف مكتبة Cast (مستخدمة في زر البث)؛ أزل الواجهة فقط إن طُلب.
- أي فشل يظهر نصاً على الشاشة، لا أن يغلق التطبيق.
- رفع الصوتيات إلى ميتا مانجو: `/netAudio/addCustomerNetAudio` يرفض JSON برمز A0410 ويقبل form-encoded فقط (channelName/url/sn/iotId). أرسل النموذج دائماً.
- عند الحفظ إلى الموقع: أرسل الكائن كاملاً كما وصل وعدّل حقولك فقط. بناء كائن جديد من الصفر يمحو كل حقل لا تعرضه الشاشة (حدث فعلاً في 1.42–1.44 مع `custom` ونصوص `*_en`، وأُصلح في 1.45).
- لا تدّعِ أن صورة من داخل التطبيق إن كانت محاكاة؛ سمّها محاكاة في أول سطر.

## مزالق تعلمناها
- استبدال نصي شامل داخل ملف فيه تعريفات دوال يمكن أن يجعل الدالة تنادي نفسها (انهيار 1.37). عدّل بدقة، وابنِ بعدها.
- `org.json.optString` يحوّل null إلى كلمة "null": اقرأ عبر دالة تتحقق من `JSONObject.NULL`.
- داخل lambda في Java: المتغير يجب أن يكون effectively final — انسخه إلى final قبل `ui.post`.
- `AdminSite` تكتب على الموقع: أي `save/order/delete` بمعرّف فارغ أو بقائمة معرّفات ناقصة قد تُفرغ القائمة. `badId()` تحمي كل المسارات — لا تتجاوزها.
- لا محاكي أندرويد ولا جهاز في البيئة؛ المحاكاة تُرسم بـ `google-chrome-stable --headless --screenshot` من HTML بنفس النصوص والألوان (BG #0A0F2C، CARD #141B45، LINE #263063، DIM #9AA5CE، ORANGE #D9A066).

الحالة التفصيلية لكل نسخة والعقد الكامل لـ`/api/admin/*` في `HANDOFF.md`.

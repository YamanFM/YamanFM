# إعادة اختبار مسارات الصوت، إصدار 1.64

الاختبارات تستخدم بيانات مسارات اصطناعية فقط. لا تتصل بأي بث أو موقع تابع للتطبيق.

على نسخة عمل مؤقتة من المصدر، انسخ `verification/AudioTracksTest.java` إلى `app/src/test/java/pp/ua/yaman/fm/AudioTracksTest.java`، ثم ألحق بإعداد `app/build.gradle` ما يلي:

```groovy
android.testOptions.unitTests.includeAndroidResources = true
android.testOptions.unitTests.all {
    systemProperty 'robolectric.dependency.repo.url', 'https://repo.maven.apache.org/maven2'
    testLogging { events 'passed', 'failed', 'skipped'; exceptionFormat 'full' }
}
dependencies {
    testImplementation 'junit:junit:4.13.2'
    testImplementation 'org.robolectric:robolectric:4.14.1'
}
```

شغّل `gradle :app:testDebugUnitTest --tests pp.ua.yaman.fm.AudioTracksTest`. تظهر معاينات الواجهة في `app/build/*-preview.png`. تجمع الاختبارات بين اختيار فعلي عبر Media3 لمسارات اختبارية، وفحص الحفظ والتبديل باستخدام مشغّل وهمي، ورسم عناصر الواجهة على بيئة Android اختبارية. لم يتم تثبيت الحزمة على هاتف أو تشغيل بث حقيقي ضمن هذا التحقق.

# أوامر بالعربي

أزرار عربية لشاشة BYD DiLink الصينية. كل زر يسلّم العبارة الصينية المقابلة لمساعد السيارة الأصلي (`com.byd.autovoice`)، والمساعد ينفّذها. لا يحتاج إلى ADB ولا روت.

**الحالة:** نسخة اختبار 0.1، لم تُجرَّب على سيارة بعد.

- أوامر النوافذ وبعض أوامر المكيف تحتاج إلى اتصال السيارة بالإنترنت، لأن المساعد يعالجها في سحابة BYD.
- الأوامر وعباراتها في `MainActivity.java` (`WINDOWS` و`CLIMATE`).

## البناء

JDK 17 أو أحدث، وGradle 8.7 أو أحدث، وAndroid SDK 34، مع ضبط `ANDROID_HOME`:

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
```

الناتج: `app/build/outputs/apk/debug/app-debug.apk`

آلية تسليم الأوامر معروفة من مشروع [byd-voice-commands](https://github.com/ameedsayeh/byd-voice-commands).

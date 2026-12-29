# نغمتي (Naghamati) — قاطع الأغاني وصانع نغمات الرنين لأندرويد

تطبيق أندرويد أصلي (**Kotlin + Jetpack Compose + Material 3**) بواجهة عربية كاملة (**RTL**) يتيح لك قص أي ملف صوتي بدقة تصل إلى المللي ثانية، مع **الحفاظ على الجودة الأصلية 100%**، ومعاينة المقطع بالتكرار، وتعيينه مباشرة كنغمة رنين أو إشعار أو منبه.

## تحميل الـ APK مباشرة (v1.0.0)

- **[تحميل NaghamatiRingtone-v1.0.0.apk](https://github.com/alimahmoud1980/naghamati-ringtone/raw/main/releases/NaghamatiRingtone-v1.0.0.apk)** (الحجم: **1.1 MB** — مضغوط بـ R8 وموقّع بمفتاح التطوير لتسهيل التثبيت المباشر على أندرويد 8.0 / API 26 أو أحدث).

## المميزات الرئيسية

- **قص مباشر بدون إعادة ترميز (Lossless Stream Copy):**
  - **MP3:** نسخ إطارات MPEG-1/2/2.5 Layer III مباشرةً (يدعم CBR و VBR ويتخطى ترويسات ID3v2 و Xing/Info/VBRI تلقائياً) عبر [`Mp3FrameTrimmer`](app/src/main/java/com/naghamati/ringtone/audio/Mp3FrameTrimmer.kt).
  - **WAV:** قص متطابق 100% على مستوى البايت (8/16/24/32-bit PCM و 32-bit Float) مع دعم تطبيق Fade مباشرة على نفس العمق اللوني للصوت عبر [`WavTrimmer`](app/src/main/java/com/naghamati/ringtone/audio/WavTrimmer.kt).
  - **M4A / AAC و OGG / Opus:** قص مباشر عبر Android `MediaExtractor` + `MediaMuxer` بدون أي فك أو إعادة ترميز عبر [`MediaMuxerTrimmer`](app/src/main/java/com/naghamati/ringtone/audio/MediaMuxerTrimmer.kt).
- **تلاشي تدريجي احترافي (Fade In / Fade Out):**
  - منحنى Cosine ناعم قابل للتخصيص من `0.0s` حتى `5.0s` مع معاينة صوتية فورية قبل الحفظ.
  - عند تفعيل Fade على ملف مضغوط (مثل MP3 أو M4A)، يحفظ التطبيق المقطع تلقائياً كـ **WAV غير مضغوط** أو **M4A / AAC (256 kbps)** حسب اختيارك.
- **موجة صوتية تفاعلية (Waveform Editor):**
  - تكبير/تصغير حتى `8x` مع التمرير الأفقي.
  - سحب المقبضين لتحديد البداية والنهاية، ورسم بصري مباشر لمناطق Fade، والنقر للقفز بالمؤشر.
- **تحديد دقيق بالثانية والمللي ثانية:**
  - حقول إدخال تدعم الأرقام الإنجليزية والعربية (`00:45.500` أو `٤٥٫٥` أو `1:12`).
  - أزرار ضبط سريع (`-1s`, `-.1`, `+.1`, `+1s`) وزر «عند المؤشر».
- **معاينة بتكرار (Loop Preview):**
  - تشغيل المقطع المحدد فقط مع تكراره تلقائياً وتطبيق تأثير Fade مباشرة أثناء الاستماع.
- **حفظ وتعيين مباشر كنغمة رنين لأندرويد:**
  - يستخدم `MediaStore` (Android 10+ Scoped Storage) لحفظ النغمات في `Ringtones` / `Notifications` / `Alarms`.
  - يطلب إذن `WRITE_SETTINGS` بسلاسة لتعيين النغمة مباشرة عبر `RingtoneManager`.

## هيكل المشروع

```text
app/src/main/java/com/naghamati/ringtone/
├── MainActivity.kt
├── model/AudioModels.kt
├── audio/
│   ├── TimeFormatter.kt          # تنسيق وتحليل الأوقات + منحنى Fade
│   ├── WavTrimmer.kt             # قص WAV بدون فقدان + Fade + رسم الموجة
│   ├── Mp3FrameTrimmer.kt        # قص إطارات MP3 بدون إعادة ترميز
│   ├── MediaMuxerTrimmer.kt      # قص M4A/AAC و OGG/Opus بدون إعادة ترميز
│   ├── PcmFadeTranscoder.kt      # فك ترميز + Fade + تصدير WAV / M4A-AAC
│   ├── WaveformExtractor.kt      # استخراج الموجة الصوتية
│   ├── RingtonePreviewPlayer.kt  # مشغّل المعاينة والتكرار
│   └── AudioTrimEngine.kt        # إدارة الفحص والتوجيه الذكي
├── storage/
│   ├── RingtoneSaver.kt          # الحفظ عبر MediaStore
│   └── RingtoneSetter.kt         # إذن WRITE_SETTINGS وتعيين النغمة
└── ui/
    ├── theme/Theme.kt
    ├── components/
    │   ├── AppIcons.kt
    │   ├── WaveformEditor.kt
    │   └── TimeInputRow.kt
    ├── MainViewModel.kt
    └── MainScreen.kt
```

## البناء والتشغيل

1. افتح المجلد `NaghamatiRingtone` في **Android Studio**.
2. انتظر اكتمال مزامنة Gradle.
3. شغّل التطبيق على هاتف أندرويد (Android 8.0 / API 26 أو أحدث) أو محاكي.

أو عبر سطر الأوامر:

```bash
gradle testDebugUnitTest assembleDebug
```

ستجد ملف الـ APK التجريبي بعد البناء في:
`app/build/outputs/apk/debug/app-debug.apk`

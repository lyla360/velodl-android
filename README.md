# VeloDL v2.0 — Snaptube-Style Open-Source Video Downloader (yt-dlp + FFmpeg)

تطبيق أندرويد عصري ومفتوح المصدر بدون إعلانات، مصمم بأسلوب وتجربة **Snaptube** ومبني بـ **Kotlin + Jetpack Compose + Material 3** على محرك `yt-dlp` (تحديث تلقائي لآخر إصدار 2026) و`FFmpeg`.

## المميزات الرئيسية (v2.0)

- **تجربة Snaptube المتكاملة بدون إعلانات**:
  - شريط بحث ذكي: ابحث في يوتيوب مباشرة أو الصق أي رابط للتحميل الفوري.
  - شبكة مواقع سريعة (YouTube, TikTok, Instagram, Facebook, X, SoundCloud, Reddit, Vimeo).
  - **متصفح مدمج (WebView)** مع **زر التحميل العائم** الذي يلتقط رابط الفيديو تلقائياً.
  - **نافذة جودات منبثقة (Bottom Sheet)** مقسمة لصوت (`MP3 128K/320K`, `M4A`, `OPUS`) وفيديو (`360p` حتى `4K`) مع عرض الحجم التقريبي.
- **إصلاح كامل لأندرويد 11–15 ومحرك `yt-dlp`**:
  - حفظ الملفات عبر **`MediaStore`** في `Downloads/VeloDL` بدون أي مشاكل صلاحيات (`Scoped Storage`).
  - **تحديث تلقائي لـ `yt-dlp`** لأحدث إصدار عند فتح التطبيق + اختيار وضع توافق يوتيوب (`Player Client`) + `Cookies`.
  - دعم `--convert-thumbnails jpg` لتضمين الصور المصغرة دون أخطاء، وعرض السجل الكامل مع زر نسخ عند أي خطأ.
- **حجم مضغوط (Release + R8)**:
  - إزالة `material-icons-extended` و`aria2c` (استبداله بـ `-N 4` المدمج) + تفعيل R8 Minify & ShrinkResources + رفع `arm64-v8a` منفصلاً.

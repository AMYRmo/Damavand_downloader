# D_DL — Damavand Downloader

> **فارسی:** [پایین صفحه](#فارسی)

**D_DL** is an Android downloader powered by **yt-dlp**. Paste any video link —
YouTube, Instagram, TikTok, X/Twitter, Facebook, SoundCloud, Twitch, Reddit,
Vimeo, or any other site yt-dlp supports — pick a quality, and download it.
No site list is hardcoded: every URL goes straight to yt-dlp, so new sites
work as soon as yt-dlp supports them.

## Features (v1.0.0)

- Paste a link or share one from any app (D_DL appears in the share sheet)
- Fetches title, thumbnail, uploader, duration and available formats
- Quality picker: Best, 2160p / 1440p / 1080p / 720p / 480p / 360p, audio-only MP3 / M4A
- Downloads with live progress %, speed and ETA
- Pause / resume (real resume: yt-dlp continues the partial file), cancel, retry
- Foreground download notification, keeps downloading in the background
- Download history saved locally (Room), open / share / delete files
- Files land in `Download/D_DL` on the phone storage
- Persian + English UI, follows the phone locale (Persian first)
- In-app yt-dlp updater (Settings → Update yt-dlp)

## Engine

- **youtubedl-android 0.18.1** (`io.github.junkfood02.youtubedl-android`) —
  the maintained continuation of `yausername/youtubedl-android`, bundling
  **yt-dlp 2025.11.12** + Python 3.8, plus the **ffmpeg** artifact for audio
  extraction. It is the same library Seal uses. No fork, no vendored binary,
  no Chaquopy: the library is alive (last release 2025-11-16) and ships the
  newest yt-dlp, so there was no reason to vendor anything by hand.
- Downloads run as real yt-dlp processes (`--no-playlist`, `--no-mtime`,
  `--print after_move:filepath` to learn the exact output file).
- Pause destroys the process and keeps the `.part` file; resume re-runs the
  same request and yt-dlp continues from where it stopped.

## UI

Clean and tidy like Damavand, built with the design skills:

- Dark theme only, near-black `#0B0B0D` background, one cool-grey family
- **Damavand Red `#E5322D` is the only accent colour** — primary action,
  active state, progress. Nothing else is coloured.
- Moderate Liquid Glass on the main download card only: frosted fill,
  hairline luminous top edge, faint red ambient shadow. Everything else is
  flat matte surfaces.
- Shape lock: cards 24dp, fields 16dp, buttons 16dp, chips are pills.
- One main screen: URL card → active downloads → history. Settings behind
  the gear icon. No tabs, no clutter.
- Full state cycles: loading, empty history, inline errors with retry.
- 48dp touch targets, Material icons only (no emoji in chrome).

## Build

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Requirements: Android Studio (or JDK 21 + Android SDK 36), Gradle 8.11.1
via the wrapper. GitHub Actions (`.github/workflows/android.yml`) builds
debug + release APKs on every push to `main` and publishes them as a
**draft** release `v1.0.0` (arm64-v8a, armeabi-v7a, universal, plus the
debug APK).

Release APKs are **unsigned** for now — no keystore secrets exist for this
repo yet. To get a stable signature (so updates install in place), add
these repo secrets and wire `apksigner` into the workflow:

- `APP_KEYSTORE_BASE64`, `APP_KEYSTORE_PASSWORD`, `APP_KEYSTORE_ALIAS`,
  `APP_KEY_PASSWORD`

## Project

- Package: `com.amyrmo.ddl`
- Kotlin + Jetpack Compose (Material 3), minSdk 26, targetSdk 36
- Room (history), DataStore (settings), Coil (thumbnails), Navigation Compose
- License: Apache-2.0

## TODO (not faked, not in v1)

- aria2c as external downloader (optional speed-up; the library supports it)
- Playlist download (currently `--no-playlist`: a playlist link downloads
  only the single video)
- Subtitle download
- Download queue with a concurrency limit (v1 starts every download at once)
- In-app update check for D_DL itself

---

<a name="فارسی"></a>

## فارسی

**D_DL** یک دانلودر اندرویدی با موتور **yt-dlp** است. لینک هر ویدیویی را
بچسبانید — یوتیوب، اینستاگرام، تیک‌تاک، ایکس، فیسبوک، ساندکلاود، توییچ،
ردیت، ویمئو یا هر سایت دیگری که yt-dlp پشتیبانی می‌کند — کیفیت را انتخاب
کنید و دانلود کنید. هیچ لیست سایتی در کد نیست: همه لینک‌ها مستقیم به
yt-dlp می‌رسند، پس سایت‌های جدید به‌محض اینکه yt-dlp پشتیبانی‌شان کند کار
می‌کنند.

### امکانات (نسخه ۱٫۰٫۰)

- چسباندن لینک یا اشتراک‌گذاری آن از هر برنامه (D_DL در منوی اشتراک‌گذاری می‌آید)
- دریافت عنوان، تصویر بندانگشتی، آپلودکننده، مدت و فرمت‌های موجود
- انتخاب کیفیت: بهترین، 2160p / 1440p / 1080p / 720p / 480p / 360p، فقط صدا MP3 / M4A
- دانلود با درصد پیشرفت، سرعت و زمان باقی‌مانده
- توقف / ادامه (ادامه واقعی: yt-dlp از همان فایل نیمه‌کاره ادامه می‌دهد)، لغو، تلاش دوباره
- اعلان دانلود در پیش‌زمینه؛ دانلود در پس‌زمینه هم ادامه دارد
- تاریخچه دانلودها به‌صورت محلی (Room)؛ باز کردن / اشتراک‌گذاری / حذف فایل
- فایل‌ها در `Download/D_DL` حافظه گوشی ذخیره می‌شوند
- رابط فارسی + انگلیسی، مطابق زبان گوشی (اول فارسی)
- به‌روزرسانی yt-dlp از داخل برنامه (تنظیمات ← به‌روزرسانی yt-dlp)

### موتور

- **youtubedl-android 0.18.1** — ادامه نگهداری‌شده `yausername/youtubedl-android`،
  شامل **yt-dlp 2025.11.12** و پایتون ۳٫۸، به‌علاوه ffmpeg برای استخراج صدا.
  همان کتابخانه‌ای که Seal استفاده می‌کند. بدون فورک و بدون باینری دستی:
  کتابخانه زنده است و جدیدترین yt-dlp را دارد.
- توقف، پروسه yt-dlp را می‌کشد و فایل `.part` می‌ماند؛ ادامه، همان درخواست
  را دوباره اجرا می‌کند و yt-dlp از همان‌جا ادامه می‌دهد.

### رابط کاربری

تمیز و مرتب مثل دماوند: تم تیره، قرمز دماوند `#E5322D` تنها رنگ تأکیدی،
شیشه مایع (Liquid Glass) فقط روی کارت اصلی دانلود، یک صفحه اصلی
(کارت لینک ← دانلودهای فعال ← تاریخچه)، تنظیمات پشت آیکون چرخ‌دنده.

### ساخت

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

گیت‌هاب اکشن در هر پوش به `main`، APKهای دیباگ و ریلیز را می‌سازد و به‌صورت
ریلیز **پیش‌نویس** `v1.0.0` منتشر می‌کند. APK ریلیز فعلاً **بدون امضا** است؛
برای امضای پایدار (نصب آپدیت روی نسخه قبلی) باید سکرت‌های کی‌استور به ریپو
اضافه شوند (بالا را ببینید).

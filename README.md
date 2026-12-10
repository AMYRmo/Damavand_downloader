# D_DL — Damavand Downloader

> **فارسی:** [پایین صفحه](#فارسی)

**D_DL** is an Android downloader powered by **yt-dlp**. Paste any video link —
YouTube, Instagram, TikTok, X/Twitter, Facebook, SoundCloud, Twitch, Reddit,
Vimeo, or any other site yt-dlp supports — pick a quality, and download it.
No site list is hardcoded: every URL goes straight to yt-dlp, so new sites
work as soon as yt-dlp supports them.

## Features (v1.3.0)

**Torrents (new in 1.3.0)**
- Paste a **magnet link** in the main box, copy one (clipboard detection), tap
  one in any app or in the built-in browser, or open / share a **.torrent file**
  (Open with D_DL, or "Open a .torrent file" on the Downloads tab)
- Before anything downloads you see the torrent's name, total size and
  **file list with checkboxes** — download only the files you want
- Torrents run in the same queue and foreground service as every other
  download: progress, ↓/↑ speed, peers/seeds, ETA, pause / resume, remove
  (delete the files or keep the ones already finished), per-download
  notification with Pause / Cancel
- Resume data is saved, so unfinished torrents survive an app restart (they
  come back paused, like the rest of the queue, and continue without starting over)
- Finished files are saved to the same download folder (or the folder you
  picked) and appear in the **Library**, ready to play in the built-in player;
  non-media files open with another app
- Settings → Torrents: max download / upload speed, **seed after download**
  (off by default: a torrent stops as soon as it is done), **Wi‑Fi only**, DHT
- Engine: **libtorrent4j 2.1.0-39** (libtorrent 2.1, `org.libtorrent4j` on Maven Central)


**Download**
- Paste a link, share one from any app (D_DL appears in the share sheet), or
  let D_DL offer a link you just copied (clipboard detection, can be turned off)
- Fetches title, thumbnail, uploader, duration and the qualities the video
  really has, with approximate sizes
- Quality picker: Best or any available height (up to 4320p / 8K … 144p) with
  approximate sizes; audio-only MP3 / M4A at 128 / 192 / 256 / 320 kbit/s with
  a size estimate per bitrate
- Prefers H.264 video by default (plays on every phone and TV; can be turned
  off in Settings to allow VP9 / AV1 at the same resolution)
- Video + audio are merged by ffmpeg into MP4 when possible (MKV otherwise)
- **Playlists and channels**: pick the videos you want (select all / none) and
  download them in one batch with one quality preset (4320p … 144p) or as an
  MP3 / M4A batch at the chosen bitrate
- **Download queue** with a concurrency limit (1–5 at a time, Settings),
  live progress %, speed and ETA, merge/convert step shown
- Pause / resume (real resume from the partial file), cancel, retry; the queue
  survives the app being closed (restored paused)
- Notifications with **Pause / Cancel buttons for each download** (Pause all
  when several run), plus a "download finished / failed" notification
- Deep link: `ddl://download?url=<encoded link>` opens a link in D_DL

**Find**
- **In-app YouTube search** (yt-dlp `ytsearch20:`): tap a result to choose the
  quality, or the red button for a quick menu: download as video (default
  quality), download as audio (default format and bitrate), or more options.
  Typing words (not a link) into the main box searches too
- **Built-in browser** with quick links (YouTube, Instagram, TikTok, X,
  Facebook, SoundCloud, Aparat, Vimeo, Twitch, Reddit, Dailymotion, Google)
  and a floating **Download** button for the page you are on; sign in to a
  site there and downloads from the browser use that login

**Library & player**
- Library of finished downloads with All / Video / Audio filters
- **Built-in Media3 player**; audio keeps playing in the background with a
  media notification and lock-screen controls; video can too (headphones button)
- Share, open with another app, delete the file or just remove it from the list

**Settings**
- Theme: Dark (default) / Light / System
- Language: فارسی / English / phone language (Persian calendar dates in Persian)
- Download folder: any sub-folder of `Download/` (default `Download/D_DL`) or any
  folder you pick
- Default quality, audio-only default, audio bitrate, prefer H.264, downloads at the same time (1–5)
- Subtitles (languages, embedded), embed thumbnail, embed metadata
- aria2c (faster multi-connection downloads), proxy, import `cookies.txt`
- yt-dlp updater (stable or nightly channel)

Navigation: one bottom bar — Downloads · Search · Browser · Library; Settings
behind the gear on Downloads.

## Engine

- **youtubedl-android 0.18.1** (`io.github.junkfood02.youtubedl-android`) —
  the maintained continuation of `yausername/youtubedl-android`, bundling
  **yt-dlp 2025.11.12** + Python 3.8, plus the **ffmpeg** artifact for audio
  extraction. It is the same library Seal uses. No fork, no vendored binary,
  no Chaquopy: the library is alive (last release 2025-11-16) and ships the
  newest yt-dlp, so there was no reason to vendor anything by hand.
- Downloads run as real yt-dlp processes in a private per-download folder
  (`--print after_move:filepath` + `--progress` to learn the exact output file
  and keep the progress bar alive), then the file is published to
  `Download/<folder>` through MediaStore (Android 10+), or copied there on
  Android 8–9 (storage permission asked at runtime), or into a folder you picked.
- Pause destroys the process and keeps the `.part` file; resume re-runs the
  same request and yt-dlp continues from where it stopped.
- The **aria2c** artifact (`io.github.junkfood02.youtubedl-android:aria2c`) is
  bundled for the optional faster downloader.

## UI

Clean and tidy like Damavand, built with the design skills:

- Dark theme by default (near-black `#0B0B0D` background, one cool-grey
  family) plus an optional Light theme (Settings → Theme) with the same
  shapes, the same glass card and the same single accent
- **Damavand Red `#E5322D` is the only accent colour** in both themes — primary action,
  active state, progress. Nothing else is coloured.
- Moderate Liquid Glass on the main download card only: frosted fill,
  hairline luminous top edge, faint red ambient shadow. Everything else is
  flat matte surfaces.
- Shape lock: cards 24dp, fields 16dp, buttons 16dp, chips are pills.
- Four tabs in a bottom bar (Downloads, Search, Browser, Library); the glass
  URL card stays on Downloads. Settings behind the gear icon.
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
**draft** release `v<versionName>` (arm64-v8a, armeabi-v7a, universal, plus the
debug APK).

Pull requests into `main` get a build check (no release). Release APKs are
**unsigned** unless these repo secrets exist — then the workflow signs them
(stable signature, so updates install in place):

- `APP_KEYSTORE_BASE64`, `APP_KEYSTORE_PASSWORD`, `APP_KEYSTORE_ALIAS`,
  `APP_KEY_PASSWORD`

Local signed builds: pass the keystore with Gradle properties (never commit it):
`-Pddl.signing.storeFile=… -Pddl.signing.storePassword=… -Pddl.signing.keyAlias=… -Pddl.signing.keyPassword=…`

## Project

- Package: `com.amyrmo.ddl`
- Kotlin + Jetpack Compose (Material 3), minSdk 26, targetSdk 36
- Room (queue + library + torrents, with real v1→v2→v3 migrations), SharedPreferences
  (settings), Coil 3 + OkHttp (thumbnails), Media3 (player), Navigation Compose
- License: Apache-2.0

## Changelog

### 1.3.2 — DRM and clearer errors
- **DRM-protected items are recognised.** Some sites (e.g. many SoundCloud
  albums) lock tracks with DRM. D_DL does not and will not try to get around
  DRM; it now says so plainly: "This track is DRM-protected by the site and
  can't be downloaded", with no pointless Retry button.
- **Albums / sets without titles are checked first.** When a playlist's
  listing has no titles (every SoundCloud set), D_DL reads the items in full
  (up to 50) before you download: real titles and artwork appear, and
  DRM-protected / private / removed items are unticked and marked, with a
  summary such as "12 of 13 tracks are DRM-protected and were skipped".
- **Failed rows show a title**, never a raw `api-v2…` URL: the real title and
  artwork are looked up (also for failed rows saved by 1.3.1), or the link's
  slug ("trigger-point") is shown meanwhile.
- **One notice instead of many.** When several items of one playlist fail for
  the same permanent reason, the Downloads list shows a single card ("13
  tracks couldn't be downloaded: all are DRM-protected by the site") with
  Show items / Remove, and one notification instead of 13.
- **Clear errors in English and Persian** for DRM, private, removed,
  unsupported links, geo-blocking, sign-in required, HTTP 403 / 429, DNS
  ("check your internet, VPN or DNS") and timeouts / SSL handshakes. The raw
  yt-dlp text is still there under **Details** (with Copy). Retry is offered
  only where it can help.
- **Clear failed** action in the Downloads list.
- yt-dlp: the library (youtubedl-android 0.18.1, the newest) bundles yt-dlp
  2025.11.12; Settings → Update yt-dlp installs the current release
  (2026.12.06 at the time of writing). No change needed.

### 1.3.1 — bug fixes
- A seeding torrent was saved as "running" again a few seconds after it
  finished; after an app restart it came back paused and was copied into the
  download folder a second time. Seeding torrents now stay finished.
- Opening the magnet link of a torrent already in the queue could overwrite
  its resume data with an empty one (the download started over) or mark it
  failed; the lookup copy is now ignored.
- Removing a torrent while its finished files were being copied out made
  duplicates or half-published files; removal now waits for the copy and
  honours "keep files".
- When copying a multi-file torrent stopped part-way (e.g. storage full), the
  files already copied never appeared in the Library. They do now.
- "Keep files" on a paused torrent could silently keep nothing if the idle
  torrent engine shut down during the check.
- Retry after "storage full" now restarts at once (libtorrent's upload mode is
  cleared) instead of waiting up to ~10 minutes.
- Turning off "Seed after download" now stops torrents that are seeding.
- Pause is ignored while a finished torrent is being saved (it left the row
  paused after the files were already in the Library).
- `.torrent` links that redirect from http to https now download.
- Rare races fixed: a resumed torrent with no progress updates, a torrent
  cancelled while being added staying in the engine, two engine sessions on
  the same port after an idle stop.

## Known limitations

- Torrents download into the app's private storage and are copied into the
  download folder when they finish (MediaStore / SAF need a copy), so a
  finished torrent briefly needs its size twice in free space.
- A torrent that is seeding is not resumed after an app restart (its files
  are already in the Library). Android 15 limits background data transfers
  to about 6 hours a day; D_DL then pauses the queue.

- YouTube changes often: if a site stops working, use Settings → Update yt-dlp
  (try the nightly channel). Some YouTube formats need a JS runtime; the
  library bundles QuickJS for this.
- No in-app update check for D_DL itself yet.

---

<a name="فارسی"></a>

## فارسی

**D_DL** یک دانلودر اندرویدی با موتور **yt-dlp** است. لینک هر ویدیویی را
بچسبانید — یوتیوب، اینستاگرام، تیک‌تاک، ایکس، فیسبوک، ساندکلاود، توییچ،
ردیت، ویمئو یا هر سایت دیگری که yt-dlp پشتیبانی می‌کند — کیفیت را انتخاب
کنید و دانلود کنید. هیچ لیست سایتی در کد نیست: همه لینک‌ها مستقیم به
yt-dlp می‌رسند، پس سایت‌های جدید به‌محض اینکه yt-dlp پشتیبانی‌شان کند کار
می‌کنند.

### امکانات (نسخه ۱٫۳٫۰)

**تورنت (جدید در ۱٫۳٫۰)**
- **لینک مگنت** را در کادر اصلی بچسبانید، کپی کنید (تشخیص کلیپ‌بورد)، در هر برنامه یا مرورگر داخلی رویش بزنید، یا **فایل ‎.torrent** را باز / به اشتراک بگذارید («باز کردن با D_DL» یا دکمه «باز کردن فایل ‎.torrent» در زبانه دانلودها)
- پیش از شروع دانلود، نام، حجم کل و **فهرست فایل‌ها با چک‌باکس** نمایش داده می‌شود — فقط فایل‌های دلخواه را دانلود کنید
- تورنت‌ها در همان صف و سرویس پیش‌زمینه دانلودهای دیگر اجرا می‌شوند: درصد، سرعت ↓/↑، همتا/سید، زمان باقی‌مانده، توقف / ادامه، حذف (پاک کردن فایل‌ها یا نگه‌داشتن فایل‌های کامل)، اعلان هر دانلود با دکمه توقف / لغو
- اطلاعات ادامه (resume data) ذخیره می‌شود، پس تورنت‌های ناتمام پس از بستن برنامه باقی می‌مانند (مثل بقیه صف، متوقف برمی‌گردند و از همان‌جا ادامه می‌دهند)
- فایل‌های کامل در همان پوشه دانلود (یا پوشه انتخابی شما) ذخیره می‌شوند و در **کتابخانه** با پخش‌کننده داخلی پخش می‌شوند؛ فایل‌های غیررسانه‌ای با برنامه دیگر باز می‌شوند
- تنظیمات ← تورنت: حداکثر سرعت دانلود / آپلود، **سید بعد از دانلود** (پیش‌فرض خاموش: تورنت به محض تمام شدن متوقف می‌شود)، **فقط وای‌فای**، DHT
- موتور: **libtorrent4j 2.1.0-39** (libtorrent 2.1)


**دانلود**
- چسباندن لینک، اشتراک‌گذاری از هر برنامه، یا پیشنهاد خودکار لینکِ کپی‌شده (قابل خاموش کردن)
- دریافت عنوان، تصویر، آپلودکننده، مدت و کیفیت‌هایی که ویدیو واقعاً دارد، با حجم تقریبی
- انتخاب کیفیت: بهترین یا هر کیفیت موجود (تا 4320p / 8K و تا 144p) با حجم تقریبی؛ فقط صدا MP3 / M4A با بیت‌ریت ۱۲۸ / ۱۹۲ / ۲۵۶ / ۳۲۰ و حجم تخمینی هر بیت‌ریت
- ترجیح ویدیوی H.264 به‌صورت پیش‌فرض (روی همه گوشی‌ها و تلویزیون‌ها پخش می‌شود؛ در تنظیمات قابل خاموش کردن)
- ادغام ویدیو و صدا با ffmpeg در MP4 (در صورت امکان، وگرنه MKV)
- **پلی‌لیست و کانال**: انتخاب ویدیوها (همه / هیچ) و دانلود دسته‌ای با یک کیفیت ثابت (4320p تا 144p) یا به‌صورت MP3 / M4A با بیت‌ریت انتخابی
- **صف دانلود** با محدودیت هم‌زمانی (۱ تا ۵)، درصد، سرعت و زمان باقی‌مانده، نمایش مرحله ادغام/تبدیل
- توقف / ادامه واقعی، لغو، تلاش دوباره؛ صف پس از بستن برنامه حفظ می‌شود
- اعلان با **دکمه توقف / لغو برای هر دانلود** («توقف همه» وقتی چند دانلود هم‌زمان است) و اعلان پایان یا شکست دانلود
- لینک عمیق: `ddl://download?url=<لینک کدشده>` لینک را در D_DL باز می‌کند

**پیدا کردن**
- **جستجوی یوتیوب داخل برنامه** (`ytsearch20:`)؛ برای انتخاب کیفیت روی نتیجه بزنید یا دکمه قرمز برای منوی سریع: دانلود ویدیو، دانلود صدا یا گزینه‌های بیشتر. نوشتن کلمه (نه لینک) در کادر اصلی هم جستجو می‌کند
- **مرورگر داخلی** با دسترسی سریع (یوتیوب، اینستاگرام، تیک‌تاک، ایکس، فیسبوک، ساندکلاود، آپارات، ویمئو، توییچ، ردیت، دیلی‌موشن، گوگل) و **دکمه شناور دانلود**؛ با ورود به سایت در مرورگر، دانلود از همان حساب انجام می‌شود

**کتابخانه و پخش‌کننده**
- کتابخانه دانلودهای تمام‌شده با فیلتر همه / ویدیو / صدا
- **پخش‌کننده داخلی Media3**؛ صدا در پس‌زمینه با اعلان و کنترل صفحه قفل پخش می‌شود؛ ویدیو هم با دکمه هدفون
- اشتراک‌گذاری، باز کردن با برنامه دیگر، حذف فایل یا فقط حذف از فهرست

**تنظیمات**
- پوسته: تیره (پیش‌فرض) / روشن / سیستم
- زبان: فارسی / English / زبان گوشی (تاریخ شمسی در حالت فارسی)
- پوشه دانلود: هر زیرپوشه از `Download/` (پیش‌فرض `Download/D_DL`) یا هر پوشه دلخواه
- کیفیت پیش‌فرض، فقط صدا، بیت‌ریت صدا، ترجیح H.264، تعداد دانلود هم‌زمان (۱ تا ۵)
- زیرنویس (زبان‌ها، داخل ویدیو)، افزودن کاور و اطلاعات فایل
- aria2c (دانلود چنداتصالی سریع‌تر)، پراکسی، وارد کردن `cookies.txt`
- به‌روزرسانی yt-dlp (کانال پایدار یا شبانه)

ناوبری: یک نوار پایین — دانلودها · جستجو · مرورگر · کتابخانه؛ تنظیمات پشت آیکون چرخ‌دنده.

### تغییرات

#### ۱٫۳٫۲ — DRM و پیام‌های خطای روشن‌تر
- **موارد قفل‌شده با DRM شناخته می‌شوند.** بعضی سایت‌ها (مثلاً بسیاری از
  آلبوم‌های ساندکلاود) آهنگ‌ها را با DRM قفل می‌کنند. D_DL تلاشی برای دور زدن
  DRM نمی‌کند و حالا این را روشن می‌گوید: «این آهنگ توسط سایت با DRM قفل شده و
  قابل دانلود نیست» — بدون دکمهٔ بی‌فایدهٔ «تلاش دوباره».
- **آلبوم‌ها و ست‌های بدون عنوان اول بررسی می‌شوند.** وقتی فهرست یک پلی‌لیست
  عنوان ندارد (همهٔ ست‌های ساندکلاود)، D_DL پیش از دانلود موارد را کامل
  می‌خواند (تا ۵۰ مورد): عنوان و کاور واقعی نمایش داده می‌شود و موارد قفل DRM،
  خصوصی یا حذف‌شده علامت می‌خورند و از انتخاب خارج می‌شوند، با خلاصه‌ای مثل
  «۱۲ از ۱۳ آهنگ با DRM قفل شده‌اند و کنار گذاشته شدند».
- **ردیف‌های ناموفق عنوان دارند**، نه لینک خام `api-v2…`: عنوان و کاور واقعی
  پیدا می‌شود (برای ردیف‌های ناموفقِ ذخیره‌شده در ۱٫۳٫۱ هم)، و تا آن موقع
  نامک لینک (مثل «trigger-point») نمایش داده می‌شود.
- **یک پیام به جای چندین پیام.** وقتی چند مورد از یک پلی‌لیست به یک دلیل دائمی
  ناموفق می‌شوند، فهرست دانلودها یک کارت نشان می‌دهد («۱۳ آهنگ دانلود نشد: همه
  توسط سایت با DRM قفل شده‌اند») با «نمایش موارد» و «حذف»، و فقط یک اعلان.
- **پیام‌های خطای روشن به فارسی و انگلیسی** برای DRM، خصوصی، حذف‌شده، لینک
  پشتیبانی‌نشده، محدودیت کشوری، نیاز به ورود، HTTP 403 / 429، DNS («اینترنت،
  VPN یا DNS را بررسی کنید») و قطع اتصال / SSL. متن خام yt-dlp همچنان زیر
  **جزئیات** (با دکمهٔ کپی) هست. «تلاش دوباره» فقط وقتی نشان داده می‌شود که
  فایده دارد.
- گزینهٔ **پاک کردن ناموفق‌ها** در فهرست دانلودها.
- yt-dlp: کتابخانه (youtubedl-android 0.18.1، جدیدترین نسخه) yt-dlp
  2025.11.12 را همراه دارد؛ تنظیمات ← به‌روزرسانی yt-dlp نسخهٔ فعلی (هنگام
  نوشتن 2026.12.06) را نصب می‌کند. تغییری لازم نبود.

#### ۱٫۳٫۱ — رفع اشکال
- تورنتی که در حال سید بود چند ثانیه بعد از پایان دوباره «در حال اجرا»
  ذخیره می‌شد؛ پس از بستن برنامه، متوقف برمی‌گشت و فایل‌هایش دوباره در پوشه
  دانلود کپی می‌شد. حالا تمام‌شده می‌ماند.
- باز کردن لینک مگنتِ تورنتی که در صف بود می‌توانست اطلاعات ادامه دانلود را
  خالی کند (دانلود از اول شروع می‌شد) یا آن را ناموفق نشان دهد؛ درست شد.
- حذف تورنت در حین کپی فایل‌های تمام‌شده، فایل تکراری یا نیمه‌کاره می‌ساخت؛
  حالا حذف منتظر کپی می‌ماند و «نگه‌داشتن فایل‌ها» را رعایت می‌کند.
- اگر کپی تورنت چندفایلی وسط کار متوقف می‌شد (مثلاً پر شدن حافظه)، فایل‌های
  کپی‌شده در کتابخانه نمی‌آمدند. حالا می‌آیند.
- «نگه‌داشتن فایل‌ها» برای تورنتِ متوقف ممکن بود بی‌صدا هیچ فایلی نگه ندارد.
- تلاش دوباره پس از پر شدن حافظه حالا فوراً ادامه می‌دهد، نه بعد از ~۱۰ دقیقه.
- خاموش کردن «سید بعد از دانلود» حالا سیدهای جاری را متوقف می‌کند.
- توقف در حین ذخیره تورنتِ تمام‌شده نادیده گرفته می‌شود.
- لینک‌های ‎.torrent‎ که از http به https هدایت می‌شوند حالا دانلود می‌شوند.
- چند رقابت (race) نادر در موتور تورنت رفع شد.

### موتور

- **youtubedl-android 0.18.1** — ادامه نگهداری‌شده `yausername/youtubedl-android`،
  شامل **yt-dlp 2025.11.12** و پایتون ۳٫۸، به‌علاوه ffmpeg برای استخراج صدا.
  همان کتابخانه‌ای که Seal استفاده می‌کند. بدون فورک و بدون باینری دستی:
  کتابخانه زنده است و جدیدترین yt-dlp را دارد.
- توقف، پروسه yt-dlp را می‌کشد و فایل `.part` می‌ماند؛ ادامه، همان درخواست
  را دوباره اجرا می‌کند و yt-dlp از همان‌جا ادامه می‌دهد.
- تورنت‌ها با **libtorrent4j** (libtorrent 2.1) در حافظه خصوصی برنامه دانلود
  و پس از پایان در پوشه دانلود کپی می‌شوند؛ بنابراین تورنتِ تمام‌شده برای
  لحظه‌ای دو برابر حجمش فضای خالی لازم دارد.

### رابط کاربری

تمیز و مرتب مثل دماوند: تم تیره (پیش‌فرض) و تم روشن اختیاری با همان شکل‌ها، قرمز دماوند `#E5322D` تنها رنگ تأکیدی،
شیشه مایع (Liquid Glass) فقط روی کارت اصلی دانلود، چهار زبانه در نوار پایین
(دانلودها، جستجو، مرورگر، کتابخانه)، تنظیمات پشت آیکون چرخ‌دنده.

### ساخت

```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

گیت‌هاب اکشن در هر پوش به `main`، APKهای دیباگ و ریلیز را می‌سازد و به‌صورت
ریلیز **پیش‌نویس** `v<نسخه>` منتشر می‌کند؛ برای Pull Requestها فقط ساخت بررسی
می‌شود. APK ریلیز بدون سکرت‌های کی‌استور **بدون امضا** است؛ با افزودن سکرت‌ها
(بالا را ببینید) امضای پایدار می‌گیرد و آپدیت روی نسخه قبلی نصب می‌شود.

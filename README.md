# Sextant

**English** ｜ [简体中文](README.zh-CN.md)

A local file manager for Android. Plain Java, no third-party UI libraries, APK around 860 KB
(most of that is four protocol and archive jars: jsch, jcifs-ng, junrar, slf4j-api).

The interface is bilingual — the `EN` / `中` pill on the right of the top bar switches it and the
choice is remembered; the first launch follows the system language. Three appearance modes
(follow system / light / dark), also remembered.

> The name is the sextant: the instrument you hold up to measure where you are. A file manager does
> the same thing — first find out which level you are standing on, then decide where to go.
> No Chinese name yet; the English one will do.

## What it does

- Browse internal storage and memory cards (SD cards), folders first, sorted by name / size /
  date / type, ascending or descending; each folder row shows how many items are inside. With
  a card inserted, an "SD card" row sits at the top of internal storage — tap it to browse
  the card; at the card root the same row turns into "Internal storage" to take you back.
  Title, breadcrumb and tab follow the volume (`SD card 4013-9F87 › 书籍`)
- **History**: folders you open are kept in a list, most recent first (up to 40), reachable from
  `⋮ → History` — one tap jumps back, and Clear history in the same dialog wipes it
- **Sorting is remembered per folder**: change it in one folder and only that folder keeps it;
  folders you never touched follow whatever you used last. Stored on the device, so it survives
  closing the app or rebooting the phone
- **Tabs**: the row under the top bar. `+` opens a page, tap to switch, `×` closes, long-press for
  "keep only this one". Open pages are remembered locally
- **Storage analysis**: which folder takes the most space (top 12 with proportion bars, tap to drill
  down), the 20 largest files, and a duplicate scan — same size, same leading 64 KB, same SHA-256,
  three filters before anything is called a duplicate. Keep the first copy, send the rest to the
  recycle bin. Every folder and largest-file row has a `⋮` on the right (long-press works too):
  folders offer Open in file manager / Delete folder, files offer Open / Show in folder / Delete;
  deletes go to the recycle bin (restorable for 7 days) and the page rescans afterwards. The
  recycle-bin folder itself is left out of the totals and the duplicate scan
- **Checksums**: SHA-256 for selected files, matches `sha256sum` byte for byte
- **Built-in viewer**: images open in place with pinch zoom, double-tap zoom and swipe to the next
  one in the same folder; text files show in a monospaced font, UTF-8 or GBK detected, selectable
  and copyable
- **Text is editable**: tap Edit at the bottom of the viewer, change what you need, tap Save. It
  writes back in the encoding it read — UTF-8 or GBK, BOM or not — so Chinese never turns into
  garbage. Text over 2 MB opens read-only
- **Copy / move / paste**: select, copy or cut, then paste from the bar at the bottom of any folder.
  On a name clash it asks keep both / overwrite / skip. The whole batch shows progress and can be
  cancelled
- **Recycle bin**: deletes go to the bin first, restorable for 7 days, with delete-forever and empty
- **Favourites**: long-press to select, then `⋮ → Add to favourites`; files and folders both work.
  Favourited rows carry a ★ at the start of their second line, and `⋮ → Favourites` jumps straight
  there (a file opens as usual)
- **Back remembers where you were**: coming out of a subfolder lands on the item you just left; the
  same for switching tabs and leaving search. No jump back to the top of the list
- **No back arrow at the top level**: at internal-storage root or SD-card root the top-left arrow is
  gone, so a stray tap cannot close the app — leaving is the system back key
- **Batch rename**: `{name}` `{n}` `{ext}` in the rule, with a live preview of the first three
  results
- **Zip to archive**: multi-select and pack, with progress
- **Thumbnails**: photos and videos both show their picture in the list — a video uses the frame at
  the 1-second mark, because frame zero is usually black. Decoded thumbs are also written to
  `cacheDir/thumbs`, so coming back to the same folder later skips the decode entirely
- **Open with**: lists every app that can handle the file, with icons; my own ones that declared
  support for the type (YanZha, for instance) are dotted and float to the top
- **Send to PC**: with files selected, the first ⋮ entry is "Send to PC (3 items)" — handed to
  LanSplice for direct transfer over the LAN, so a paired PC starts receiving at once
- **One tap to my own apps**: select a single audio file and the ⋮ menu offers "Open in Night
  Carriage" and "Open in YanZha" at the very top. Night Carriage starts playing immediately and
  does not add the file to its library; entries appear only when the other app is installed and
  new enough
- **Tappable breadcrumb**: every segment of the path line under the title jumps to that level
- **Search**: file names in the current folder and its subfolders, results as you type, each result
  showing which subfolder it hides in. The "current / all storage" pill next to the box widens the
  scope to all storage (the whole card when you are on it, internal storage otherwise)
- **Browse by type**: ⋮ → Browse by type lists every image, video, audio file, document or
  download on the phone, newest first. It asks the system media database instead of walking the
  tree, so tens of thousands of photos come back instantly; the entries are still real files, so
  opening, selecting and compressing work exactly as usual
- **Properties**: name, type, location, size, modified time, permissions; folder size counted
  recursively
- Open a file in another app, share one or many, rename (main name only, extension kept), delete,
  new folder
- Long-press for multi-select, then copy / move / rename / share / delete in bulk
- **Bilingual**: every string — interface, menus, dialogs, error messages, help, about, terms —
  exists twice, switched from the top bar without touching the system language
- **Dark theme**: follow system / light / dark, remembered; icons and type colours change with it,
  not a plain inversion
- Hidden files are off by default, switchable from the menu
- All icons are drawn in code: folders look like folders, files take a colour by extension
  (documents red, images green, audio orange, video purple, archives brown)
- **Help, Terms & license, About** are real pages inside the app, not a toast
- **About has a real update check**: one GET to `api.github.com` only when you tap it, 8 s timeout,
  `User-Agent: Sextant/<version>`. Different version means "go get it from the official page";
  same means "already the latest"
- **Network storage**: SMB / WebDAV / FTP / SFTP — list, download, upload, new folder, rename,
  delete, with the same feel as local. Credentials stay on the device
- **Archives**: tap a `.zip`, `.rar`, `.tar` or `.tar.gz` (`.tgz`) to look inside without
  extracting; one level at a time (folders first), tap a folder to enter and Back to go up, with an
  item count on every folder row; ZIP names are read as UTF-8 or GBK whichever fits — even mixed
  within one archive — so Chinese names no longer come out garbled; extract to a folder of the
  same name; entries containing `../` are refused.
  tar and tar.gz are parsed by the app itself — no library shipped for them — with GNU long names
  and pax extensions handled, so Chinese names and deep paths stay intact
- **Password-protected archives**: encrypted ZIP / RAR ask once, the password stays in memory only.
  ZIP goes through PKWARE traditional encryption (ZipCrypto), parsed from the central directory
  instead of relying on the system library
- **Phone in your browser**: `⋮ → Phone in your browser`. Same Wi-Fi on both sides, scan the
  code with the PC browser, and the current folder opens there — read-only, one folder only,
  closes itself after five idle minutes or thirty minutes at most, a fresh one-time token per
  session, and never touches the internet. Keeps running when you switch apps

## Version history

### 1.8.3 (2027-01-02)

**SD cards are visible at last: an "SD card" row sits at the top of internal storage — tap it to browse the card; at the card root the same row turns into "Internal storage" to take you back.**

A Xiaohongshu user asked how to view the SD card. On a tablet with a card inserted, the app could read the card all along (pointing the debug path at it listed all 19 folders, Chinese names and item counts included) — but there was no way in from the UI: the app only knew one root, internal storage (/storage/emulated/0).

- **Volume row**: at a storage root (internal storage or SD card) the top of the list offers the other volumes: "SD card / 4013-9F87 · tap to browse the card", or "Internal storage · tap to go back" when on the card. Hidden inside subfolders, in search, in selection mode and in Browse by type
- **Title, breadcrumb and tab follow the volume**: on the card the title reads "SD card 4013-9F87" and the path starts at the volume root (`SD card 4013-9F87 › 书籍`) instead of `/ › storage › 4013-9F87`; the tab chip uses the short name "SD card"
- **Search scope is per volume**: "All" means the whole card when you are on it and internal storage otherwise; the wording is now "all storage"
- **Back works as at internal storage**: no back arrow at the card root, the system back key leaves the app; subfolders still step up
- **Also fixed the first-launch permission banner on Android 8.x**: it said "All files access" (Android 11+ wording); on 8.x it now says "Storage permission", matching the dialog that actually appears
- Cards are discovered through `getExternalFilesDirs` (cut at /Android/… to get the root) rather than `StorageVolume.getDirectory()` (API 30+); with no card, or an unreadable one, the row stays hidden

**Measured on device** (Mi Pad 4, Android 8.1 / MIUI 10, card volume 4013-9F87): APK 881,505 B (860.8 KB), versionCode 18300. After a fresh install the "SD card" row sits at the top of internal storage; tapping it opens the card root (19 items; correct title/breadcrumb/tab); tapping 书籍 opens the 77-item folder (`SD card 4013-9F87 › 书籍 · 77 items`); back returns to the card root and a second back leaves the app; "Internal storage" on the card root taps back; light, dark and English screens checked on screen.

**Known**: `⋮ → Browse by type` reads the system media library, which on Android 8.1 only covers internal storage — from the card, the categories still show the internal copy; browse the card by folder.

### 1.8.2 (2026-12-31)

**Video thumbnails are no longer a black square: films that open on black now get their title card, and anything else gets a frame you can actually see.**

A user on Xiaohongshu reported that some videos had thumbnails and some showed only a black
block. They were not failing to decode: the app always took the frame at 1 second via the
nearest keyframe, and films and series often open on several seconds (sometimes more) of black —
so the thumbnail was a frame from that black opening and looked like no cover at all.

- **Look for the title card first**: sample the opening (up to the first 3 minutes); a frame whose
  outer ring is a single colour and that has barely changed 0.8 seconds later is taken as a title
  or caption card. If no keyframe lands on it, a few points are probed with exact frames
- **Fallback**: the first opening frame that is not black (skipping black, white and dark fade-in
  frames); only an all-black video falls back to the 1-second frame
- **Ask the system when decoding fails**: if the app cannot pull a frame (a few HDR or uncommon
  codecs), it falls back to the system media library's thumbnail
- **Faster**: decode threads 2 → 3 with last-in-first-out order (rows on screen come first);
  a file that failed is not retried for 30 seconds, so one bad file cannot tie up the pool
- **Fresh cache directory**: old cached thumbnails include black covers, so they are re-made after
  the update (the old folder is cleaned up)
- **Update check opens the page that loads in mainland China**: "Quick download" opens this app's
  page on the site (download goes through an accelerated mirror); the GitHub release page sits
  next to it as the fallback

**Measured on device** (22122RK93C, Android 14): APK 877,409 B (856.8 KB), versionCode 18200.
Synthetic clips: black 4 s then a title card → thumbnail is the title card; title card only at
25 s → still the title card; all-footage clip → a normal frame; 10 minutes of pure black → black
frame fallback; H.264 / HEVC / 10-bit / 4K / rotated all produce thumbnails; corrupt and 0-byte
files are not retried for 30 seconds; the About → Check for updates dialog was checked on screen
(Quick download / GitHub page / Later).

### 1.8.1 (2026-12-30)

**Folder rows show how many items they hold; Chinese names inside archives are no longer
garbled, and opening one no longer spills every path at once.**

Two points raised by a user on Xiaohongshu:

- **Item count on folder rows**: every folder row in the file list now reads "Folder · 8 items" —
  direct children only, an empty folder says "0 items", the same idea as the stock file manager
- **Garbled names in archives**: Chinese ZIP entry names are usually GBK bytes without the UTF-8
  flag, but the previous version decoded everything as UTF-8 — names came out as question marks
  both in the list and after extraction. One archive often mixes both (emoji folders are UTF-8,
  the rest GBK). Now each entry is decoded on its own: Unicode Path extra field (written by 7-Zip
  and others) → strict UTF-8 → GBK when that fails; listing and extraction share the same decoder
- **No more flat archive listing**: every entry used to be laid out with its full path, which
  reads as a pile of files once nesting gets deep. Now only the current level is listed — folders
  first, files after; tap a folder to enter, the back arrow or system Back goes up; the line under
  the title shows where you are inside the archive, and the bottom bar shows "N items · M files ·
  size" for this level. Archives without explicit directory entries are split into levels from
  the paths themselves

**Measured on device** (22122RK93C, Android 14): APK 877,409 B (856.8 KB), versionCode 18100.
Synthetic test archive (16 entries, GBK and UTF-8 mixed, emoji folder name, four levels deep, plus
a GBK-only archive with no directory entries): all listed and extracted names correct;
`--ez selftest true`: `zip listed=16 out=9 files=9 bytes=1271861 ALL PASS`; folder counts,
level-by-level browsing, path line and count bar checked on screen.

### 1.8.0 (2026-12-19)

**Every row in Storage analysis now has actions.**

Before, the page was read-only: tapping a folder drilled deeper, tapping a large file opened it —
to delete a big folder that was taking up space you had to go back to the file manager and find it
yourself. Now each row under Biggest folders and Largest files carries a `⋮` on the right, and
long-pressing the row does the same:

- Folder: Open in file manager / Delete folder (to recycle bin)
- File: Open / Show in folder / Delete (to recycle bin)

Tapping the middle of the row still does what it did before. Deleting asks once, saying the item
moves to the recycle bin and is restorable for 7 days; afterwards the page rescans and the totals
and bars update. Duplicate groups already had "keep first, move the rest to the recycle bin" and
"show folder".

Also excluded the recycle-bin folder `.sextant_trash` from the scan and the duplicate scan — it has
its own screen, but it used to count toward the total and could appear under Biggest folders, where
drilling in only revealed numeric ids.

**Measured on device** (22122RK93C, Android 14): APK 873,313 B, versionCode 18000.
Self-test `--ez atest true`: recycle bin excluded, top file and folder correct, a file and a whole
folder moved to the recycle bin and restored intact, rescan totals unchanged — all pass.

### 1.7.0 (2026-12-10)

**Phone in your browser: nothing to install on the PC.**

`⋮ → Phone in your browser`. Both devices on the same Wi-Fi, scan the code on the phone
with the PC browser, and the current folder opens there — open files, download them.

The QR encoder is written from scratch (`Qr.java`): byte mode, error correction M,
versions 1–10, following ISO/IEC 18004 through data encoding, block RS parity,
interleaving, and picking the lowest-penalty of the eight masks. No third-party library —
a few hundred KB and a dependency that may stop being maintained is a bad trade for one
barcode. The output was decoded with zxing-cpp version by version: six cases from
21×21 to 33×33 all round-tripped intact.

Security is designed around the worst case being "somebody looked", and the rules live in
the code rather than in a reminder on screen: only GET and HEAD — PUT, POST and DELETE get
405; one folder only, the storage root and Android/ are refused; every request path is
canonicalised and compared against the root, so `../` and symlinks cannot escape; the
address carries a one-time token, regenerated per session and void on stop; it closes
itself after five idle minutes, thirty minutes total, a Wi-Fi change, or eight bad tokens;
the socket binds only to the private Wi-Fi address, so the mobile-data interface never
listens at all.

Switching to another app does not break it — a persistent notification with its own Stop
button keeps the process alive.

**Also fixed a real bug in those 863 lines.** `WebServer.rootProblem()` treated
"parent is `/storage/emulated/0`" as "you are trying to share the storage root", so
Download, DCIM and every other normal folder was refused with a single "the storage root
cannot be shared" message. A parent equal to the storage root is exactly what a folder one
level down looks like — it has to be allowed. Without that fix the feature is unusable.

**Measured on device** (22122RK93C, Android 14, browsing from a PC on the same Wi-Fi):
869,217 B, versionCode 17000. Index page 200, 9.9 KB, 76 entries listed at once;
a 9,993,652 B mp4 downloaded with a byte-for-byte match; no token 403, wrong token 403,
`../../` traversal 403, POST/PUT/DELETE all 405; still 200 four seconds after switching
to the home screen, with the "Sharing Download" notification in place.

### 1.6.2 (2026-12-08)

**About → My other apps: the ones you don't have now lead somewhere.**

Previously an installed app got an Open button and the rest were grey text with no way
forward. Now the rest carry a Get button that opens the tools page in your browser, where
each app has a description and a download.

Not linking straight to an installer for two reasons: the asset name carries the version,
so a single bump breaks the link; and dropping someone onto a bare APK is easier to install
by mistake than reading one paragraph first. The names are no longer dimmed either — the
button already says what the state is, and dimming the label only makes the row look dead.

**Send to PC now says who does the work.** That one is LanSplice's job: Sextant only hands
the file over through a standard Android share; connecting, pairing and transferring all
happen inside LanSplice, so it has to be installed on both the phone and the PC, paired once
on the same router. Skipping it is fine — share a folder on the PC, add it as SMB under
Network storage and upload straight from here; that part is built in. This is now written
up under Help → Not installed yet.

**Measured**: 861,025 B APK, versionCode 16002, 14 self-test checks still ending in
`ALL PASS`. Ran the About page with `--ez missing true` on a machine that has all four
apps, and all four rows showed Get; the same address opened in the browser through a
system intent and loaded the tools page.

### 1.6.1 (2026-12-08)

**Fixes a crash in 1.6.0: tapping the ⋮ overflow button closed the app.**

The "Browse by type" row was given the order `-1` so it would sit on top. Android's menu
internally packs the group and category into that number, and a negative value makes
`MenuBuilder` throw before a single row is drawn. The row is now order 0, and everything
below shifts down by one.

The self-test also grew a 14th item: build all four popup menus (browse, selection, sort,
browse-by-type) for real but never show them. Menus are only constructed at the moment you
tap, so none of the previous 13 checks could have caught this. All 14 now run on a real
device and end in `ALL PASS`.

**The licence paragraph on the About page was rewritten.** It used to read "do not drop the
author and claim it as your own" — defensive, and a bad way to greet someone. Now it names only
the two things MIT asks for: the notice and the licence text, with the name in both languages:

```
MIT License
Copyright (c) 2026 永远的兰兰
(Lanlan Eternal)
```

The signature line matches: `© 永远的兰兰 · Lanlan Eternal`.

**Measured**: 856,929 B APK, versionCode 16001; 14 self-test checks, one extra line
`menu ok`, last line `ALL PASS`.

### 1.6.0 (2026-12-08)

**Four small things that should have been there all along, plus one button.**

- **Text is editable.** The viewer used to be read-only. It now has Edit and Save at the bottom and
  writes back in the encoding it read — UTF-8 or GBK, BOM or not. Editing a `.txt`, a `.srt` or a
  config file on the phone no longer means copying it to a PC and back. Over 2 MB stays read-only
- **Browse by type.** ⋮ → Browse by type: images, videos, audio, documents, downloads. Stop hunting
  by folder path and look by what the thing is. It asks the media database, not a tree walk
- **Video thumbnails, cached on disk.** Previously only images had thumbnails, and that cache lived
  in memory only, so a restart threw it away. Now the frame at the 1-second mark (frame zero is
  usually black) is decoded once and written to `cacheDir/thumbs` as JPEG
- **tar and tar.gz.** Parsed in-house — shipping `commons-compress` would add 1 MB, more than the
  whole APK. GNU long names and pax extensions are handled
- **"More apps by Lanlan" on the About page**, catching up with a rule that landed after 1.5.0

**Measured** (Redmi K80 Ultra / Android 15 / HyperOS):

| | |
|---|---|
| APK | 856,929 B (836.8 KiB), versionCode 16000, minSdk 26 |
| Text edit, UTF-8 | 61 → 83 B, appended line read back in place, `enc=UTF-8 bom=false ALL PASS` |
| Text edit, GBK | 39 → 55 B, still written as GBK, Chinese intact, `enc=GBK ALL PASS` |
| Browse by type, downloads | 47 entries, header "Downloads · 47 items", newest first |
| Browse by type, documents | 75 entries, matched by MIME, no tree walk |
| Video thumbnails | two 3-second mp4s both show their real picture; the log shows cache hits |
| tar.gz | 6 entries / 3 files extracted / 5382 bytes, `ALL PASS` |
| Regression | the original 13 self-tests, `ALL PASS` |

**What this version does not solve**: images, videos and audio need the Android 13 media
permissions (`READ_MEDIA_*`); "All files access" does not stand in for them on this device. The
first tap asks once and remembers the answer. Deny it and those three categories stay empty (with an
explicit message) while documents and downloads keep working.

**Network policy**: nothing new goes out. Category lists read the local media database and
thumbnails are written to the local cache.

### 1.5.0 (2026-12-08)

**Wired up to my other apps.** A file manager is a transfer station: an audio file belongs in a
player or a transcriber, and a batch of photos belongs on the other computer. Neither should start
with scrolling through a picker full of system apps.

- **Select several files and the first ⋮ entry is "Send to PC"**: with three files selected it reads
  Send to PC (3 items). One tap hands them to LanSplice, and a paired PC starts receiving right away
  — no more sharing them one by one from the gallery. This is the headline of the release
- **Select one file and the ⋮ menu offers the right app at the top**: audio → Open in Night Carriage
  (plays right away, not added to its library), Open in YanZha (sent off to be transcribed)
- **Only what actually works is listed**: if the other app is missing or too old to understand the
  argument, no entry appears. A tap that does nothing is worse than no entry at all
- **Hands over a `content://` URI with a one-shot read grant, not an absolute path**: neither Night
  Carriage nor LanSplice holds all-files access, so a path would not open
- **About page gained "My other apps"**: LanSplice, Night Carriage, MoYin, YanZha — installed ones
  get an Open link, the rest just show a name, no download URLs
- **Other apps can use Sextant as a locator**: `--es show <path>` opens the containing folder and
  scrolls that one entry into view

**Fixed a long-standing bug nobody had spotted.** Handed-over URIs used to look like
`content://cn.lanlan.sextant.files//storage/...` (double slash). The system recorded the grant
against the double-slash form while the receiving app opened the normalised single-slash form, so the
two never matched and every read ended in `Permission Denial` — in practice, "tapped Send, the other
app got nothing". Single slash fixes it outright. `FileBridge` also gained `openAssetFile` (with the
real byte count) and `getType`, which is what lets a player compute duration and seek.

**Companion changes**: Night Carriage 1.10.1 (the `playfile` receiving end) and LanSplice for Android
1.10.5 (sends straight away, and re-scans the LAN when the stored address goes stale). All three are
needed for the above.

Measured on a Redmi K80 Ultra / Android 15:

| Item | Result |
|---|---|
| Send to PC, multi-select | 3 mp3s selected → menu showed "Send to PC (3 items)" |
| End-to-end transfer | 2 files (24.0 MB / 22.0 MB) → the PC side received 25,165,824 and 23,068,672 bytes, byte-identical |
| Automatic re-scan | phone still held the stale 192.168.0.100 while the PC was at .111: after 12 s it broadcast, switched address, connected and finished |
| Night Carriage handoff | 3-second test tone showed 0:03 / 0:03 with a live progress bar |
| `--es show` locator | opened `有声书` with `第 01 讲.mp3` selected and visible |
| File-operation self-test | 13 checks, last line `ALL PASS` |

APK 836,449 B (816.8 KB).

### 1.4.3 (2026-12-08)

**Each folder now remembers its own sorting, plus a history list of folders you have opened.** What 1.4.1 fixed was "where this screen was
scrolled to"; sorting itself was never stored, so restarting the app went back to name, ascending.
That gap is what this release closes.

- **Sorting is persisted** — `SharedPreferences` holds `mode|ascending` per path, written the moment
  you change it
- **Per folder, not global**: set Download to by date, newest first, and 我的文件 stays by name,
  ascending. A folder you never configured follows the last setting you used
- **Help → Browsing** gained a paragraph that spells this out
- **History**: opened folders stored locally in recency order (up to 40, de-duplicated, a revisit
  moves to the front); `⋮ → History` lists them and one tap jumps there; Clear history sits in the
  same dialog; a folder that no longer exists is reported and dropped
- **Self-test**: `--es sort 2 --ez asc false` sets and stores a sort, `--ez sortdbg true` logs what
  was read to `SextantSort`; `--ez hist true` opens the history dialog, `--ez histclear true`
  empties it first

Measured (Redmi K80 Ultra / Android 15): Download set to date-descending, force-stopped, reopened →
`dir=…/Download mode=2 asc=false src=dir`; a folder never configured → `mode=2 asc=false
src=default`; after changing 我的文件 back to name-ascending, Download still reported `mode=2
asc=false src=dir`.

APK 828,257 B. **Note**: 1.4.1, 1.4.2 and 1.4.3 are all exactly the same size — not because nothing
changed. The dex did grow (1,739,312 → 1,740,352 bytes); apksigner pads its signing block to 4 KB
alignment, which swallows small deltas.

### 1.4.2 (2026-12-08)

About page and repository only, no functional change.

- **The licence section is four paragraphs now, and no longer written twice** — MIT copyright line,
  welcome to fork, licence requirements, signature. The requirements paragraph only names the two
  things MIT asks for: the copyright notice and the licence text
- **The signature is readable**: `© 永远的兰兰` used the dimmest grey and nearly dissolved into the
  dark theme; it now matches body text
- **Two repository clean-ups**: the hard-coded LAN address in `tools/SmbProbe.java` became a
  placeholder; the promo-video script (which carried an absolute local path) left the public
  repository

Measured (Redmi K80 Ultra / Android 15): light and dark screenshots of About → Licence, four
paragraphs, no duplicate. APK 828,257 B, the same size as 1.4.1 — the signing block pads to 4 KB
alignment, so a small change of that order is invisible in the total.

### 1.4.1 (2026-12-08)

Three pieces of feedback from social media, plus one missing licence file.

- **Going back no longer jumps to the top**: each folder remembers where the list was standing; when
  you come out of a subfolder it first scrolls the item you just left into view, then falls back to
  the remembered position. Switching tabs and leaving search restore the same way
- **No back arrow at the top level**: at internal-storage root or SD-card root the top left is just
  the title. Other levels keep it, for going up one. The system back key leaves the app
- **Favourites completed**: `⋮` in multi-select has Add to / Remove from favourites for files and
  folders; favourited rows show ★; tapping a file in the list of favourites opens it, tapping a
  folder goes in; a missing original is reported and cleaned up
- **`assets/LICENSE` added to the APK**: the README claimed it for a while, the package never had it

Measured: file-operation self-test **13 items ALL PASS**; position memory
`--ez backpos true --ei at 6` → `kid=4 got=2 ok=true` (0 before the fix); favourites
`favadd n=3 stored=3` with ★ visible on the first three rows; APK 828,257 B, 4.1 KB more than 1.4.0.

### 1.4.0 (2026-12-07)

A round of "others have it, we do not", all of it everyday stuff:

- **Tabs** under the top bar, remembered across launches
- **Storage analysis**: recursive totals, proportion bars, drill down, with a stop button
- **Duplicate files**: three filters (size → leading 64 KB → full SHA-256), sorted by wasted space;
  keep the first, the rest go to the recycle bin rather than being deleted
- **Checksums**: SHA-256, up to 8 files at a time, copy the whole result
- **Built-in viewer**: downsampled decoding (4000×3000 does not OOM), EXIF rotation, pinch and
  double-tap zoom, swipe paging; text falls back to GBK when UTF-8 fails, up to 2 MB
- **Global search**: the scope pill switches from current folder to the whole storage, up to 900
  results
- **Password-protected ZIP / RAR**: `java.util.zip.ZipFile` rejects an encrypted archive outright, so
  the central directory is parsed by hand for ZipCrypto; RAR goes through junrar

Measured: 12-item self-test ALL PASS; encrypted ZIP (300 KB binary, Chinese name) 2 files / 300,040
bytes; encrypted RAR via WinRAR `-p` fully extracted; whole-storage analysis 284 GB / 63,935 files in
about 50 s with no OOM; duplicates in Download: 62 groups, 271 MB reclaimable.

### 1.3.0 (2026-12-07)

From "can look" to "can work":

- **Copy / move / paste** with a persistent paste bar, a keep-both / overwrite / skip question on
  name clashes, progress and cancel; same-volume moves use rename, instant and no second copy
- **Recycle bin** at `/sdcard/.sextant_trash`, index of original paths and times, per-item restore,
  delete forever, empty, 7-day expiry
- **Favourites** for folders, **dark theme** with its own palette (`#121418` / `#E6E9EE`), dialogs
  following the theme so no white-on-grey text
- **Batch rename**, **zip**, **thumbnails** (128 px, two-thread pool, 120 cached), **Open with** with
  a real app list, plus the `<queries>` declaration Android 11 requires

Measured: file operations ALL PASS, WebDAV and FTP add/change/delete all green, thirteen pages
screenshotted in both themes, APK 746,337 B.

### 1.2.0 (2026-12-06)

Bilingual interface: every string in two languages, a language pill in the top bar, the choice in
SharedPreferences, English dates as `Dec 6`.

### 1.1.0 (2026-12-06)

First release with network storage (SMB / WebDAV / FTP / SFTP) and archives (ZIP, RAR5 via junrar).
SMB took three stacked fixes — jcifs-ng needs `new BaseConfiguration(true)`, Android ships a
BouncyCastle provider without the asn1 package (157 classes cut out by constant-pool reference,
`tools/make_bc_min.py`), and NTLMv2 needs MD4 which Android lacks (hence `Md4Digest` and a
`MiniCrypto` that registers only MD4). APK grew by 53 KB, no new dependency beyond that.

## Network policy

Everything local works offline: browsing, search, rename, archives. Only two things ever go out —

1. Network storage you added and opened yourself (which server, and when, is your call)
2. One public version check on GitHub when you tap Check for updates — 8 s timeout, no device ID

Nothing else is uploaded, collected or advertised; there is no analytics and no crash reporting.
`AndroidManifest.xml` declares `INTERNET` and not even `ACCESS_NETWORK_STATE`.

## License

MIT, full text in [LICENSE](LICENSE). A copy also ships inside the APK as `assets/LICENSE`, so
unpacking the package is enough to find it.

Released under the MIT License. Forking, modifying and redistributing are all welcome — including
shipping your own edition — with no need to ask first. Official builds are published only in this
repository's Releases; same-named projects under other accounts are maintained by their own authors,
with their own version numbers and builds.

Two things the licence asks you to keep, both shipped with this build: the copyright line above
(永远的兰兰 / Lanlan Eternal), and the full MIT licence text (`LICENSE`, also bundled inside the APK).

## Known limits (not skipped — Android says no)

| Limit | Why |
|---|---|
| `/Android/data`, `/Android/obb` | Since Android 11 these stay unreadable even with all-files access; root only. ES and MT cannot get in either |
| "All files access" | Granted by hand once on first launch. Fine for sideloading, no good for Google Play |
| Credentials for network storage | Stored in plain text inside the app's private directory — unreadable by other apps, visible on a rooted phone. Not encrypted |
| WinZip AES encrypted ZIP | Only PKWARE traditional encryption (ZipCrypto) is implemented. AES-marked `.zip` says so plainly instead of failing silently |
| ZIP64 | Falls back to the system implementation at the zip64 marker, which means encrypted entries there are out of luck |
| Recycle bin space | Lives in `.sextant_trash` on internal storage, same volume as the originals. On a nearly full phone, empty the bin first |

## Build

JDK 17 and an Android SDK (build-tools 34, platforms/android-34, cmdline-tools). SDK and signing key
stay outside the repository, pointed at by environment variables:

```bash
# the four jars are not in the repo; fetch them once (about 1.6 MB)
python tools/fetch_libs.py

export SEXTANT_ANDROID_BUILD=/path/to/android-build   # contains dl/jdk-*, sdk/, *.keystore
export SEXTANT_KS_PASS=your-signing-password
python tools/build_apk.py 1.4.2 14200
```

`SEXTANT_ANDROID_BUILD` must contain `dl/jdk-17.0.13+11` and `sdk/`; the key defaults to
`lanlan.keystore` in the same directory with alias `lanlan`, overridable with `SEXTANT_KS` and
`SEXTANT_KS_ALIAS`.

The toolchain is hand-rolled: javac → d8 → aapt2 → merge dex → zipalign → apksigner, no Gradle and
no AndroidX — framework `ListView` and `AlertDialog` only.

d8 comes from `sdk/cmdline-tools/latest/lib/r8.jar` rather than build-tools' `d8.bat`: the bundled
R8 8.2.2-dev throws an internal NPE on jsch's anonymous inner class (`Channel$1`,
`inner_name_index=0`) and the whole dex build fails.

Intermediate files go to `%TEMP%\sextant_build` because aapt2 reports `failed to open directory` on
non-ASCII paths on Windows (an encoding problem, not a missing directory).

## Self-test entry points

Activities are reached through intent extras so adb can land on any page directly (InfoActivity is
not exported):

```bash
# storage analysis (--ez dup true jumps straight into the duplicate scan)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page analyze --es path /sdcard
# storage analysis action self-test (recycle bin excluded, file/folder trash + restore; ends in an ALL PASS)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page analyze --es path /sdcard/Download --ez atest true
# for screenshots: open the action menu / delete confirmation on the first row (dir or file)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page analyze --es path /sdcard/Download --es amenu file
# built-in viewer
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page view --es path /sdcard/x.jpg
# encrypted archive: --es pass preloads the password
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip --es path /sdcard/x.zip \
  --ez selftest true --es pass your-password
# tabs: --ez tab true opens three pages
# memory card entry: --ez volopen true taps the "SD card" row on internal storage by itself
# about page (--ez check true taps Check for updates once)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page about --ez check true
# about page scrolled to the bottom (MIUI blocks even input swipe, so the page scrolls itself)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page about --ez atend true
# phone in your browser: --ez shareon true starts sharing, --ez shareoff true stops it
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download \
  --ez share true --ez shareon true
# help / terms and license
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page help
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page legal
# land in a specific folder
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download
# force the interface language (MIUI blocks input tap unless USB debugging (Security settings) is on)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard --es lang en
# land in the search state
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard --es search memo
# network storage: type 0=SMB 1=WebDAV 2=FTP 3=SFTP, a trailing 1 runs a full add/change/delete pass,
# the 9th field is an optional display name (blank uses the address)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page net \
  --es quick '1|127.0.0.1|8099|/|lan|sextant||1'
# archives: --ez selftest true extracts to _selftest_out and logs the result
# screenshot hook: open the archive straight at a sub-folder (MIUI blocks input tap)
#   am start ... --es page zip --es path /sdcard/Download/x.zip --es sub 'a/b/'
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip \
  --es path /sdcard/Download/x.zip --ez selftest true
# file-operation self-test: copy, name clash, move, bin in and out, zip, rename rules,
# favourites add/remove/dedupe, top-level detection. The last log line is ALL PASS or FAIL n
adb shell am start -n cn.lanlan.sextant/.MainActivity --ez ztest true
# position memory: scroll to item 6, enter the nearest subfolder, come back, check got lands near it
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/我的文件 \
  --ez backpos true --ei at 6
# favourites: put the first three items here into the folder (watch the ★), or open the list
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/我的文件 --ez favadd true
adb shell am start -n cn.lanlan.sextant/.MainActivity --ez favlist true
# extraction through the real path: a wrong password says so, a right one reports completion
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page zip \
  --es path /sdcard/x.zip --es pass your-password --ez exttest true
# jump to a file (the external locator API any other app can call)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es show "/sdcard/Download/a.mp3"
# select the first file and pop the menu; --ei ownsend 0 hands it straight to LanSplice
# (1 Night Carriage / 2 MoYin / 3 YanZha); add --ei ownn 3 to hand over three at once
# (only the transfer target takes a batch)
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --ei select 1 --ez selmenu true
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --ei ownsend 0
# sorting: set this folder to by date, newest first; --ez sortdbg true logs what was read
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --es sort 2 --ez asc false
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard/Download --ez sortdbg true
# appearance: dark / light / auto
adb shell am start -n cn.lanlan.sextant/.MainActivity --es theme dark
# recycle bin page, or seed a few entries first
adb shell am start -n cn.lanlan.sextant/.MainActivity --es page trash
adb shell am start -n cn.lanlan.sextant/.MainActivity \
  --es trashadd "/sdcard/a.jpg|/sdcard/b.jpg"
# screenshot helpers: select the first 3 items / pop a dialog / preload the clipboard
adb shell am start -n cn.lanlan.sextant/.MainActivity --es dir /sdcard --ei select 3
adb shell am start -n cn.lanlan.sextant/.MainActivity --es demo rename
#   demo: rename / delete / zip / theme
adb shell am start -n cn.lanlan.sextant/.MainActivity \
  --es clip "/sdcard/a.jpg|/sdcard/b.jpg" --ez cut true
# open-with: show the app list immediately
adb shell am start -n cn.lanlan.sextant/.MainActivity --es openwith /sdcard/x.m4a
adb logcat -s SextantSelfTest
```

`am start` reuses an Activity already on the stack and misses the new extras, so **force-stop before
every test**. Do not put a path with spaces straight into `--es`: adb joins the arguments into one
command line and the device-side shell splits it again, breaking the path. Either use a name without
spaces or wrap the whole command in single quotes.

## Layout

```
src/
  AndroidManifest.xml    permissions, activities, FileBridge
  MainActivity.java      list, browsing, multi-select, menus, copy/paste, batch rename, open-with
  InfoActivity.java      about / help / terms and license
  NetActivity.java       network storage configurations
  NetBrowseActivity.java network browsing (download / upload / rename / delete)
  ArchiveActivity.java   ZIP / RAR viewing and extraction
  TrashActivity.java     recycle bin (restore / delete forever / empty)
  AnalyzeActivity.java   storage analysis (proportions / large files / duplicates)
  ViewerActivity.java    image and text viewer (zoom, paging, encoding detection)
  Scanner.java           storage walk (explicit stack, no recursion; three-filter duplicates)
  Tabs.java              tab state and persistence
  Hash.java              SHA-256 / MD5
  ZipCrypt.java          central-directory parsing and PKWARE decryption
  EntryAdapter.java      ListView adapter (rows built in code, no XML; thumbnails)
  Entry.java             list item
  L.java                 interface language (L.t("中文", "English"))
  Ui.java                palette, theme, dp, icon drawing (no image assets)
  Ops.java               batch copy/move/zip with byte progress and clash policy
  Trash.java             bin index and moving
  Fav.java               favourites
  FileOp.java            single-file copy/move/delete/rename/unique-name/mime
  FileBridge.java        minimal FileProvider (the framework has none)
  Remote.java            network configuration (protocol, host, port, path, account)
  Store.java             the interface four protocols share
  Http.java              hand-written HTTP client (PROPFIND is not available via HttpURLConnection)
  DavStore.java          WebDAV
  FtpStore.java          FTP (PASV, separate control and data connections)
  SftpStore.java         SFTP (jsch)
  SmbStore.java          SMB (jcifs-ng)
  res/values/            colours and themes
  res/mipmap-*/          launcher icon (generated by tools/make_icon.py)
  assets/LICENSE         licence text, inside the APK
libs/                    third-party jars (tools/fetch_libs.py; not in the repo)
tools/
  build_apk.py           build (javac → d8 → aapt2 → zipalign → apksigner)
  fetch_libs.py          fetch the four jars
  prep_libs.py           strip multi-release / module-info so d8 accepts them
  make_icon.py           icon
  dav_server.py          WebDAV test server (8099)
  ftp_server.py          FTP test server (2121 / PASV 2122)
  SftpTestServer.java    SFTP test server (Apache MINA SSHD, 2222)
  mk_enc_zip.py          build a ZipCrypto archive to exercise the decrypt path
  SmbProbe.java          SMB reachability probe
  mk_smb_share.ps1       create the SMB test share and account (admin)
  setup_smb_test.bat     elevated entry point for the above
```

## Next

1. Group the recycle bin by the folder it came from — easier to scan than one long list
2. Two panes / tablet split view with drag to move
3. An editable text viewer (it only reads today)
4. Ship our own encrypted archive (rare request, further down)
5. Grid view for folders full of images

---

© 永远的兰兰 · Lanlan Eternal

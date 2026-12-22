# GoMuse v0.4.4 — Nav Bar Fix + Pixel Office Animation Rules (multi-login slots, in-app updater)

One workspace. Multiple AI assistants. Collaborative work.

GoMuse is a virtual AI office for Android. **Core concept:** multiple real
Muse accounts log in inside GoMuse, each account is one AI employee slot
with its own separate login session, and those logged-in employees work
together through the Muse Talk group chat — instructions, assigned tasks
divided by responsibility, and reports back in the group.

**No demo data.** A fresh install starts with a completely empty office:
no staff, no chat messages, no stats. Upgrading from v0.1/v0.2 automatically
purges the old pre-filled example staff and their tasks/reports, while real
logged-in slots, sessions, tasks and theme are preserved.

## How to add a Muse account

1. Tap the big **＋ Add Muse Account** button on Home (also in empty states
   and GoMuse Office).
2. Fill in the employee **name** and **role/responsibility** (skill and
   colour optional), then tap **"Add + Login gara"**.
3. The Muse login page (https://muse.ai) opens inside that slot —
   log in with your real Muse account.
4. Tap **"Login bhayo — Mark logged in"**. That account is now your AI
   employee. Repeat for up to 10 accounts; each stays logged in in its own
   separate slot session.

## How multi-login works (v0.2 architecture)

- Each slot (1–10, the reference free tier) runs in its **own Android
  process** (`:slot1` … `:slot10`, one activity class per slot).
- Before any WebView is created in that process, the slot calls
  `WebView.setDataDirectorySuffix("slotN")`, so every slot gets its own
  `app_webview_slotN` directory: **separate cookies, DOM storage and login
  session per Muse account**. Accounts stay logged in simultaneously and
  never overwrite each other. Sessions persist across app restarts.
- AndroidX WebKit `ProfileStore` was evaluated and rejected for now: it
  needs an extra AAR dependency in the manual no-Gradle pipeline and
  depends on the device WebView version supporting multi-profile; the
  process + data-directory-suffix approach is dependency-free and works
  on Android 9 / LDPlayer.
- The main process is the only writer of employees/tasks data
  (SharedPreferences JSON). Slot processes report login status back via
  small atomically-written files (`slot_status_<id>.json`, tmp + rename);
  no multi-process SharedPreferences.
- Slot screen: GoMuse header (employee, slot, role), back, reload,
  **"Login bhayo — Mark logged in"**, open-in-browser fallback,
  logout/clear-session for that slot only, loading progress, visible
  error page with retry. WebView supports JavaScript, DOM storage,
  cookies incl. third-party for auth redirects, OAuth popups in-slot,
  and a file chooser.

## Account-safety boundary (manual-send, no automation)

You log in yourself on Muse's own page (https://muse.ai). GoMuse
**never** captures, stores, logs or transmits passwords/OTPs, never reads
page content, never injects JavaScript, never scrapes replies and never
sends messages automatically — Muse's terms prohibit automated data
collection, and automation would risk your accounts.

So Muse Talk / Broadcast / Assign Task use a **relay queue**: GoMuse
divides your instruction by each employee's responsibility and prepares a
task message per employee. You tap **Copy task → Open slot**, paste and
send it yourself inside that Muse account, then **Paste report** back
into Muse Talk. Task status: Prepared → Sent → Report received → Done;
the final report is compiled in the group chat. Muse employees never get
fake/simulated replies; only Agent Talk model replies are simulated (and
labelled) until API keys connect.

## What works in v0.4.4
- **v0.4.4 bottom nav fix:** floating rounded pill + background band
  removed. Nav is a full-width bar anchored to the bottom screen edge
  (no margins, top corners lightly rounded + top border), centre
  Monitor coral button raised above the bar without covering content,
  scroll content runs full-screen behind the transparent raised area
  (visible behind nav) with bottom padding = nav height so the last
  card scrolls fully clear. All main screens, 3 themes.
- **v0.4.4 office workflow (OFFICE_WORKFLOW_PLAN.md):** guided 7-stage
  meeting in the group thread with stage bar (current highlighted,
  stage-only primary button + Next): 1 Boss broadcast to every staff
  individually, 2 staff group msg to all others, 3 Manager assigns
  per-staff work, 4 work + staff-to-staff direct msg, 5 all staff
  report to Manager (auto-creates Manager final result card),
  6 Boss result + approve = Done, 7 meeting complete / new round.
  Manual mode default (message exactly as written). Pixel animation
  follows stage: broadcast/group/report = meeting room, assigned work
  = desk typing, final = Manager/Boss.

## What works in v0.4.3
- **v0.4.3 Pixel Office animation state machine:** WORK = fixed desk,
  seated typing + monitor glow/code blink; IDLE = sofa/coffee/chat/
  stretch/hallway human-like interaction (Manager sometimes reports
  to Boss room); MEETING = group/Boss-flow members seated around the
  meeting table, Manager/Boss head seat, speaker bubble + raised hand,
  others nod; BOSS = boss desk; WAIT (login pending) = desk + Zzz.
  Waypoint routing via hallway/doors (no walking over furniture/walls),
  separation, non-overlapping name labels, walk leg-swing + facing,
  Choreographer delta-time (120fps, pause off-screen). Office screen
  legend line: working / meeting / idle / login-pending counts.
- **v0.4.3 group chat UX + Manual mode:** step guide card in thread,
  per-staff big Slot khola + copy / Jawaf hala cards in the thread with
  Tayar/Pathako/Jawaf aako status, Final report enabled only after a
  reply, high-contrast system bubbles, header buttons not cut.
  Composer mode toggle Manual (default — message copied exactly as
  written, no template/context) / Template (role+context prompt),
  persisted. No auto-send/scraping, stated clearly in UI.

## What works in v0.4.2
- **v0.4.2 Pixel Office home card redesign:** Manager mascot, office
  name, staff/logged-in count, staff avatar row, Office khola button;
  sano mini floor plan removed. Empty office = mascot + safa text,
  no empty-room floor plan. Office floor plan labels/workers bigger.
- **v0.4.2 scroll jump fix:** per-screen scrollY preserved across tab
  switch, theme/lang change and bottom-nav rebuild.
- **v0.4.2 bottom nav vector icons:** Canvas-drawn team/building/
  pulse/chat/gear, selected coral, theme-aware.
- **v0.4.2 staff data safeguard:** load union-merges main + backup
  pref + backup file; save never overwrites staff with an empty list
  (except intentional delete/reset) and never before load; add/delete
  sync-save; Settings/empty-office "Staff data farkau" recovers from
  backups + slot WebView session scan.

## What works in v0.4.1

- **v0.4.1 Manager mascot icon:** Bishal-chosen Mascot 2 (fluffy cream,
  glasses + headset, coral) is the launcher/adaptive/round icon.
- **v0.4.1 true edge-to-edge layout:** background/content fills the whole
  display incl. status/cutout area (no dead negative-space band on top,
  nothing clipped when scrolling); bottom nav fixed at the very bottom
  in the layout column, never floating over staff cards — last card
  scrolls fully into view above it. All screens incl. chat + slot login.

## What works in v0.4.0

- **v0.4.0 Pixel Office farkiyo:** floor plan (boss/work/lounge/kitchen/
  meeting/hallway) with animated pixel workers = real staff only, name
  labels, speech bubble with latest task/report, tap worker = open slot,
  long-press = rename staff. Office name renameable in Settings and from
  the Pixel Office screen (default "GoMuse Office"). Home card shows a
  mini floor plan; Office tab = floor plan + staff list.
- **v0.4.0 Muse Talk relay group chat:** room list, create group
  (name + members), 1-to-1 chat from staff cards, thread with rounds and
  turn indicator, recipient picker (everyone / one member), prepared
  prompt with group context (accounts read each other's replies),
  "Open slot + copy", paste reply back into the thread, final report
  compile + copy. Rooms/messages persist locally. Still no JS
  injection/scraping/auto-send — account safety boundary unchanged.
- **v0.4.0 smoothness/120fps:** highest display refresh rate requested
  (preferredDisplayModeId, API-guarded, Main + Slot), hardware
  acceleration, Choreographer delta-time Pixel Office animation with
  cached static floor-plan bitmap and zero-alloc draw, short screen
  transitions, async save/file-backup/photo decode off main thread.
- **v0.4.0 staff profile photo:** gallery/photo-picker (no permission),
  centre-crop circle, internal storage per staff id, change/remove,
  shown on Home/Office/Pixel Office/group thread/Monitor; initial
  avatar when no photo. Decode downscaled to max 512 off main thread.
- **v0.4.0 Boss→Manager→Staff:** staff level Boss/Manager/Staff (form +
  card badge); Muse Talk "Boss ko kaam" flow — Boss writes work, picks
  Manager, Manager division prompt, staff task prompts with division
  context, Round 2 staff-staff comments, Manager final report prompt,
  Boss approve = Done (Monitor status). All relay, no auto-send/scrape.
- **v0.4.0 Agent Talk audit:** Broadcast/Muse Talk/Agent Talk/Features
  flows audited; Agent Talk no longer gives simulated replies — Gemini
  API key (Manage, local storage only, never logged) gives real API
  replies, without a key it clearly says so in Roman Nepali.
- **v0.4.0 Social tab fix:** Social/Agent AI tabs always show content;
  tab rebuilds start scrolled to top (blank white screen fixed).
- **v0.4.0 staff-data safety:** tolerant per-item parse, staff restore
  from backup (pref + atomic file) if the main copy is damaged/empty,
  damaged data is never overwritten by an empty list, synchronous save.
- **v0.3.4 crash fix:** v0.3.3 could fail to open (unguarded API 30+
  `WindowInsets.Type` calls in insets listeners crash Android 9/10;
  startup had no guards). Now: crash handler first, full-screen/theme/
  lang/data load all defensive with safe defaults, API-safe insets
  helper, corrupt-data backup instead of crash-loop, fallback screen.
- **v0.3.4 back button:** 1 step back only (nav stack; dialogs/forms/
  chats/office/monitor/sessions/settings -> previous/Home; slot WebView
  popup -> web history -> main; Home double-back exits). Predictive
  back callback registered on API 33+.
- **v0.3.4 update card:** notes scroll in a capped area, Update/Pachi
  buttons pinned visible at card bottom, dialog fits screen width.

## What works in v0.3.3

- **v0.3.3 full screen (Bishal: "complete screen occupy garos"):** every
  screen — Home, Office, Monitor, Sessions, Settings, Muse Talk, Agent
  Talk and every slot login — hides the status bar and navigation bar
  and occupies the complete display edge-to-edge
  (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE` on API 30+, legacy
  `IMMERSIVE_STICKY` on API 28-29, in `FullScreen.kt`). Swipe from an
  edge shows the bars briefly, then they auto-hide; re-applied on
  resume/window-focus so dialogs, keyboard, installer and system
  settings returns re-hide them. Layout pads only for display cutout
  (notch, `shortEdges`) + keyboard (IME), never for the hidden bars,
  so headers/bottom nav/action bars/composers are never cut and do
  not jump when transient bars appear.
- **v0.3.3 three themes:** Settings picker + home heart toggle cycles
  **Gadha** (dark plum reference), **Halka** (light mint reference),
  **Minimal Seto** (white background, black font, light grey cards,
  solid flat colours, no gradients, black primary buttons). Persisted
  (`themeMode`), applied on all screens including slot login
  header/bottom bar (passed via intent), Muse Talk, Agent Talk,
  Monitor and the update card.
- **v0.3.3 GoMuse Office (Pixel Office removed):** no pixel art
  anywhere (`PixelOfficeView.kt` deleted). Default office name is
  **GoMuse Office**, editable in Settings ("Office ko name" + Save,
  max 30 chars, empty falls back to GoMuse Office, persisted; launcher
  name stays GoMuse). Home card shows office name + staff count +
  "Office khola"; Office tab is a clean staff overview list (avatar
  initial, name, role, slot, ● Logged in / ○ Login baki, latest
  task/status; tap opens the slot; empty state with Add button).
  Muse Talk header shows the office name as the room name.


- **v0.3.2 slot login screen fix (from Bishal's screenshot):** the slot
  WebView was squeezed into the bottom half by an inflated wrap-content
  header with an overflowing 3-chip action row, and the header sat under
  the status bar (targetSdk 35 edge-to-edge, no insets). Now: fixed 56dp
  slim header, WebView frame fills all remaining space (weight), slim
  bottom action bar (Login bhayo / Browser / Logout, single line),
  system-bar insets applied, `adjustResize` for the keyboard, short
  toasts, all slot-screen text in Roman Nepali.

- **v0.3.1 UI fixes (from Bishal's v0.3.0 screenshot):** Muse / Social /
  Agent AI tabs fully visible (no truncation), bottom content scrolls
  fully clear of the floating navigation, and the Monitor label is no
  longer covered by the raised centre button. Muse Talk chips scroll
  horizontally instead of truncating.

- **Home / Accounts (dark plum + light mint, persisted):** exact reference
  design, Broadcast / Muse Talk / Agent Talk / Features, GoMuse Office card
  (office name + staff count), Muse / Social / Agent AI tabs,
  employee cards showing Logged in / Not logged in + slot. Empty
  states with a prominent ＋ Add Muse Account button everywhere needed.
  Tapping a real employee opens their Muse session; `···` opens detail.
- **Add Muse Account:** name, role/responsibility, skill, colour →
  creates a slot → immediately opens the Muse login page in that slot.
  Edit/remove from employee detail; remove offers clear-session.
- **No demo data:** no seeded staff, no sample chat messages, Monitor
  starts at real zeros (0 accounts, 0/0, 0 warm, 0 opens, empty chart),
  GoMuse Office/Sessions/Broadcast/Muse Talk show empty states. Upgrade
  migration purges old example staff + their tasks; a converted/logged-in
  slot is kept. First real account after the purge gets Slot 1.
- **Muse Talk relay:** instruction → per-employee prepared tasks → relay
  queue (Copy task / Open slot / Mark sent / Paste report) → reports in
  the group chat → final report. Starts empty.
- **Broadcast:** same relay queue for all selected slots.
- **Assign Task:** prepared relay task for that employee's slot.
- **GoMuse Office:** clean staff overview list (avatar initial, name,
  role, slot, login status, latest task/status); tap staff → open slot.
- **Monitor:** real counts — linked accounts (logged-in / real slots),
  warm tabs (slots opened this session), total slot opens, real 7-day
  opens chart, All Slots Progress with login state, reports and tasks.
- **Agent Talk:** simulated multi-model room as before; API-key fields in
  Manage are disabled placeholders (real provider APIs are next).
- **Sessions / Settings / Features:** room list, theme, slot summary,
  about/boundary, reset app data (login sessions are kept; clear per slot).
- **Crash safety:** exceptions written to storage, shown next launch
  (including from slot processes). No foreground service.
- **Permissions:** INTERNET (Muse login WebViews + update check) and
  REQUEST_INSTALL_PACKAGES (in-app updater install) only.

## In-app updates (GitHub)

GoMuse checks `arybishal/GoMuse` latest GitHub release **on every app
open** (background, silent if offline or no release yet). If a newer
version with an APK asset exists, an update card shows the feature list
from the release notes with **Update gara** / **Pachi** buttons. Update
downloads the APK in-app with progress and opens the Android installer
(unknown-sources permission is requested via Settings if needed; Android
enforces same package + signing key). Settings → **App Update** shows the
current version, last-checked time and a manual **Check for update**
button. Only GitHub-hosted release assets of `arybishal/GoMuse` are
accepted as download URLs.

**One-time setup (Bishal):** create the public GitHub repo **GoMuse**
(`arybishal/GoMuse`) and select it in the Muse GitHub App installation.
Then the code is pushed and releases are published from here; the updater
in already-installed apps starts working from the first published release.

**Publishing a future release:** bump versionName/versionCode, build
`GoMuse-vX.Y.Z.apk`, create a GitHub release tagged `vX.Y.Z`, attach the
APK as a release asset, and write the feature bullets in the release
notes (see `RELEASE_NOTES_v0.3.0.md` for the format). Installed apps pick
it up on next open.

## Build

Pure native Kotlin Views/Canvas, zero dependencies, zero native libraries
— same APK runs on x86_64 LDPlayer (Android 9) and arm64 phones.
Package `app.himuse.office` (internal name kept from the original HiMuse
build so updates install over it and preserve login slots/data — users
only ever see **GoMuse**), versionName 0.3.4, versionCode 7,
minSdk 28, targetSdk 35. Installs over v0.3.2 (same signing key), keeping
real employees/tasks/theme/login sessions; old example/demo data is purged
automatically on first launch.

```sh
python3 build.py   # smoke APK first, then ~/workspace/GoMuse-v0.4.1.apk
```

Manual pipeline (no Gradle): aapt2 → kotlinc → javac (R.java) → d8 →
zipalign → apksigner, reusing `~/workspace/tools` (JDK 17, kotlinc) and
`~/workspace/android-sdk` (build-tools 35). Signing keystore and
`key.properties` live in `keys/` (chmod 600), outside any source archive;
passwords pass via environment variables only and are never printed.
**Back up `keys/` — losing it blocks same-key updates.**

Source: `app/src/main/kotlin/app/himuse/office/` (`MainActivity.kt`,
`SlotActivity.kt`, `FullScreen.kt`, `UpdateChecker.kt`, `ApkProvider.kt`). Plan: `PLAN.md`. Master prompt:
`PROMPT.md`. Approved mockups: `mockups/himuse-reference-mockups.png`.

## Known limits

- Login inside WebView is **not device-verified yet** — muse.ai may
  behave differently in WebView (auth redirects, bot checks). If login is
  blocked, the slot screen offers retry and open-in-browser (browser
  session does not save into the slot). Bishal's LDPlayer test decides.
- "Logged in" status is user-confirmed ("Login bhayo" button); GoMuse
  does not inspect the page to detect login (by design).
- Chat history is in-memory per session; employees, tasks, reports,
  login status, theme and WebView sessions persist.
- Polling/Approval/Skill/Statistik tabs, Social tab, search and office
  events are labelled placeholders.

## Next

- v0.3: Agent Talk with real provider APIs (bring-your-own-key, encrypted
  on device).
- Later: polling/skills/statistics depth.
- Before any public release: name/branding/artwork rights check (the
  reference design appears to be an existing app).

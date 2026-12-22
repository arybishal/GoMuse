# GoMuse — Complete Master Prompt to Create the App

Copy everything below the line and give it to any coding agent / AI builder,
together with the reference screenshots and the approved mockup board
(`mockups/himuse-reference-mockups.png`).

---

You are a senior Android developer and product designer. Build a complete,
working Android application called **GoMuse** exactly as specified below.
Do not ask clarifying questions. Make sensible decisions, build the app,
test the build, and deliver a signed installable APK plus the full source
code and a README.

## 1. Product concept

GoMuse is a central hub / virtual AI office for the user's Muse accounts.
The user can add multiple Muse accounts and turn them into their own AI
employees. Within GoMuse, the Muse accounts interact with one another
through group chats. The user gives instructions, assigns tasks, and lets
them collaborate, each taking responsibility for its part. When work is
completed, they report results directly to the user in the group chat.

GoMuse also features AI chat with various AI models (Muse, Gemini,
ChatGPT, Claude and others) that connect and interact with one another in a
single group chat. The concept is the same: the user gives instructions and
assigns tasks, each AI takes responsibility for its part, and they report
results in the group chat.

In short: GoMuse brings multiple AI assistants together in one workspace,
making workflow flexible and efficient without constantly switching
between applications.

Tagline: **One workspace. Multiple AI assistants. Collaborative work.**

## 2. Reference design — follow it exactly

The attached reference screenshots and mockup board are the design source of
truth. Reproduce the same layout, colours, cards, typography feel, labels
and navigation. Do not redesign it into a generic chatbot UI.

Design system:
- Dark theme: deep plum/burgundy gradient background (dark maroon at top to
  dark purple-plum at bottom), cream/white text, translucent plum cards,
  pink accent (#EC5FA8 family), orange Pixel Office card.
- Light theme: pale mint background, white cards, dark text, teal accent,
  same orange Pixel Office card.
- Serif display font for big titles (GoMuse, Pixel Office, Monitor, Muse
  Accounts); clean sans-serif for body text.
- Large rounded corners everywhere (cards ~28–34dp radius, pill buttons).
- Bottom navigation bar: floating rounded bar with Accounts, Office,
  Monitor (raised pink circular centre button), Sessions, Settings.
  Active tab is bold with a pink dot under the label.

## 3. Screens (all required)

### 3.1 Home / Accounts (dark and light)
- Top row: menu button (left), notification/heart button (right).
- Title "GoMuse" in large serif, pink underline bar, subtitle
  "YOUR VIRTUAL AI OFFICE", app logo mark at top right.
- Four quick-action pills in a 2×2 grid: Broadcast, Muse Talk, Agent Talk,
  Features — each with a small circular icon.
- Orange gradient "Pixel Office" card: title, "4 AI staff ready to work",
  "Open Office" pill button, logo artwork on the right. Tapping opens the
  Pixel Office screen.
- "Muse Accounts" section title with a "4 cards" pill on the right.
- Tabs: Muse (selected, pink underline), Social, Agent AI; search icon.
- Employee cards: circular avatar, name (user-added accounts only; empty state when none),
  "● Last active 08.58" style status line, overflow (···) button.
- Add-employee button that opens the Add Muse Account flow (section 4.1).
- Bottom navigation as described above.

### 3.2 Pixel Office
- Title "Pixel Office", pink underline, subtitle "YOUR VIRTUAL AI OFFICE —
  TAP A WORKER TO OPEN".
- A pixel-art office floor plan inside a rounded frame: boss office, work
  area with desks/computers, meeting room with round table, kitchen, lounge,
  hallway. Named pixel workers (one per added account
  employees) stand/move in the office with name labels; speech bubbles show
  each worker's latest task/report status (e.g. "Discussion: No report").
- Workers animate: typing at desks, walking the hallway to meeting room,
  kitchen, lounge or boss office depending on status (idle, working,
  meeting, done). Tapping a worker opens that employee's detail/status.
  Long-press a worker to rename them; the slot name changes too and is saved.
- Description text under the floor plan explaining the office, exactly in
  the reference spirit: speech bubbles show the task/status from each
  slot's latest report, not real-time monitoring; staff count follows the
  Muse slots.
- "Office window weather: Bright morning" line (changes by time of day).
- Button: "Office: meetings, photo, sound, seasonal".
- Bottom navigation with Office active.

### 3.3 Muse Talk (Muse accounts group chat)
- Yellow header bar: back arrow, "Muse Talk" bold title, "v2.14.0" small
  version text, overflow button.
- Tabs row: Chat (selected, yellow pill), Polling, Approval, Skill,
  Statistik.
- Group chat messages from the Muse employees with yellow initial avatars,
  name, message bubble (white, rounded), time, and reaction / reply / copy
  actions.
- Composer at the bottom: "Tulis pesan ke Muse Talk…" placeholder (keep the
  reference wording; UI language setting can change it later) and a yellow
  circular send button.
- Behaviour (section 4.2): the user sends an instruction/task; employees
  reply to each other in turns according to their responsibilities,
  collaborate, and the leader employee posts a final report in the chat.

### 3.4 Agent Talk (multi-model AI group chat)
- Dark plum screen. Header: back arrow, "Agent Talk" title with pink
  underline, "Guide" and "Manage" pill buttons.
- Room bar: member avatar dots, "4 · Discussion · 1 round" — tapping opens
  room settings: language, members, mode (Discussion / Task Team / Debate /
  Review), rounds.
- Welcome bubble: "Welcome to Agent Talk. Muse, Gemini, ChatGPT, and
  Claude are gathered in this room, and you are the leader. Tap the room
  bar for language, members, mode, and rounds, enter each member's API key
  via Manage, then write your first task."
- Messages from each model with coloured initial avatars and white bubbles.
- Composer: status line "1/4 ready · =1 turn · ≈0.0k tok · est. $0.0000",
  "Write a task…" input, orange/pink "Send" button.
- Behaviour (section 4.3): one user instruction is divided by
  responsibility; each model does its part, reports in the chat, and the
  leader posts the final combined report. Show turn order, token estimate
  and cost estimate; provide a Stop button during a run.

### 3.5 Monitor
- Title "Monitor", pink underline, subtitle "ACCOUNTS LINKED ON THIS
  DEVICE".
- "Session Summary" card with "22 sessions this week" pill and four stat
  boxes: Profiles "4 Accounts", Session data "4/4", Warm Tabs "0 Warm",
  Total Opens "22×" (values update from real local usage).
- "7-Day Session Activity" card with a bar chart for Wed–Tue.
- "REPORT MONITOR — PROGRESS" card: "All Slots Progress" — each slot's
  latest report, with copy action; tapping returns to the room to continue.
- Bottom navigation with Monitor active (raised centre button).

### 3.6 Broadcast
- Composer to write one instruction, select which employees/models receive
  it, send, watch replies arrive, and see one collected report.

### 3.7 Sessions
- List of past rooms/broadcasts with title, members, last message and time;
  tap to resume; search and archive.

### 3.8 Settings
- Theme: Dark / Light / System (persisted).
- Language, notifications, approval settings, API keys management,
  privacy, backup/export, about/version.

### 3.9 Employee detail
- Avatar, name, type (Muse slot / Agent AI / Social), role, responsibility,
  skills, standing instructions, status, last active, recent tasks and
  reports, Assign Task button, rename, pause, remove.

## 4. Core features (all must work, not just screens)

### 4.1 Add multiple Muse accounts as AI employees
- "Add Muse Account" flow: name, role (e.g. Manager, Researcher, Writer,
  Coder, Designer, Reviewer), responsibility description, skills, standing
  instructions, avatar colour/style.
- Saved locally and persisted across restarts. The new employee immediately
  appears in Accounts cards, Muse Talk members, Pixel Office workers and
  Monitor slots. Edit and remove must work.
- Core implementation: each Muse account slot runs in its own Android
  process (:slot1..:slot10, max 10 slots) and calls
  WebView.setDataDirectorySuffix("slotN") before any WebView is created,
  so every account has separate cookies/storage and stays logged in
  simultaneously. "Add Muse Account" creates the slot and immediately
  opens https://muse.ai so the user logs in himself. NO demo data:
  never seed example staff, sample chat messages or fake stats; fresh
  install starts empty with empty states and a prominent
  "＋ Add Muse Account" button; the Add form shows numbered steps
  (1 name/role, 2 Add + Login, 3 login on Muse's page, 4 Mark logged in).
  Upgrades purge old example/demo data but keep real logged-in slots.
- In-app GitHub updater: on every app open, background-check
  https://api.github.com/repos/arybishal/GoMuse/releases/latest (silent
  fail offline/no release); if the tag is newer and has an .apk asset,
  show an update card (feature list from release notes, "Update gara" /
  "Pachi"), download in-app with progress, install via an own minimal
  ContentProvider + REQUEST_INSTALL_PACKAGES, guiding the user through
  unknown-sources permission. Settings has an App Update section
  (version, manual check, last checked). Only accept GitHub-hosted
  release-asset URLs from that repo.
  Slot screen: employee/role header, back, reload,
  "Mark logged in" confirm, open-in-browser fallback, per-slot
  logout/clear-session, progress, error page with retry, OAuth popups,
  file chooser. Login status per slot (Not logged in / Login page opened
  / Logged in user-confirmed + last opened) shows on cards and Monitor.
- Safety boundary: NEVER capture/store/log/transmit passwords or OTPs,
  never read page content, never inject JavaScript, never scrape replies,
  never send messages automatically — Muse's terms prohibit automated
  data collection and automation risks the user's accounts. Muse Talk /
  Broadcast / Assign Task therefore use a manual-send relay queue:
  prepared task per employee -> Copy task -> Open slot -> user pastes and
  sends himself -> Paste report back -> final report in group chat.
  Muse employees never get simulated replies; only Agent Talk model
  replies are simulated, clearly labelled, until API keys connect.
- Multi-process data safety: main process is the only writer of
  employees/tasks; slot processes report status via atomic files.

### 4.2 Muse Talk collaboration engine
- User instruction → leader employee acknowledges and divides the task by
  each member's responsibility → members reply to each other in turns
  (visible typing/status) → members report their parts → leader posts a
  final report message. Support @mentioning one employee, approval gates
  before "external" actions, polling tab (create a poll, employees vote),
  skill tab (per-employee skills), statistics tab (messages/tasks per
  employee).

### 4.3 Agent Talk multi-model engine
- Members: Muse, Gemini, ChatGPT, Claude (extensible provider list).
- Manage screen: per-member provider, model name and API key fields.
  Keys are encrypted on-device (Android Keystore), never logged, never
  sent anywhere except that provider's official API.
- If no API key is set, the member runs in clearly-labelled simulated mode
  so the full workflow still works offline.
- Orchestration: mode (Discussion / Task Team / Debate / Review), rounds,
  turn order, leader summary, token/cost estimation, budget limit, stop
  button, visible error handling with retry.

### 4.4 Task assignment
- Assign a task to a specific employee or model: title + instruction.
- Status lifecycle: Assigned → Working → Waiting approval → Done/Failed.
- Result/report is saved, shown in the room, in Monitor "All Slots
  Progress", and in the employee's Pixel Office speech bubble.

### 4.5 Broadcast
- One instruction to selected employees/models; replies collected into a
  single report the user can copy/share.

### 4.6 Persistence
- Employees, rooms, messages, tasks, reports, sessions, theme and settings
  survive app restart (local database). Export/share a report as text.

## 5. Technical requirements

- Native Android: Kotlin. Jetpack Compose preferred; plain Views + Canvas
  acceptable if the build environment lacks Compose. No Flutter.
- Package name: `app.himuse.office`. Version 0.1.0 (versionCode 1) for the
  first prototype.
- minSdk 28 (Android 9) so it runs on LDPlayer x86_64 and arm64 phones.
  No native libraries unless all ABIs (arm64-v8a, x86_64) are included.
- No unnecessary permissions. Internet permission only when real API calls
  are enabled; the offline prototype must work with zero permissions.
- Architecture: MVVM, repository layer, Room (or SQLite) + DataStore/
  SharedPreferences, coroutines/Flow, a provider interface for AI models
  (`AgentProvider`) with a `SimulatedProvider` default.
- Pixel Office rendered with Canvas/Compose drawing and original pixel
  sprites; status-driven animation state machine (idle, typing, walking,
  meeting, done). No always-on foreground service; animations pause when
  the screen is not visible.
- Crash safety: uncaught-exception handler writes the crash report to
  storage and shows it on next launch. Fail loudly with visible errors;
  never silently fake success.
- Signing: sign the APK with a release keystore; keep the keystore and
  passwords out of logs and out of the source archive; tell the user to
  back them up. Deliver the APK named `GoMuse-v0.1.0.apk`.
- App icon: dark rounded square with a glowing blue/purple/pink swirl mark
  matching the reference logo feel.

## 6. Build order

1. Project skeleton, theme (dark plum + light mint), bottom navigation.
2. Home/Accounts with employee cards and tabs; Add/Edit/Remove employee
   with persistence.
3. Per-slot isolated Muse login sessions (separate processes +
   WebView data-directory suffix), slot screen, empty states (no demo data).
4. Muse Talk manual-send relay queue + final report.
5. Agent Talk room + Manage (API keys, simulated fallback) + orchestration.
6. Pixel Office floor plan, workers, speech bubbles, tap/long-press.
7. Monitor real linked/session/warm counts + activity chart + slot
   reports; Broadcast relay; Sessions;
   Settings (theme persisted).
8. Polish against the reference mockup screen by screen: spacing, colours,
   card radius, typography, bottom nav. Compare screenshots side by side.
9. Build, sign, verify the APK (package, version, minSdk, signature, dex
   contains main activity, no missing native libs), and deliver.

## 7. Acceptance checklist (verify every item before delivering)

- [ ] App installs and opens on Android 9 (LDPlayer x86_64) and a modern
      arm64 phone; no crash on launch.
- [ ] Home matches the reference in dark and light themes.
- [ ] User can add a new Muse employee; it appears in Accounts, Muse
      Talk, Pixel Office and Monitor, and survives an app restart.
- [ ] In Muse Talk, one instruction produces multi-employee discussion,
      divided responsibilities and a leader final report.
- [ ] Assigning a task to one employee updates status and produces a
      report visible in Monitor and the Pixel Office speech bubble.
- [ ] In Agent Talk, one instruction is split across Muse, Gemini,
      ChatGPT and Claude; each reports its part; leader final report
      appears; token/cost estimate and Stop work.
- [ ] Broadcast collects replies into one report.
- [ ] Pixel Office workers are named, animated, tappable, renameable.
- [ ] Monitor numbers reflect local usage; 7-day chart renders.
- [ ] Theme choice persists; Sessions resume correctly.
- [ ] Simulated vs real connections are labelled honestly; no passwords
      requested or stored; API keys encrypted and never logged.
- [ ] APK is signed, named `GoMuse-v0.1.0.apk`, and its package/version/
      minSdk/signature are verified from the APK itself.
- [ ] README explains: what works, what is simulated, how to add real API
      keys, how to build, and what is planned next (real API models, then
      official Muse account access if/when available).

## 8. Future phases (design for them, do not fake them)

- v0.2: Multi-login Muse account slots (isolated WebView sessions,
  manual-send relay) — shipped, awaiting device login test.
- v0.3: Real Agent Talk via official provider APIs with user API keys.
- v0.4: Richer Pixel Office life (meetings, seasonal/weather, sounds off
  by default), polling/skills/statistics depth, scheduled tasks.
- v1.0: Play Store release after branding/rights check, privacy policy and
  data-safety declarations.

Build it now. Deliver the APK, the source code, and a short report stating
what was verified, what is simulated, and the exact test steps for the user.

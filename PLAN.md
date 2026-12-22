# GoMuse — Android Plan

Status: mockup approved by Bishal 22 Dec 2026. Core concept (corrected by
Bishal): multiple REAL Muse accounts logging in inside GoMuse, each account
one employee slot with its own session. v0.2.0 implemented multi-login
slots; v0.3.0 removes ALL demo data (no example staff, no sample messages,
no fake stats — fresh install starts empty, upgrade purges old example
staff/tasks, real slots preserved) and makes ＋ Add Muse Account prominent
with numbered step hints on the form, and adds a GitHub in-app updater
(arybishal/GoMuse latest release checked on every app open; repo creation
+ first release still pending Bishal). Static-verified, not phone-verified.
See README.md for what actually shipped and how to add an account.
Date: 22 December 2026

## 1. Product idea

GoMuse is a virtual AI office for Android. The user is the boss/leader. Multiple
Muse accounts and other AI models become named AI employees in one workspace.
The user gives one instruction, assigns responsibilities, watches the team
discuss and work in group rooms, approves important steps, and receives a
final report — without switching between many apps.

Tagline: **One workspace. Multiple AI assistants. Collaborative work.**

## 2. Reference design direction

From the reference screenshots Bishal supplied:

- "Your Virtual AI Office" home with Broadcast / Muse Talk / Agent Talk /
  Features quick actions.
- Employee/account cards grouped by Muse / Social / Agent AI tabs, with
  avatar, name, last-active time and overflow menu.
- A Pixel Office floor plan: named pixel workers in work, meeting, kitchen,
  lounge and boss-office areas; speech bubbles show each worker's latest
  task/report status; tapping a worker opens that employee.
- Muse Talk: a group room where Muse account slots talk to each other, with
  Chat / Polling / Approval / Skill / Statistics sections.
- Agent Talk: a group room where API models (Muse, Gemini, ChatGPT, Claude)
  collaborate; members, language, mode and rounds are configurable; the user
  is the leader; task input shows readiness, turns, tokens and estimated cost.
- Monitor: linked accounts on this device, session summary, 7-day activity,
  and per-slot progress reports.
- Bottom navigation: Accounts / Office / Monitor / Sessions / Settings, with
  a raised centre action button.
- Dark plum theme and light mint theme.

Bishal explicitly asked for the mockup to be the same/exact as his reference,
so the mockup board reproduces the reference layout, colours, screens and
labels as closely as possible. Before any public/Play Store release, the
name, branding and artwork still need a rights check, because the reference
appears to be an existing app (Muse Talk v2.14.0).

## 3. Core user loop

1. Add employees (Muse slots and/or API-model agents) and give each a name,
   avatar, role and skills.
2. Open a room (Muse Talk or Agent Talk) or send a Broadcast.
3. Write one task. Choose mode: Discussion, Task Team, Debate, Review or
   Broadcast; choose rounds and who leads.
4. Employees discuss, divide responsibilities and work in turns.
5. Approval gates pause the team before costly or external actions.
6. Monitor and Pixel Office show who is working, idle, waiting or done.
7. The leader employee posts a final report; the user can copy, share or
   continue the task.

## 4. Screens

Bottom navigation (always visible on main screens):

- **Accounts** — home. Header, quick actions (Broadcast, Muse Talk,
  Agent Talk, Features), Pixel Office entry card, employee tabs
  (Muse / Social / Agent AI), employee cards, add-employee button.
- **Office** — Pixel Office floor plan, worker speech bubbles, office events
  (meetings, photo, sound, seasonal), tap worker to open employee.
- **Monitor** — session summary, linked accounts, 7-day activity chart,
  per-slot progress reports, token/cost totals.
- **Sessions** — past rooms and broadcasts, resume, search, archive.
- **Settings** — theme (dark/light/system), language, API keys, approvals,
  notifications, privacy, backup/export.

Room screens:

- **Muse Talk room** — Muse slots group chat; Chat / Polling / Approval /
  Skill / Statistics tabs; reactions, reply, copy.
- **Agent Talk room** — API-model group chat; member bar, mode, rounds,
  language; task composer with readiness/turn/token/cost estimate; Stop.
- **Broadcast composer** — one instruction to selected employees, collect
  replies into one report.
- **Employee detail** — role, skills, instructions, status, recent reports,
  rename, pause/remove.
- **Add employee** — Muse slot, API agent (provider + model + key), or
  social account placeholder.
- **Approval sheet** — what the team wants to do, cost/risk, Approve / Edit /
  Reject.

## 5. MVP phases

### v0.1 — Working prototype (SHIPPED as v0.1.0, 22 Dec 2026)
- Pure native Kotlin Views/Canvas (zero dependencies, zero native libs —
  the proven LDPlayer pipeline), single Activity, 5-tab navigation.
  Package app.himuse.office, minSdk 28, no permissions, no network.
- Exact reference design: Home dark plum + light mint (persisted toggle),
  Pixel Office, Monitor, yellow Muse Talk, Agent Talk, Broadcast,
  Sessions, Settings, Features.
- Working flows, not just screens: Add/Edit/Remove Muse Account employees
  (name, role, skill, colour; persisted across restarts; appear in
  Accounts, Muse Talk, Pixel Office, Monitor); Muse Talk group
  collaboration in turns with leader final report; per-employee task
  assignment (Assigned → Working → Done) with report in Monitor and
  Pixel Office bubble; Agent Talk model collaboration with final report;
  Broadcast with collected report.
- Honesty boundary (v0.1, superseded by v0.2): v0.1 slots were simulated
  and missed the core concept; Bishal corrected this — see v0.2 above.
- Local storage only (SharedPreferences JSON). Crash report shown on
  next launch.

### v0.2 — Multi-login Muse account slots (SHIPPED, awaiting device test)
- Core concept fix: multiple real Muse accounts log in inside GoMuse.
  Each slot (1-10) runs in its own Android process (:slot1..:slot10) and
  calls WebView.setDataDirectorySuffix("slotN") before any WebView exists,
  giving every account separate cookies/storage/login session. Sessions
  persist across restarts; accounts stay logged in simultaneously.
  (AndroidX WebKit ProfileStore rejected: extra AAR in the manual pipeline
  + device WebView version dependency.)
- Add Muse Account -> creates slot -> opens https://muse.ai login in
  that slot. No demo/example staff is seeded. Slot screen: back/reload, "Login bhayo" confirm, browser
  fallback, per-slot logout/clear, progress + error/retry, OAuth popups,
  file chooser.
- Manual-send relay (account safety): Muse Talk / Broadcast / Assign Task
  divide the instruction by responsibility and prepare a task message per
  employee; user copies, opens the slot, pastes/sends himself, pastes the
  report back. Prepared -> Sent -> Report received -> Done; final report
  in the group chat. NO password capture, NO page reading/JS injection,
  NO scraping, NO automated sending (Muse terms prohibit automated data
  collection; automation risks the accounts).
- Monitor shows real linked/session/warm-tab counts and a real 7-day
  opens chart. INTERNET permission added; no other permissions.
- Main process is the only writer of employees/tasks; slot processes
  report login status via atomic status files.

### v0.3 — Agent Talk with real API models
- Bring-your-own-key providers through official APIs only (for example
  OpenAI, Gemini, Claude, Meta Model API, OpenRouter).
- Keys encrypted on-device with Android Keystore; never sent anywhere except
  the chosen provider.
- Orchestrator: turn order, rounds, leader summary, token/cost budget,
  stop button, approval gates, retry with visible errors.
- Rooms, messages, tasks and reports saved locally; export/share report.

### v0.4 — Office life
- Workers walk between desks, meeting room, kitchen and lounge based on
  status; meetings when a room starts; seasonal/weather touches; office
  sounds (off by default); rename workers by long-press.
- Polling, skills per employee, statistics, broadcast reports.

### v1.0 — Release
- Play Store listing, privacy policy, data-safety declarations, crash
  reporting, backup/restore, onboarding, free tier + optional license for
  more slots (only after store policy and branding checks).

## 6. Technical plan

- Language/UI: Kotlin, Jetpack Compose, Material 3 with custom theme.
- Min Android: 9 (API 28) so LDPlayer testing works; target latest stable.
- Architecture: MVVM, repository layer, Room database, DataStore settings,
  coroutines/Flow, WorkManager for scheduled checks (no always-on service).
- Networking (v0.2+): Retrofit/OkHttp or Ktor client, per-provider adapters
  behind one `AgentProvider` interface.
- Security: API keys in EncryptedSharedPreferences/Keystore; no keys in
  logs; clear-key and export warnings; approval before external actions.
- Pixel Office: Compose Canvas with original sprite art; status-driven
  animation state machine (idle, typing, walking, meeting, done).

## 7. Data model (first version)

- Employee: id, name, avatar, type (Muse slot / API agent / social), role,
  skills, instructions, status, lastActive.
- Room: id, title, type (Muse Talk / Agent Talk / Broadcast), mode, rounds,
  leaderId, memberIds, createdAt.
- Message: id, roomId, senderId, text, kind (chat/task/report/approval),
  tokens, cost, createdAt.
- Task: id, roomId, title, assigneeId, state, result.
- Report: id, employeeId, summary, createdAt.
- SessionStat: date, opens, messages, tokens, cost.

## 8. Risks and honest limits

- **WebView login behaviour is unverified** until Bishal tests on LDPlayer:
  muse.ai may block or challenge WebView logins. Fallbacks: retry,
  open-in-browser (session does not save into the slot). Automated
  sending/scraping stays out — Muse terms prohibit automated data
  collection and it would risk Bishal's accounts; relay is manual-send.
- **Branding:** "GoMuse" / "Muse" names and any reference artwork must not be
  copied; final name needs a trademark/store check before release.
- **Cost:** multi-agent rooms can burn tokens fast; budgets, round limits
  and cost estimates are core features, not extras.
- **Background work:** Android limits background execution; long tasks need
  visible progress and user-started sessions, not silent always-on agents.

## 9. Approval needed before building

1. Mockup look: exact reference style — dark plum + light mint home, Pixel
   Office, Monitor, Agent Talk, yellow Muse Talk, bottom nav. Mockup board:
   mockups/himuse-reference-mockups.png
2. v0.2 multi-login slots: approved and built; Bishal's LDPlayer login
   test decides (two accounts, switch slots, both stay logged in).
3. Employee names/roles come only from accounts Bishal adds; no demo data.
4. App renamed GoMuse by Bishal 22 Dec 2026 (repo arybishal/GoMuse);
   package stays app.himuse.office internally for update compatibility.
   Final branding check before public release.

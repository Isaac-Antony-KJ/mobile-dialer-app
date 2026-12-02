# Queue Dialer

A focused Android calling tool built for high-volume outreach — import a contact list, queue it up, and work through each number while logging real-time outcomes.

**Platform:** Android (Java) · **Min SDK:** 26 · **Target SDK:** 35 · **Build:** AGP 8.5.0

---

## Overview

Queue Dialer turns any spreadsheet or address book into a structured calling campaign. Load contacts once, save recurring groups for quick recall, and get detailed session reports after every batch. Designed with a Signal-inspired Material You palette and typography system for a clean, distraction-free interface.

---

## Architecture

```
app/src/main/java/com/example/dialer/
├── MainActivity.java        — App shell & navigation controller
├── ContactPicker.java       — System contacts browser
├── SpreadsheetParser.java   — XLSX / XLS / CSV importer
├── QueueAdapter.java        — Queue list renderer
├── GroupStore.java          — Saved group persistence
├── HistoryStore.java        — Session history persistence
└── SessionStore.java        — Live session state (queue + report)
```

---

## Features

### 📤 Upload Tab

Three ways to populate your queue:

- **Import from Contacts** — pull directly from the device address book
- **Upload Spreadsheet** — drop an `.xlsx`, `.xls`, or `.csv` file (Column A = Name, Column B = Phone)
- **Manual Entry** — add individual name/number pairs

### 🔢 Queue Tab

View and manage the full calling list before going live:

- Reorder, remove, or add entries inline
- Clear the entire queue with confirmation
- Save the current queue as a named **Group** for one-tap recall later

### 📞 Active Call Tab

The core calling workflow:

- **Auto-dial** — call the next queued contact automatically
- **Manual dial** — tap to place a call yourself
- **Redial** — retry if the line didn't connect
- Log outcome for each contact:
  - ✓ Answered
  - ✕ No answer
  - ◐ Voicemail
  - ↻ Callback scheduled
- Add free-text notes per contact (objections, context, follow-up time)
- Undo last action
- Timer tracks total session duration

### 👥 Groups Tab

Reuse calling lists across campaigns:

- **Save** the current queue as a named group
- **Load** any saved group to rebuild the queue instantly
- **Delete** groups no longer needed
- Long-press to delete; single-tap to load

### 📜 History Tab

Review past sessions with full stats:

- Total contacts dialed, logged count, answer rate
- Per-session breakdown of outcomes
- Tap any session to edit notes or outcomes, or **recall** it back into the queue
- Export reports as `.txt` or `.csv`, or copy to clipboard
- Option to hide sensitive outcome data at a glance

---

## Design System

The UI follows a custom Signal-inspired theme (`Theme.QueueDialer`) built on Material Components:

| Token | Light Value | Purpose |
|---|---|---|
| `colorPrimary` | `#4F46E5` | Primary actions, highlights |
| `colorSecondary` | `#0D9488` | Secondary emphasis |
| `colorTertiary` | `#7C3AED` | Accent actions |
| `colorSurface` | `#FFFFFF` | Card backgrounds |
| `colorBackground` | `#F5F7FB` | App background |
| `colorOnSurfaceVariant` | `#475569` | Body/label text |

Typography uses a self-contained `TextAppearance.Signal.*` family (Display → Headline → Title → Body → Label scale) with Inter-style sans-serif fallbacks and tuned letter-spacing.

Full dark mode is supported via `Theme.MaterialComponents.DayNight.NoActionBar`.

---

## Screenshots

| Import | Queue | Active Call | Groups | History |
|---|---|---|---|---|
| ![Import](screenshots/05_upload_screen.png) | ![Queue](screenshots/03_queue_screen.png) | ![Active](screenshots/06_active_call_screen.png) | ![Groups](screenshots/04_history_screen.png) | ![History](screenshots/04_history_screen.png) |

---

## Building

```bash
cd android
./gradlew assembleDebug
```

The debug APK installs to `com.example.dialer.debug`. Required permissions are granted at runtime: `READ_CONTACTS` and `CALL_PHONE`.

---

## License

MIT

---

## Design System

See [THEMES.md](THEMES.md) for the full design system documentation — colour tokens (light + dark), typography scale, spacing/radius/elevation grids, component styles, iconography, and shape appearances.

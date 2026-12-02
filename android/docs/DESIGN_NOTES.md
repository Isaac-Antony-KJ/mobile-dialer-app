# DESIGN NOTES — Signal Theme Redesign

## Project Root
C:\Users\isaac\Downloads\mobile-dialer-app-main\android

## Screens Discovered (from layouts + Java)

| Screen | Layout | Description |
|--------|--------|-------------|
| **Main Activity** | `activity_main.xml` | Single Activity with BottomNavigationView (5 tabs) + FragmentContainerView |
| **Upload (Contacts)** | `fragment_upload.xml` | Import card (phone/Excel), search field, master list with checkboxes, selection bar |
| **Call (Active)** | `fragment_active_call.xml` | Hero card (avatar, name, phone, status badge, timer pill, pulse ring), 5 outcome buttons, notes field, redial FAB, undo bar |
| **Queue** | `fragment_queue.xml` | Progress chips header, queue list (avatar, name, phone, outcome dot, more_vert), empty state |
| **Groups** | `fragment_groups.xml` | Saved groups grid, create group dialog, empty state |
| **History** | `fragment_history.xml` | Session list with date, duration, outcome counts, empty state |
| **Report** | `fragment_report.xml` | 2×3 stat grid (big number + label + outcome colour), Copy/Share/Save actions |
| **Search** | `fragment_search.xml` | Search contacts across all groups |
| **Dialogs/Bottom Sheets** | Various | Outcome picker, group create, import picker, biometric prompt |

## Icon Inventory (from grep `R.drawable.ic_` / `@drawable/ic_`)

| Icon File | Used In | Semantic Purpose | Notes |
|-----------|---------|------------------|-------|
| `ic_add.xml` | fragment_groups, fragment_queue, fragment_upload | Add / Create | |
| `ic_callback.xml` | fragment_active_call | Callback outcome | |
| `ic_check.xml` | fragment_active_call | Answered outcome / check | |
| `ic_chevron_right.xml` | fragment_active_call, fragment_queue, fragment_upload | Navigate forward | |
| `ic_clear.xml` | queue_menu | Clear queue | |
| `ic_close.xml` | fragment_active_call | Close / Dismiss | Duplicate of ic_clear? |
| `ic_expand_more.xml` | fragment_active_call | Expand notes | |
| `ic_groups.xml` | bottom_nav | Groups tab | |
| `ic_groups_bg.xml` | fragment_active_call, fragment_queue | Groups icon background | Circle bg |
| `ic_history.xml` | bottom_nav | History tab | |
| `ic_history_bg.xml` | fragment_history | History icon background | Circle bg |
| `ic_keyboard.xml` | fragment_upload | Keypad / Manual entry | |
| `ic_launcher_background.xml` | mipmap-anydpi-v26/ic_launcher*.xml | App icon background | Solid #1A1612 |
| `ic_launcher_foreground.xml` | mipmap-anydpi-v26/ic_launcher*.xml | App icon glyph | Leaf/ring, tint #E8A87C |
| `ic_more_vert.xml` | fragment_active_call, item_queue | Overflow menu | |
| `ic_notes_bg.xml` | fragment_active_call, item_queue | Notes icon background | Circle bg |
| `ic_outcome_bg.xml` | fragment_active_call | Outcome button background | Circle bg |
| `ic_person_placeholder.xml` | fragment_active_call (2x) | Contact avatar placeholder | |
| `ic_phone.xml` | bottom_nav, fragment_queue | Call tab / Dial | |
| `ic_phone_bg.xml` | fragment_upload | Phone icon background | Circle bg |
| `ic_queue.xml` | bottom_nav | Queue tab | |
| `ic_queue_bg.xml` | fragment_active_call, fragment_queue | Queue icon background | Circle bg |
| `ic_redial.xml` | fragment_active_call | Redial FAB | |
| `ic_save.xml` | queue_menu | Save/Export queue | |
| `ic_save_bg.xml` | fragment_groups | Save icon background | Circle bg |
| `ic_skip.xml` | fragment_active_call | Skip outcome | |
| `ic_tab_call.xml` | (unused?) | Call tab alt | |
| `ic_tab_chats.xml` | (unused?) | Chats tab alt | |
| `ic_tab_groups.xml` | (unused?) | Groups tab alt | |
| `ic_tab_history.xml` | (unused?) | History tab alt | |
| `ic_tab_queue.xml` | (unused?) | Queue tab alt | |
| `ic_undo.xml` | fragment_active_call | Undo last outcome | |
| `ic_upload_bg.xml` | fragment_upload | Upload icon background | Circle bg |
| `ic_voicemail.xml` | fragment_active_call | Voicemail outcome | |

### Duplicate/Unused Icons to Remove
- `ic_tab_call.xml`, `ic_tab_chats.xml`, `ic_tab_groups.xml`, `ic_tab_history.xml`, `ic_tab_queue.xml` — unused (bottom_nav uses ic_phone, ic_queue, ic_groups, ic_history directly)
- `ic_clear.xml` vs `ic_close.xml` — likely duplicates, keep one

## Required Glyphs (from PROMPT_1_DESIGN §5c)

| Glyph | Purpose | Status |
|-------|---------|--------|
| contacts | Upload tab | Need |
| call (handset) | Call tab / Dial | ic_phone exists |
| call_end | End call | Need |
| queue | Queue tab | ic_queue exists |
| groups | Groups tab | ic_groups exists |
| history | History tab | ic_history exists |
| add | Add contact | ic_add exists |
| add_person | Add to queue | Need |
| play | Resume dialing | Need |
| pause | Pause dialing | Need |
| stop | Stop dialing | Need |
| skip_next | Skip contact | ic_skip exists |
| redial | Redial last | ic_redial exists |
| undo | Undo outcome | ic_undo exists |
| search | Search | Need |
| close | Close/dismiss | ic_close exists |
| check | Checkmark | ic_check exists |
| chevron_right | Navigate | ic_chevron_right exists |
| expand_more | Expand | ic_expand_more exists |
| more_vert | Overflow | ic_more_vert exists |
| copy | Copy report | Need |
| download/save | Save report | ic_save exists |
| share | Share report | Need |
| note | Notes field | Need |
| lock | Biometric lock | Need |
| lock_open | Unlocked | Need |
| fingerprint | Biometric | Need |
| message | WhatsApp-style | Need |
| keyboard | Manual entry | ic_keyboard exists |
| person_placeholder | Avatar fallback | ic_person_placeholder exists |
| voicemail | Voicemail outcome | ic_voicemail exists |
| callback | Callback outcome | ic_callback exists |
| no_answer | No answer outcome | Need |
| answered | Answered outcome | Need |
| timer | Timer pill | Need |
| settings | Settings | Need |
| delete | Delete | Need |

## Current Colour Tokens (to be replaced)

**Dark (values/colors.xml):**
- bg_primary: #1A1612
- accent: #E8A87C
- outcome_answered: #4ADE80
- outcome_noanswer: #F87171
- outcome_voicemail: #60A5FA
- outcome_callback: #FBBF24
- outcome_skipped: #A8A29E

**Light (values-night/colors.xml):**
- bg_primary: #FDF8F3
- accent: #D46B3C
- outcome_answered: #2D8C4E
- outcome_noanswer: #C44536
- outcome_voicemail: #3A7BC8
- outcome_callback: #C8962E
- outcome_skipped: #7B6E62

## Target "Signal" Tokens (from PROMPT_1_DESIGN §3)

### Light
- colorPrimary: #4F46E5
- colorOnPrimary: #FFFFFF
- colorPrimaryContainer: #E3E6FF
- colorOnPrimaryContainer: #1B1A66
- colorSecondary: #0D9488
- colorOnSecondary: #FFFFFF
- colorSecondaryContainer: #CCF3EE
- colorOnSecondaryContainer: #04302B
- colorTertiary: #7C3AED
- colorBackground: #F5F7FB
- colorSurface: #FFFFFF
- colorSurfaceVariant: #EBEEF6
- colorOutline: #C5CCDD
- colorOnSurface: #0F172A
- colorOnSurfaceVariant: #475569
- colorError: #DC2626
- signal_call: #16A34A
- signal_end: #DC2626
- signal_warn: #D97706
- signal_info: #0284C7

### Dark
- colorPrimary: #8B8CFF
- colorOnPrimary: #14143F
- colorPrimaryContainer: #2A2C78
- colorOnPrimaryContainer: #E3E6FF
- colorSecondary: #2DD4BF
- colorOnSecondary: #04302B
- colorSecondaryContainer: #11473F
- colorOnSecondaryContainer: #CCF3EE
- colorTertiary: #B197FC
- colorBackground: #0A0E17
- colorSurface: #111726
- colorSurfaceVariant: #1A2236
- colorOutline: #2C3856
- colorOnSurface: #E7EBF6
- colorOnSurfaceVariant: #9CA7BF
- colorError: #F87171
- signal_call: #4ADE80
- signal_end: #F87171
- signal_warn: #FBBF24
- signal_info: #38BDF8

### Outcome Colours (both themes use same semantic, different values)
- answered: #16A34A / #4ADE80
- voicemail: #0284C7 / #38BDF8
- no_answer: #D97706 / #FBBF24
- callback: #7C3AED / #B197FC
- skipped: #64748B / #94A3B8

## Gradients Required
- gradient_brand: light #4F46E5 → #0D9488, dark #5B5BF0 → #14B8A6
- gradient_hero: light #EEF0FF → #E4F7F4, dark #1B1B52 → #0E3B38
- gradient_call: #16A34A → #059669 (both)
- gradient_end: #DC2626 → #BE123C (both)
- gradient_progress: #4F46E5 → #2DD4BF (both)

## Typography
- Font: Inter (Regular 400, Medium 500, SemiBold 600, Bold 700) — fallback sans-serif
- displayMedium: 32/40 bold, tnum
- headlineSmall: 22/28 semibold
- titleMedium: 17/24 semibold
- bodyLarge: 16/24
- bodyMedium: 14/20
- labelLarge: 14/20 medium
- labelMedium: 12/16 medium, +0.2sp tracking

## Shapes & Spacing
- Corner radii: small 12dp, medium 20dp, large 28dp, buttons fully rounded
- Spacing: 4/8/12/16/24/32dp, screen padding 16dp
- Touch targets: min 48×48dp
- Edge-to-edge: transparent status/nav bars

## Motion
- Durations 150-300ms, fast_out_slow_in
- Tab switch: cross-fade 200ms
- Press: ripple + scale 0.97
- Pulse ring: recolour with signal_call at 30% alpha
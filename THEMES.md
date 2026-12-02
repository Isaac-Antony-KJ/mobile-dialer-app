# Queue Dialer — Design System & Themes

A Signal-inspired Material You design system built for focus and speed. The app uses `Theme.QueueDialer` (Day/Night) as its single source of truth — every colour, type size, radius, and shadow is sourced from theme attributes so dark mode and custom themes just work.

---

## Theme Entry Point

```
Theme.QueueDialer  →  Theme.MaterialComponents.DayNight.NoActionBar
```

Base class: **Material Components 1.12+** with full M3 token support. The app ships no ActionBar; navigation lives in a custom bottom sheet bar.

---

## Colour Palette

All colours live in two XML files so both light and dark themes are declarative:

| File | Role |
|---|---|
| `res/values/colors.xml` | Light surface values |
| `res/values-night/colors.xml` | Dark surface values |

### Brand Colours

| Token | Light | Dark | Usage |
|---|---|---|---|
| `colorPrimary` | `#4F46E5` Indigo | `#8B8CFF` Soft indigo | Primary buttons, active nav, accent highlights |
| `colorOnPrimary` | `#FFFFFF` | `#14143F` | Text/icons on primary surfaces |
| `colorPrimaryContainer` | `#E3E6FF` | `#2A2C78` | Tonal backgrounds, selected states |
| `colorSecondary` | `#0D9488` Teal | `#2DD4BF` Vibrant teal | Secondary actions, progress accents |
| `colorTertiary` | `#7C3AED` Violet | `#B197FC` Soft violet | Destructive or emphasis highlights |

### Surface Hierarchy

| Token | Light | Dark | Purpose |
|---|---|---|---|
| `colorBackground` | `#F5F7FB` | `#0A0E17` | App chrome / window background |
| `colorSurface` | `#FFFFFF` | `#111726` | Cards, sheets, modals |
| `colorSurfaceVariant` | `#EBEEF6` | `#1A2236` | Disabled controls, subtle separators |
| `colorOnSurface` | `#0F172A` | `#E7EBF6` | Primary text |
| `colorOnSurfaceVariant` | `#475569` | `#9CA7BF` | Labels, helper text, placeholders |
| `colorOutline` | `#C5CCDD` | `#2C3856` | Borders, input fields |
| `colorOutlineVariant` | `#D6DCE8` | `#3A4664` | Card strokes |

### Semantic States

| Token | Light | Dark | Meaning |
|---|---|---|---|
| `colorError` | `#DC2626` | `#F87171` | Errors, destructive actions |
| `colorSuccess` *(call)* | `#16A34A` | `#4ADE80` | Connected, answered |
| `colorWarning` | `#D97706` | `#FBBF24` | Callbacks, warnings |
| `colorInfo` | `#0284C7` | `#38BDF8` | Informational hints |

### Outcome Colours (Five-Tier Classification)

Each outcome gets a container + tint pair for chip/button styling:

| Outcome | Container Light | Tint Light | Container Dark | Tint Dark |
|---|---|---|---|---|
| ✓ Answered | `#DCFCE7` | `#14532D` | `#14532D` | `#4ADE80` |
| ✕ No answer | `#FFFBEB` | `#78350F` | `#78350F` | `#FBBF24` |
| ◐ Voicemail | `#E0F2FE` | `#164E63` | `#164E63` | `#38BDF8` |
| ↻ Callback | `#F3E8FF` | `#3B1C6B` | `#3B1C6B` | `#B197FC` |
| – Skipped | `#F1F5F9` | `#475569` | `#1E293B` | `#94A3B8` |

---

## Typography

All `TextAppearance.Signal.*` styles are **self-contained** (`parent=""`) — they inherit nothing from Material 3 or AppCompat so the type ramp is immune to upstream attribute resolution issues.

Font family: `sans-serif` fallback (renders as Roboto on most Android devices). Letter-spacing is aggressively loosened on labels for a modern geometric feel.

| Style | Size | Weight | Letter-spacing | Use case |
|---|---|---|---|---|
| DisplayLarge | 57sp | 700 Bold | 0.0 | Hero numbers, session totals |
| DisplayMedium | 32sp | 700 Bold | 0.0 | Tab titles, timers (tabular variant) |
| DisplaySmall | 28sp | 600 SemiBold | 0.0 | Large section headers |
| HeadlineLarge | 32sp | 600 SemiBold | 0.0 | Screen titles |
| HeadlineMedium | 28sp | 600 SemiBold | 0.0 | Card headers |
| HeadlineSmall | 22sp | 600 SemiBold | 0.0 | Page subtitles |
| TitleLarge | 22sp | 600 SemiBold | 0.0 | Modal titles |
| TitleMedium | 17sp | 600 SemiBold | 0.15em | Dialog descriptions |
| TitleSmall | 14sp | 500 Medium | 0.10em | Subtle form labels |
| BodyLarge | 16sp | 400 Regular | 0.50em | Body copy, long paragraphs |
| BodyMedium | 14sp | 400 Regular | 0.25em | Default text |
| BodySmall | 12sp | 400 Regular | 0.40em | Helper text, captions |
| LabelLarge | 14sp | 500 Medium | 0.10em | Button text, tabs |
| LabelMedium | 12sp | 500 Medium | 0.20em | Eyebrows, metadata |
| LabelSmall | 11sp | 500 Medium | 0.50em | Tags, pills |
| **Button** | 14sp | 500 Medium | 0.10em | All buttons (non-caps) |

---

## Spacing & Sizing

### Rhythm Scale (4dp base)

| Token | Value |
|---|---|
| `space_1` … `space_16` | 4 · n dp |

### Corner Radius Scale

| Token | Value | Use |
|---|---|---|
| `radius_xs` | 4dp | Tiny badges |
| `radius_sm` | 12dp | Inputs, small chips |
| `radius_md` | 20dp | Cards, medium chips |
| `radius_lg` | 28dp | Main cards, sheet surfaces |
| `radius_xl` | 32dp | Bottom sheets, dialogs |
| `radius_full` | 9999dp | Pills, FABs, avatars |

### Elevation Scale

| Token | Value | Surface |
|---|---|---|
| `elevation_0` | 0dp | Flat fills |
| `elevation_1` | 1dp | Default cards |
| `elevation_2` | 4dp | Active call hero card |
| `elevation_3` | 8dp | Elevated cards |
| `elevation_4` | 12dp | Sheets |

---

## Component Styles

### Buttons

| Style | Shape | Background | Usage |
|---|---|---|---|
| `Widget.Signal.Button.Filled` | Pill | `?attr/colorPrimary` | Primary CTA |
| `Widget.Signal.Button.Outlined` | Pill | Transparent + stroke | Secondary actions |
| `Widget.Signal.Button.Call` | Pill | Green gradient | Active-call place button |
| `Widget.Signal.Button.End` | Pill | Red gradient | End-call button |
| `Widget.Signal.Button.Outcome` | MD radius | `?attr/colorSecondaryContainer` | Outcome pickers |

### Cards

| Style | Radius | Elevation | Stroke | Usage |
|---|---|---|---|---|
| `Widget.Signal.Card` | LG | 1dp | Outline variant | Default card |
| `Widget.Signal.Card.Elevated` | LG | 3dp | None | Featured card |
| `Widget.Signal.Card.Hero` | LG | 2dp | None | Active call top card |

### Navigation Bar

- Fixed at screen bottom, surface-colour background
- Active item tint: `?attr/colorPrimary`; inactive: `?attr/colorOnSurfaceVariant`
- Indicator: rounded pill via `bg_nav_active_indicator` drawable

### Chips

- Entry chips: surface-container fill, pill corners
- Outcome chips: coloured container per outcome tier

### Text Fields

- Filled box style, SM radius, outline stroke thickens on focus
- Background: `?attr/colorSurfaceContainerLow`

---

## Iconography

Icons are custom SVG drawables in `res/drawable/`. Tab icons use filled circles with brand-colour fills (`ic_tab_*_bg`) and monochrome line art on top.

| Tab | Icon Set | Active Fill |
|---|---|---|
| Upload | `nav_upload` | `?attr/colorPrimary` |
| Queue | `nav_queue` | `?attr/colorPrimary` |
| Active Call | `nav_phone` | `?attr/colorPrimary` |
| Groups | `nav_groups` | `?attr/colorPrimary` |
| History | `nav_history` | `?attr/colorPrimary` |

### Semantic Icons

| Category | Files |
|---|---|
| Outcomes | `ic_answered`, `ic_no_answer`, `ic_voicemail`, `ic_callback`, `ic_skip` |
| Actions | `ic_call_end`, `ic_redial`, `ic_play`, `ic_pause`, `ic_stop`, `ic_add`, `ic_add_person`, `ic_search`, `ic_save`, `ic_delete`, `ic_undo` |
| Badges | `badge_answered`, `badge_outcome`, `chip_bg`, `chip_dot` |
| Gradients | `gradient_brand`, `gradient_call`, `gradient_end`, `gradient_progress` |
| Illustrations | `ill_empty_*` (empty-state illustrations per tab) |
| Placeholders | `ic_person_placeholder` (avatar when contact photo unavailable) |

---

## Shape System

Six shape appearances map to components:

| Style | Parent | Corner Family | Corner Size | Applied To |
|---|---|---|---|---|
| `ShapeAppearance.Signal.Small` | MC SmallComponent | Rounded | 12dp | Text inputs, small chips |
| `ShapeAppearance.Signal.Medium` | MC MediumComponent | Rounded | 20dp | Outcome buttons |
| `ShapeAppearance.Signal.Large` | MC LargeComponent | Rounded | 28dp | Cards, FABs |
| `ShapeAppearance.Signal.BottomSheet` | MC LargeComponent | Rounded | Top 32dp / Bottom 0dp | Bottom sheets |
| `ShapeAppearance.Signal.Dialog` | MC LargeComponent | Rounded | 32dp | AlertDialogs |
| `ShapeAppearance.Signal.FullRound` | MC SmallComponent | Rounded | 50% | Circular elements, avatar |
| `ShapeAppearance.Signal.Pill` | MC SmallComponent | Rounded | 9999dp | Pills, FABs, tags |

---

## Layout Principles

- **Edge-to-edge**: status bar and navigation bar are transparent (`android:windowDrawsSystemBarBackgrounds=true`)
- **Card padding**: uniform `card_padding = 20dp` across content cards
- **Touch targets**: minimum 48dp height; comfortable = 56dp
- **Section gaps**: 32dp between major sections, 12dp between items
- **Screen margins**: 16dp horizontal; content area padded at 20dp

---

## File Map

| Resource Directory | Contents |
|---|---|
| `res/values/themes.xml` | `Theme.QueueDialer` + all widget overrides |
| `res/values-night/themes.xml` | Night-mode theme override |
| `res/values/colors.xml` | Light palette tokens |
| `res/values-night/colors.xml` | Dark palette tokens |
| `res/values/type.xml` | All `TextAppearance.Signal.*` styles |
| `res/values/styles.xml` | Widget styles (buttons, cards, chips, navigation) |
| `res/values/dimens.xml` | Spacing, radius, elevation, typography scales |
| `res/drawable/` | Custom icons, gradients, shapes |
| `res/color/bottom_nav_item_tint.xml` | Nav tint selector |
| `res/menu/bottom_nav.xml` | Tab structure (order defines nav order) |

---

## How to Extend

The system is fully extendable without touching any theme XML:

1. **New colour** → add named entry to `colors.xml` and `colors.xml` in `values-night/`
2. **New widget style** → add `<style>` block in `styles.xml`, reference via theme attrs
3. **New text appearance** → add style to `type.xml` with `parent=""`, declare in `themes.xml` under `textAppearance*` attrs if you want it surfaced globally
4. **Dark-only tweak** → modify only `values-night/` variants; keep light values stable

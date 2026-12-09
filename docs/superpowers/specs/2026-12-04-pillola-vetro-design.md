# Floating glass pill navigation (Android)

Date: 2026-12-04 · Status: approved by the user on 2026-12-04 · Mockup: `.superpowers/brainstorm/24309-1796397379/content/pill-interactive-2.html` (not committed)

## Intent

On the Android app, the bottom navigation stops being a full-width bar glued to the screen edge and becomes a **floating pill of frosted glass**: the list scrolls under it and shows through, blurred. The user chose it after trying an interactive mockup: it should feel lighter and more modern than the current bar, in line with today's Android (Material 3 Expressive's floating toolbar), while staying in Thot's granite-and-sand world.

## Goals

- A floating pill, centred at the bottom, over the content, on Android phones and tablets (every breakpoint below desktop).
- Five items, icons only: **Notes · Search · + · Finance · Settings** (Graph in Finance's place while Finance is hidden). The **+ sits in the middle of the pill** and replaces the separate floating button (`fab`).
- Real blur of what is behind the pill ("strong glass": blur 32 px, glass opacity 30 %, saturation 1.5× as tuned in the mockup).
- The **+ is "veiled sand"**: a circle filled with the accent at 20 % alpha, a 1 px accent border at 35 %, the + glyph in the accent colour. No solid sand fill, no shadow.
- Battery and smoothness: zero cost while nothing moves under the pill; small cost while scrolling; automatic fallback to plain glass when the device is too slow.

## Non-goals

- Desktop (Linux, macOS, Windows) is unchanged, including narrow desktop windows that today show the bottom bar: they keep the current bar and floating button.
- The desktop rail and sidebar are unchanged.
- No change to what the sections are or to navigation logic.

## Anti-goals (failure even if it works)

- Scrolling that stutters or a phone that warms up because of the pill.
- The last row of a list hidden under the pill with no way to scroll it clear.
- The + looking like a heavy solid block (the user rejected the solid sand fill).
- Glass that makes the icons hard to read over busy content.

## Constraints

- JavaFX has no backdrop blur. The blur must be built by snapshotting what lies under the pill and blurring the image.
- Today `bottomNav` is `frame.setBottom(...)`: it takes space below the screens. The pill must instead float over `screenHost`, so lists need bottom room equal to pill height + margin (the `has-fab` padding rules show how this is done today).
- Toasts must stay above the pill (`overlays.setToastBottomInset`).
- Theme tokens from `thot-style.css` (dark granite / light sand); `PaletteTest` keeps Java colours and CSS in step.
- UI tests run headless (Monocle), never on the user's screen.

## Approaches considered

1. **Snapshot blur with automatic fallback — chosen.** Snapshot only the rectangle under the pill at reduced resolution, blur it, paint it as the pill's background; measure the cost and drop to plain glass when it is too slow. Gives the effect the user chose, and protects slow phones.
2. Plain translucent glass only (no blur). Free and robust, but content under the pill reads through as text; the user saw it as the "no blur" preset and preferred the blur.
3. Snapshot blur always, no fallback. Simpler, but stutters on slow phones with no way out. Rejected.

## Design

### Placement and look

- The pill floats over `screenHost`, centred horizontally, 22 dp above the bottom edge, height 62 dp, fully rounded. (The app does not draw edge-to-edge today, so there is no system gesture inset to add.)
- Items: 56×48 dp, icon 22 dp, no labels. Active item: a rounded tint (`--act`: text colour at ~10–12 %). Accessible text and a tooltip/long-press label stay for every item.
- + in the middle: a 50 dp circle, "veiled sand" as above, in both themes (light theme: the accent is granite, so the veil is granite at 20 %).
- Glass: background tint = `-fx-bg-surface` at 30 % over the blurred image; 1 px border = text colour at ~11 %; soft drop shadow under the pill.
- Shown where the bar is shown today (`Screen.showNavigation(breakpoint)`): hidden in the editor on phones, locked, welcome…
- **Tablet editor** (user's choice): the pill stays in the editor on tablets as the bar does today, but always as **plain glass**, never blurred, so typing never pays for the blur.
- **Keyboard open** (new behaviour, a call made in the design): the pill hides while the soft keyboard is up (`AndroidImeInsets` keyboard height > 0) and comes back when it closes. Today the bar sits on top of the keyboard.

### Layout and Finance hidden

The pill is always symmetric and centred, with the + in the middle: two places on each side. When Finance is hidden (`applyFinanceVisibility()`), **Graph takes Finance's place** (user's choice on 2026-12-04, after seeing the asymmetric pill: "it would be horrible"). The pill is then Notes · Search · + · Graph · Settings; when Finance comes back, Graph leaves. Never a hole, never an off-centre pill.

### The + behaviour

On mobile it opens a **small glass card above the pill** (user's choice on 2026-12-04, variant C of the mockup `.superpowers/brainstorm/9614-1796422574/content/plus-menu.html`), **with no title** (the user asked to drop the "Nuova" heading):

- one row per action: a 36 dp tile in veiled sand with the icon, the name, and a short hint under it. "New note" / "In the open folder"; "New transaction" / "Income or expense" (only while Finance is visible);
- the card is 300 dp wide, centred, 16 dp above the pill, radius 24, the same glass as the pill (blurred once when it opens; plain glass when the pill is plain);
- the + turns 45° into a ×; the page under it dims lightly; a tap outside, the + again or Back closes it; choosing a row closes it and runs the action.

Same everywhere, including Settings. Desktop keeps the existing create sheet (`showCreateSheet`).

### Blur pipeline

- A background node inside the pill (an `ImageView` clipped to the pill's rounded shape) shows a blurred copy of what is under it.
- **Only on change**: redraw when the content under the pill changes (scroll position of the visible list, layout or screen change, theme change), coalesced to at most once per pulse. No always-running timer. A still list costs nothing.
- **Downsampled**: snapshot `screenHost` (never the pill or the overlays) restricted to the pill's rectangle plus a margin of the blur radius, at **¼ scale**; blur radius scaled to match (32 → 8); `ImageView` scales it back up with smoothing.
- **Reused buffers**: the same `WritableImage` is passed back to `snapshot(...)` every time; no allocation per frame.
- **Cheap blur**: `BoxBlur` with 2–3 iterations, not `GaussianBlur`.
- **Off when not needed**: pill hidden, app in background or locked, Android battery saver on → plain glass.
- **Measured fallback**: time each update; when a rolling median exceeds a budget (start at 4 ms, tune on device), switch to plain glass for the session and remember it for the device.
- **Setting**: "Glass effect" on/off in Settings → Appearance (mobile only), default on, with a one-line hint ("blurs what scrolls under the bar; off: plain glass, uses less"). No "NEW" badge next to it (user's request). Off = plain glass.
- Plain glass (fallback) = the same pill with tint at ~80 % and no image.

### First step: measuring prototype

Before building the rest, a throwaway prototype on the user's phone: the pill over the notes list with the blur pipeline and an on-screen ms counter. It confirms the budget and the look on a real device; its numbers set the fallback threshold.

## Left to the builder

- Platform gate: the pill is for the mobile app, keyed on `app.thot.platform.Platform.isMobile()` (true on Android; iOS has a build profile but is not shipped, so it would follow). Desktop keeps the old bar.
- Which events signal "content under the pill changed" for each screen (ListView/VirtualFlow scroll, ScrollPane `vvalue`, finance pane…), and how they are wired.
- Exact rolling-window size and threshold, after the prototype.
- Where the "remembered for this device" flag lives (likely `AppSettings`).
- Test layout: headless UI tests for placement, visibility per screen, insets/toasts, + behaviour, fallback switching; the blur's look is checked on device.

## Calls made in the design (not asked of the user)

- The + opens the same create sheet everywhere, including Settings, instead of being hidden there (so it is always in the same place under the thumb).
- Android tablets get the pill too ("only on Android" read as all Android sizes below desktop).
- The pill hides while the soft keyboard is open (today the bar stays above it).
- Gate on `Platform.isMobile()` rather than a new Android-only check.
- A "Glass effect" setting exists, default on.
- Fourth item is Settings (as today), not "Other" as drawn in the mockup.

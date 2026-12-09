# Pages in the pill's style (mobile) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Finance, Settings and Search on the Android app look like the approved mockup (cards, switches, rings), the desktop unchanged.

**Architecture:** A stable root class `mobile-ui` on `AppShell` scopes every new CSS rule. Structure changes in the screens are wrappers with style classes (cards, tiles, ring) that carry no style on the desktop; only a few nodes are built differently on mobile (income/expense tiles, ring, recent-search rows).

**Tech Stack:** Java 21, JavaFX 21 CSS, TestFX + Monocle headless.

**Spec:** `docs/superpowers/specs/2026-12-05-pagine-coerenti-design.md`

## Global Constraints

- Desktop look unchanged: no new rule outside `.mobile-ui`.
- Cards: `-fx-bg-surface`, radius 18, no border, no shadow; hairline `-fx-border-subtle` between rows; row padding 13px 15px.
- Section captions: uppercase, muted, 12px, above the card.
- UI tests headless only (Monocle), one maven process at a time; mobile test classes restore `thot.mobile` per class (`@BeforeAll`/`@AfterAll` + `@Stop`), as `GlassPlusMenuUiTest` does.
- Copy: Italian and English keys in both `messages_it.properties` and `messages_en.properties`.

## Review Focus

- Light theme: every new surface uses tokens, so cards stay visible on the light background → each task's test runs in dark; Task 5 checks one card in light.
- Settings search filter still hides/shows whole sections after the card wrapping → Task 3 test types in the filter.
- Finance with no transactions and no categories (empty month) must not show an empty ring card with nothing in it → Task 2 test on an empty month.
- Long category or description names in the new rows must ellipsize, not push amounts off-screen → Task 2 test with a 60-char description at 360 dp.
- The keyboard hides the pill (`has-pill` goes away): layout must not jump, which is why `mobile-ui` is used → Task 1 test.

---

### Task 1: `mobile-ui` root class

**Files:** Modify `thot-ui/src/main/java/app/thot/ui/app/AppShell.java` (constructor). Test: `thot-ui/src/test/java/app/thot/ui/MobilePagesUiTest.java` (new; setup copied from `GlassPlusMenuUiTest`, vault with 30 notes, a `Lavoro/` folder, finance enabled).

**Produces:** `AppShell` has style class `mobile-ui` iff `Platform.isMobile()`, set once.

- [ ] Test `mobileShellHasStableClass`: shell has `mobile-ui`; after `AndroidImeInsets.setKeyboardHeightForTest(300)` it still has it. A desktop test (`DesktopPagesUiTest`, `thot.mobile=false`) asserts it does not.
- [ ] Run, see it fail; add the class; run, pass; commit.

### Task 2: Finance

**Files:** Modify `thot-ui/src/main/java/app/thot/ui/screens/FinanceScreen.java` (`build`, `card`, `refreshCategories`, `refreshBudgets`, `refreshTransactions`, `transactionRow`), `thot-ui/src/main/java/app/thot/ui/screens/FinanceChart.java` (new `setCategoryRing(List<FinanceSlices.Slice>)` drawing arcs), CSS, i18n (`finance.setBudgetShort` = "Imposta"/"Set").

**Produces (ids/classes):** `#finance-page-title` (Label, mobile only, text `finance.title`); header row `.finance-title-row` holding it and `#finance-manage`; `.finance-month-bar` (prev, month, next); `.finance-mode` (the two toggles); `.finance-summary` card (balance, `.finance-tiles` with two `.finance-tile`, comparison); `.finance-block` cards (daily, category, budget); `#finance-category-ring` (FinanceChart, 96×96, mobile only, hidden when no category); `#finance-set-budget` (Button, shown with "no budgets", runs `showBudget()`); `.finance-day-card` (VBox of a day's rows); `.finance-initial` (Label in each row, text = upper-case first letter of the row title, style class `category-N` from the category colour).

- [ ] Tests in `MobilePagesUiTest` (seed `.thot/finance` through `context.finance()` API with one expense "Spotify (/6)" 20,99 € in "Abbonamenti" this month):
  - `financeHasTitleAndMonthBar`: `#finance-page-title` visible with "Finance"; `.finance-month-bar` contains `#finance-prev`, `#finance-month`, `#finance-next`; `#finance-manage` on the title row.
  - `financeIncomeExpenseAreTiles`: two `.finance-tile` inside `.finance-summary`, side by side (same minY).
  - `financeCategoryRing`: `#finance-category-ring` visible, 96 wide; on an empty month (shift to next year) it is not visible.
  - `financeNoBudgetOffersSet`: `#finance-set-budget` visible; firing it opens the budget sheet (overlay open).
  - `financeRowsHaveInitialTiles`: a `.finance-day-card` holds the row; its `.finance-initial` reads "S"; with a 60-char description at 360 dp the amount's maxX ≤ the scroll viewport's width.
  - `financeYearInCards`: after firing `#finance-year`, `#finance-annual-summary` and the annual chart each sit inside a `.finance-block`.
  - `financeDesktopUnchanged` (DesktopPagesUiTest): no `#finance-page-title`, no `#finance-category-ring`.
- [ ] Run, fail; implement; run, pass; commit.

### Task 3: Settings

**Files:** Modify `thot-ui/src/main/java/app/thot/ui/screens/SettingsScreen.java` (`card`, `layoutForBreakpoint`), CSS.

**Produces:** caption above `.settings-card-body`; on `.mobile-ui` the body is the card; `CheckBox` under `.mobile-ui .settings-card` drawn as a switch (`.box` 42×24 radius 12, `.mark` 18×18 circle, moved 18 px with `-fx-translate-x` when selected, accent track when selected); on a phone, rows whose control is a `CheckBox`, `ComboBox`, `Label` or `Spinner` stay on one line (text left, control right), other rows stack as today; `.settings-action-list .button` text and icons in `-fx-accent` on mobile.

- [ ] Tests:
  - `settingsSectionsAreCards`: every visible `.settings-card-body` has a non-empty background fill and corner radius 18.
  - `switchSitsBesideItsLabel` at 400 dp: `#settings-glass-effect` centreY within the label's line (|Δ| < 12) and its maxX near the card's right edge (within 24).
  - `filterStillHidesSections`: typing "vetro" in the settings filter leaves one visible `.settings-card` (Appearance).
  - `desktopSettingsUnchanged`: on desktop `.settings-card-body` background is transparent.
- [ ] Run, fail; implement; run, pass; commit.

### Task 4: Search recent searches as rows

**Files:** Modify `thot-ui/src/main/java/app/thot/ui/screens/SearchScreen.java` (`buildChips` for the recent box), CSS.

**Produces:** on mobile the recent queries are a VBox `#search-recent-rows` (a card) of Buttons `.search-recent-row` (clock icon, query, chevron); tap sets the field text and runs the search, as the chip does. Desktop keeps chips.

- [ ] Tests: `recentSearchesAreRows` (after searching "Nota 03" then clearing, one `.search-recent-row` reading "Nota 03"; firing it puts "Nota 03" back in the field); desktop: still `.toggle-chip`s.
- [ ] Run, fail; implement; run, pass; commit.

### Task 5: Light theme, full suite, phone

- [ ] Test `cardsVisibleInLight`: with `theme=light`, a `.settings-card-body` fill differs from the page background.
- [ ] Full thot-ui suite headless; thot-core suite.
- [ ] APK, install, screenshots of Finance/Settings/Search in dark; read the glass counter on Settings while scrolling. If its median stays above 12 ms, stop and report before changing the slow-phone rule (spec "Cost").
- [ ] Update `docs/QA-CHECKLIST.md` section 16 with the new pages; commit.

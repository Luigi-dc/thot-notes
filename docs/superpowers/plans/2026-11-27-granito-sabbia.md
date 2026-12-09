# Aspetto "granito e sabbia" — piano di implementazione

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** dare a Thot (desktop e Android) il logo nuovo e l'aspetto dei mockup approvati, in tema scuro "granito" e chiaro "sabbia", con desktop a tre colonne e "+" fluttuante su telefono, senza cambiare cosa fa l'app, e con apertura/chiusura non più lente di oggi (più veloci dove la misura lo indica).

**Architecture:** lo stile vive in `thot-style.css` (token + componenti), caricato sopra `thot-theme.css` da `ThemeManager`. Il Java cambia solo per l'aspetto: due helper puri per i colori (cartella, categoria), le righe dell'elenco note, il grafico finanze, il pulsante fluttuante e un contenitore a tre colonne in `AppShell` per il breakpoint DESKTOP.

**Tech Stack:** Java 17, JavaFX (CSS JavaFX con looked-up colors), RichTextFX, GluonFX per Android, JUnit 5 + TestFX su Monocle headless, Maven.

**Spec:** `docs/superpowers/specs/2026-11-27-granito-sabbia-design.md` (leggerla prima di ogni task). Mockup: `~/Immagini/thot-mockup/{1-telefono,2-desktop-tablet,3-tema-chiaro}.png`.

## Global Constraints

- Solo aspetto: nessuna funzione, impostazione o campo del modello aggiunti o tolti. Il desktop a tre colonne e il "+" fluttuante cambiano dove stanno le cose, non cosa fanno.
- Classi CSS usate dai test restano (si possono aggiungere classi): `.icon-button`, `.lock-screen`, `.finance-row`, `.bottom-nav`, `.nav-finance`, `.notes-list .note-cell-wrapper`, `.page-title`, `.sync-code`, `finance-widget-protected`, `nav-item-primary`, id `note-more`, `editor-back`, `lock-biometric`, `lock-unlock`.
- Nessun test esistente viene indebolito o disattivato. Un test cambia solo se codifica il vecchio desktop a schermata unica (Task 8), e allora asserisce il nuovo comportamento con la stessa forza.
- Contrasto: testo ≥ 4,5:1, segni grafici (puntini, barre) ≥ 3:1, su `-fx-bg-app`, `-fx-bg-surface`, `-fx-bg-elevated` di ciascun tema.
- Valori: palette e tabelle colore esattamente come nella spec (§ Palette). Indici colore 0..5 = lapislazzuli, terracotta, ocra, rosa antico, verde Nilo, sabbia ombra.
- Font: Inter per l'interfaccia; Noto Serif (Regular + Medium, SIL OFL) solo per `.md-h1`; Thot Figures per gli importi; JetBrains Mono per il codice. Nessun Silkscreen/Thot Pixel.
- Ombre solo sul pulsante principale/fluttuante e su menu/dialoghi; nessuna `dropshadow` su elementi ripetuti (righe, celle).
- Transizioni 150–250 ms, solo di stato.
- Commit piccoli, uno per task (o per passo dove indicato), messaggio in inglese al presente come la storia del repo, con la riga `Co-Authored-By` della sessione.
- Comando test completo (README): `mvn test -Dtestfx.headless=true -Dtestfx.robot=glass -Dglass.platform=Monocle -Dmonocle.platform=Headless -Dprism.order=sw -Dprism.text=t2k -Djava.awt.headless=true`. Un solo test: aggiungere `-pl thot-ui -Dtest=NomeTest` (dopo un `mvn -q -DskipTests install`).
- Skill: `ponytail` mentre si scrive (cambio minimo), `ponytail-review` a fine task, `impeccable` (polish/audit) sui task visivi 6–9, `superpowers:verification-before-completion` prima di dire "fatto".

## Review Focus

1. **Cambiare nota su desktop con modifiche non salvate** → la nota precedente è salvata su disco esattamente come quando oggi si esce dall'editor. Test in Task 8.
2. **Cancellare o rinominare la nota aperta su desktop** (dal suo "..." nell'elenco) → l'editor mostra lo stato vuoto (cancellata) o il nuovo titolo (rinominata); l'elenco resta. Test in Task 8.
3. **Ridimensionare la finestra attraverso 1025 px con una nota aperta** → sotto: editor a schermo pieno con la barra in basso; sopra: tre colonne con la stessa nota, nessun salvataggio perso. Test in Task 8.
4. **Ultima riga dell'elenco su telefono** → il suo "..." resta toccabile, non coperto dal "+" fluttuante. Test in Task 7.
5. **Nomi di cartella e categoria strani** (vuoti, con spazi, maiuscole diverse, sottocartelle profonde, categoria rinominata) → colore stabile e mai un'eccezione; nota alla radice senza colore. Test in Task 4 e 5.

---

### Task 0: Misura di partenza (apertura e chiusura)

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/app/StartupTiming.java`
- Modify: `thot-ui/src/main/java/app/thot/ui/app/ThotApp.java` (start, onCloseRequest, stop)
- Create: `docs/superpowers/plans/2026-11-27-granito-sabbia-tempi.md`

**Interfaces:**
- Produces: `StartupTiming.mark(String label)` (no-op salvo `-Dthot.timing=true`; stampa su stderr `thot.timing <label> <ms dall'avvio JVM>` usando `ManagementFactory.getRuntimeMXBean().getStartTime()`); usato anche nel Task 10.

- [ ] **Step 1:** Implementare `StartupTiming` e marcare: `start` (inizio di `ThotApp.start`), `fonts` (dopo `loadFonts`), `shell` (dopo `new AppShell`), `shown` (dopo `stage.show()`), `first-frame` (primo pulse dopo che l'elenco note ha celle: `Platform.runLater` dopo `openVaultFolder`, poi un `AnimationTimer` di un frame), `close-request`, `stopped` (fine di `stop()`).
- [ ] **Step 2:** Desktop: 5 avvii a freddo dell'app con `-Dthot.timing=true` passato alla JVM (controllare nel `pom.xml` di `thot-desktop` come `javafx:run` passa le opzioni JVM; in alternativa il jar impacchettato con `java -Dthot.timing=true -jar …`), su un vault di prova con 200 note (generate in una cartella temporanea, non nel repo); chiusura dalla finestra. Annotare mediane di `first-frame` e di `stopped − close-request`.
- [ ] **Step 3:** Android (se c'è un dispositivo: `adb devices`): 5 volte `adb shell am force-stop thot.notes; adb shell am start -W -n thot.notes/<activity>` (leggere l'activity con `adb shell cmd package resolve-activity --brief thot.notes`), annotare `TotalTime`; per la chiusura `adb logcat` con i marcatori. Se non c'è un dispositivo, scriverlo nel file dei tempi.
- [ ] **Step 4:** Scrivere le mediane in `…-tempi.md` (tabella "prima"). Commit: `Measure how long Thot takes to open and close`.

### Task 0b: Logo nuovo nelle app desktop e Android

Il logo "stele di Thot, granito e sabbia" è già renderizzato nei file dell'app ma **non è committato** (`git status`: `assets/thot-logo*`, `scripts/build-logo.py`, `scripts/render-android-icons.py`, `thot-mobile/src/android/res/mipmap-*`, `thot-ui/.../icons/thot-*.png`, più i nuovi `assets/thot-logo-{foreground,background,monochrome}.svg` e `ic_launcher_monochrome.png`). Tutti i pacchetti (AppImage, Flatpak, `.ico` Windows, `.icns` macOS, Android) partono da `assets/thot-logo.png` e dai PNG di `build-logo.py`. Manca una versione per le icone piccole: sotto 48 px la stele intera è illeggibile.

**Files:**
- Create: `assets/thot-logo-small.svg` (viewBox 256, `width`/`height` 1024): tile granito piatta (stesso raggio e colori di `thot-logo.svg`, senza filtri di grana/incisione), solo il busto (testa, becco, corona lunare, base) ingrandito a ~78% dell'altezza e centrato, sabbia piena `#E3CFA6` senza righe incise.
- Modify: `scripts/build-logo.py` (render anche di `thot-logo-small` → `assets/thot-logo-small.png`; `thot-32.png` della finestra da `thot-logo-small.png`, 64/128/256 dal logo intero)
- Modify: `scripts/render-android-icons.py` (`ic_launcher.png` legacy `ldpi` e `mdpi` da `thot-logo-small.png`)
- Modify: `scripts/package-appimage.sh` (16, 32, 48 da `thot-logo-small.png`), `scripts/package-cross.sh` (`.ico`: 16, 24, 32, 48 da `thot-logo-small.png`, 64+ dal logo intero; `.icns` invariato)
- Modify: `thot-ui/src/test/java/app/thot/ui/ThotBrandingTest.java`
- Modify: `docs/screenshots/README.md` (lo screenshot `phone-11-app-info-logo.png` e la riga "foreground adattivo centrato all'82%" descrivono il logo vecchio: segnarli come da rifare nel Task 10)

- [ ] **Step 1: test che fallisce** — in `ThotBrandingTest`, `windowIconsHaveTheirExactSize()`: per 32, 64, 128, 256 `ImageIO.read(...)` di `thot-N.png` ha larghezza e altezza N e il pixel centrale ha alpha > 0; `smallLogoExists()`: `Path.of("../assets/thot-logo-small.png")` (relativo al modulo `thot-ui`, come fa Maven) esiste ed è 1024×1024.
- [ ] **Step 2:** FAIL (manca il logo piccolo).
- [ ] **Step 3:** disegnare `thot-logo-small.svg`, aggiornare gli script, eseguire `python3 scripts/build-logo.py` e `python3 scripts/render-android-icons.py`, poi `python3 scripts/render-android-icons.py --check`. Guardare a occhio `thot-32.png`, `mipmap-mdpi/ic_launcher.png` e un `.ico` generato con il frammento Python di `package-cross.sh` a 16/32/48 px: la testa d'ibis e la luna devono leggersi.
- [ ] **Step 4:** `ThotBrandingTest` e suite verdi.
- [ ] **Step 5:** commit di tutti i file del logo (non `assets/proposte-logo/`, non il file `2026-11-15-…txt`): `Give Thot the stele of Thot as its logo, with a small cut for tiny icons`.

### Task 1: Font — Noto Serif dentro, Silkscreen e Thot Pixel fuori

**Files:**
- Create: `thot-ui/src/main/resources/app/thot/ui/fonts/NotoSerif-Regular.ttf`, `NotoSerif-Medium.ttf`, `NotoSerif-OFL.txt` (da github.com/notofonts/latin-greek-cyrillic, release ufficiale, solo i due pesi statici)
- Modify: `thot-ui/src/main/java/app/thot/ui/theme/ThemeManager.java:33-61`
- Modify: `thot-ui/src/main/resources/app/thot/ui/theme/thot-mobile.css:44-46`
- Delete (se nessun altro riferimento, verificare con `grep -rn "Silkscreen\|ThotPixel\|Thot Pixel"` su sorgenti, script, packaging, docs): `Silkscreen-*.ttf`, `ThotPixel-Regular.ttf` e la sua generazione in `scripts/build-emoji-fonts.py`
- Test: `thot-ui/src/test/java/app/thot/ui/FontsTest.java`

- [ ] **Step 1: test che fallisce**

```java
@Test void serifIsLoadedAndPixelFontsAreGone() {
    ThemeManager.loadFonts();
    assertTrue(Font.getFamilies().contains("Noto Serif"));
    for (String css : List.of("thot-theme.css", "thot-style.css", "thot-mobile.css")) {
        String text = resource("/app/thot/ui/theme/" + css);
        assertFalse(text.contains("Silkscreen"), css);
        assertFalse(text.contains("Thot Pixel"), css);
    }
}
```
- [ ] **Step 2:** eseguirlo: FAIL (manca Noto Serif, i CSS citano Silkscreen).
- [ ] **Step 3:** aggiungere i font e il caricamento; togliere Silkscreen/Thot Pixel dal caricamento e dai CSS sostituendo la `-fx-font-family` delle regole elencate nella spec (§ Tipografia: `.page-title`, `.display-title`, `.notes-filter`, `.sync-code` → JetBrains Mono, `.splash-title`, `.welcome-mark .label`, `.lock-badge`, `.lock-title`) con Inter; `.md-h1` → `"Noto Serif"` 500. Su Android `.md-h1` resta con "Thot Text" se il titolo può contenere emoji: verificare su dispositivo nel Task 10 e annotare.
- [ ] **Step 4:** test verde + suite completa verde.
- [ ] **Step 5:** commit `Use Noto Serif for note titles and drop the pixel font`.

### Task 2: Palette granito/sabbia e colori del grafico

**Files:**
- Modify: `thot-ui/src/main/resources/app/thot/ui/theme/thot-style.css:12-60` (token scuro `.root`, chiaro `.root.theme-light`, `-fx-cat-0..5`, `-fx-money-in/out`, `-fx-danger`)
- Modify: `thot-ui/src/main/java/app/thot/ui/screens/FinanceChart.java:22-25` e i colori letterali di `drawDailyBars`/`drawMonthlyBars`
- Modify: `screens/GraphScreen.java:453-457`, `reader/MarkdownReader.java:262,268` (stessi valori della palette, scuro/chiaro)
- Create: `thot-ui/src/main/java/app/thot/ui/theme/Palette.java`
- Test: `thot-ui/src/test/java/app/thot/ui/PaletteTest.java`

**Interfaces:**
- Produces: `Palette.category(int index, boolean light) -> javafx.scene.paint.Color` (indici 0..5, tabella della spec), `Palette.COUNT = 6`. `FinanceChart`, `GraphScreen`, `MarkdownReader` leggono da qui; nessun altro array di colori nel Java.

- [ ] **Step 1: test che fallisce** — `PaletteTest`:
  - `cssTokensMatchSpec()`: legge `thot-style.css`, estrae i valori di `-fx-bg-app`, `-fx-bg-surface`, `-fx-bg-elevated`, `-fx-text-primary`, `-fx-text-secondary`, `-fx-text-muted` nei blocchi `.root` e `.root.theme-light`; `assertEquals("#15110F", dark.get("-fx-bg-app"))`, `assertEquals("#F5EFE4", light.get("-fx-bg-app"))`, ecc. per tutti i valori delle due tabelle della spec.
  - `textContrastIsAA()`: per ogni tema, ogni testo × ogni fondo ≥ 4.5 (formula WCAG).
  - `categoryColorsMatchCssAndContrast()`: `Palette.category(i, false)` uguale a `-fx-cat-i` scuro, `(i, true)` uguale al chiaro; ogni colore ≥ 3.0 su `-fx-bg-app` del suo tema.
- [ ] **Step 2:** FAIL.
- [ ] **Step 3:** scrivere i token e `Palette`; collegare `FinanceChart.categories()` a `Palette`; barre giornaliere vuote = `-fx-bg-elevated` del tema; barre mensili entrate/uscite = indici 4 e 1.
- [ ] **Step 4:** `PaletteTest`, `FieldTextColorUiTest` e suite verdi.
- [ ] **Step 5:** commit `Paint Thot in granite and sand`.

### Task 3: Superfici e componenti base

**Files:**
- Modify: `thot-style.css` (pulsanti, campi, chip/filtri, menu, dialoghi, toast, barre app, liste generiche, scrollbar, selezione testo, caret, focus ring)

- [ ] **Step 1:** Riscrivere le regole dei componenti comuni secondo la spec (§ Componenti, ultime voci): raggi 12–14, pulsante pieno = `-fx-accent` con testo `-fx-on-accent` (nuovo token: `#1A1411` scuro / `#F5EFE4` chiaro), secondario = fondo elevato, terziario = bordo; campo di ricerca pieno `-fx-bg-surface` raggio 12 senza bordo; chip/filtri pillole sottili, attiva = fondo elevato; menu e dialoghi `-fx-bg-surface` con ombra morbida `dropshadow(gaussian, rgba(0,0,0,0.35), 24, 0, 0, 8)`; caret e selezione dai token; nessun gradiente.
- [ ] **Step 2:** Screenshot: `mvn -pl thot-ui test -Dtest=ScreensUiTest -Dthot.screens=/tmp/thot-shots -Dthot.screens.vault=<vault di prova>` (+ flag headless). Guardare i PNG in entrambi i temi; controllare dialoghi, menu "...", toast, impostazioni, procedura di importazione finanze.
- [ ] **Step 3:** suite verde; `impeccable` audit sui PNG; correggere.
- [ ] **Step 4:** commit `Restyle the shared controls`.

### Task 4: Colore per cartella e righe dell'elenco note

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/theme/FolderColors.java`
- Modify: `thot-ui/src/main/java/app/thot/ui/screens/NotesScreen.java:418-516` (`NoteCell`)
- Modify: `thot-style.css` (righe note, `folder-0..5`, `.note-dot`, `.note-time`)
- Test: `thot-ui/src/test/java/app/thot/ui/FolderColorsTest.java`, `thot-ui/src/test/java/app/thot/ui/NoteRowColorUiTest.java`

**Interfaces:**
- Produces: `FolderColors.index(String folderKey) -> int` (−1 per radice/vuoto; altrimenti `Math.floorMod(top.hashCode(), Palette.COUNT)` dove `top` = primo segmento di `folderKey` separato da `/` o `\`, `strip()`-ato). `FolderColors.styleClass(String folderKey) -> String` (`"folder-N"` o `"folder-none"`).

- [ ] **Step 1: test che falliscono**
  - `FolderColorsTest`: `index("")==-1`, `index("  ")==-1`, `index("viaggi")==index("viaggi/egitto")==index("viaggi\\egitto\\luxor")`, `index("viaggi")` in `0..5`, stesso valore in chiamate ripetute, `index("Viaggi")` non lancia eccezioni.
  - `NoteRowColorUiTest` (scena 1000×760, vault temporaneo con `viaggi/egitto/Diario.md` e `Radice.md`): la cella di "Diario" ha la classe `FolderColors.styleClass("viaggi/egitto")`, quella di "Radice" ha `folder-none`; nella cella di "Diario" la meta (`.note-meta`) contiene "viaggi/egitto" e il tempo è in un nodo `.note-time` nella stessa riga del titolo.
- [ ] **Step 2:** FAIL.
- [ ] **Step 3:** `NoteCell`: riga 1 = `HBox(.note-dot, title, spacer, .note-time)`; riga 2 = snippet; riga 3 = meta `cartella · #tag` (senza tempo; nascosta, `managed=false`, se vuota); l'icona-tile sparisce, la "€" diventa un `Label` `.note-euro` muted accanto al tempo; `more` invariato (44 px, `note-more`). In `updateItem` rimuovere le classi `folder-*` e aggiungere quella corrente (le celle sono riciclate). CSS: JavaFX non ha `color-mix`, quindi il velo di ogni `folder-N` è un colore opaco precalcolato (colore della cartella al 7% sopra `-fx-bg-app` nel tema scuro, al 9% nel chiaro), definito come token `-fx-folder-tint-N` in entrambi i blocchi tema; puntino 8 px, separatore 1 px del colore di fondo, padding 15/24. Stesso schema per `category-N` nel Task 5.
- [ ] **Step 4:** test nuovi + `NotesLayoutUiTest` + suite verdi.
- [ ] **Step 5:** commit `Colour notes by their folder`.

### Task 5: Colore per categoria nelle finanze

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/theme/CategoryColors.java`
- Create: `thot-ui/src/main/java/app/thot/ui/screens/FinanceSlices.java`
- Modify: `screens/FinanceChart.java` (`setCategoryBlocks`, nuovo `setDailyStacks`, `drawDailyBars` impilato, oggi marcato)
- Modify: `screens/FinanceScreen.java:394-397,501-530,604-615`
- Modify: `thot-core/src/main/java/app/thot/finance/Category.java` (solo javadoc)
- Modify: `thot-style.css` (`category-0..5` → puntino + velo, `.category-pct`)
- Test: `thot-ui/src/test/java/app/thot/ui/CategoryColorsTest.java`, `thot-ui/src/test/java/app/thot/ui/FinanceSlicesTest.java`

**Interfaces:**
- Produces:
  - `CategoryColors.index(FinanceService finance, String categoryName) -> int`: se `finance.categories()` ha una categoria con quel nome (confronto `strip()` + case-insensitive) → `Math.floorMod(category.id().hashCode(), 6)`, altrimenti `Math.floorMod(name.strip().toLowerCase(Locale.ROOT).hashCode(), 6)`; nome vuoto/null → 5 (sabbia ombra, "senza categoria").
  - `record FinanceSlices.Slice(long cents, int colorIndex)`.
  - `FinanceSlices.byCategory(Map<String, Long> amounts, ToIntFunction<String> color) -> List<Slice>` (ordine per importo decrescente, solo > 0).
  - `FinanceSlices.daily(List<Transaction> month, YearMonth ym, ToIntFunction<String> color) -> List<List<Slice>>` (un elenco per giorno del mese; solo `isExpense() && !isSplitLeg()`; una slice per categoria presente quel giorno, ordinate per indice colore).
  - `FinanceChart.setCategoryBlocks(List<FinanceSlices.Slice>)`, `FinanceChart.setDailyStacks(List<List<FinanceSlices.Slice>>, int todayIndex)` (−1 se il mese mostrato non è il corrente).
- Consumes: `Palette.category(int, boolean)` (Task 2).

- [ ] **Step 1: test che falliscono**
  - `CategoryColorsTest`: stessa categoria → stesso indice anche se cambia l'ordine per importo; categoria esistente rinominata solo nelle maiuscole/spazi (" cibo ") → stesso indice di "Cibo"; nome sconosciuto → indice in 0..5 stabile; `null`/"" → 5.
  - `FinanceSlicesTest`: per un mese con spese in 3 categorie su 2 giorni, uno split leg e un'entrata: la somma delle slice di ogni giorno = il valore che dava `dailyExpenses` per quel giorno; split leg ed entrata esclusi; giorni senza spese → lista vuota; `byCategory` ordinato decrescente e senza zeri.
- [ ] **Step 2:** FAIL.
- [ ] **Step 3:** implementare; `FinanceScreen.refresh` usa `setDailyStacks(FinanceSlices.daily(...), today)` e `setCategoryBlocks(FinanceSlices.byCategory(...))`; `categoryRow` riceve l'indice da `CategoryColors` (non più `i`) e mostra puntino, nome, percentuale in `.category-pct`, importo; striscia alta 10 px con 3 px tra i segmenti; giorno corrente con contorno 1 px `-fx-text-secondary`, niente colore extra. Rimuovere `dailyExpenses` se non più usato. Aggiornare il javadoc di `Category` con la nuova regola.
- [ ] **Step 4:** test nuovi + `FinanceUiTest` + `SearchFinanceUiTest` + suite verdi.
- [ ] **Step 5:** commit `Colour finance by category, not by rank`.

### Task 6: Schermate — Note, Cerca, Editor, Finanze, Impostazioni

**Files:**
- Modify: `thot-style.css` (sezioni delle schermate)
- Modify: `thot-ui/src/main/java/app/thot/ui/screens/EditorScreen.java:90-120` solo per classi/aspetto (stato "Salvato" come puntino + testo, `.save-dot`)
- Modify: `thot-ui/src/main/java/app/thot/ui/editor/FormatBar.java:76-96` solo se le icone non sono già `LineIcon` 18–20 px

- [ ] **Step 1:** CSS secondo la spec (§ Componenti): titoli pagina Inter 600 24 px; editor senza bordo, barra con titolo Inter 500 14 px e stato; `.md-h1` serif 30 px (phone) / 38 px (`.bp-desktop`); checklist 20 px raggio 6; barra formattazione piatta `-fx-bg-surface`; finanze: saldo Inter 600 40 px (Thot Figures), entrate/uscite in riga, sezioni come righe senza card annidate; impostazioni a righe.
- [ ] **Step 2:** screenshot `ScreensUiTest` (entrambi i temi, telefono/tablet/desktop) accanto ai mockup; `impeccable` polish; correggere fino a corrispondenza.
- [ ] **Step 3:** suite verde.
- [ ] **Step 4:** commit `Restyle notes, editor, finance and settings`.

### Task 7: "+" fluttuante e barra in basso a 4 voci

**Files:**
- Modify: `thot-ui/src/main/java/app/thot/ui/app/AppShell.java:101-182,368-385` (costruzione, `applyChrome`)
- Modify: `thot-style.css` (`.fab`, `.has-fab` padding inferiore 96 px su `.notes-list`, `.finance-monthly-scroll`, risultati di ricerca)
- Test: `thot-ui/src/test/java/app/thot/ui/FabUiTest.java`; verificare `ThotEditorUiTest` (cita `nav-item-primary`)

**Interfaces:**
- Produces: in `AppShell` un `Button fab` con classi `nav-item-primary`, `fab`, id `fab-new`, che chiama `showCreateSheet()`; `AppShell` aggiunge/toglie `has-fab` sulla radice.

- [ ] **Step 1: test che falliscono** — `FabUiTest` a 400×800 con 30 note:
  - `bottomBarHasFourItems()`: `.bottom-nav` ha 4 figli `Button`, nessuno `nav-item-primary`.
  - `fabOpensTheCreateSheet()`: `#fab-new` visibile su Note; click → si apre il foglio con le voci "nav.newNote" (e "nav.newTransaction" se le finanze sono attive).
  - `fabOnlyOnMainScreens()`: visibile su Note, Cerca, Finanze; non su editor, impostazioni, blocco.
  - `lastRowStaysReachable()`: scrollare l'elenco in fondo; i bounds in scena del `#note-more` dell'ultima cella non intersecano quelli di `#fab-new`.
  - `noFabOnDesktop()`: a 1280×800 `#fab-new` non visibile.
- [ ] **Step 2:** FAIL.
- [ ] **Step 3:** togliere `bottomCreate` dalla barra; `fab` in un `StackPane` sopra `frame` (in `getChildren()` prima di `lockHost` e `overlays`, così blocco e overlay restano sopra), `StackPane.setAlignment(BOTTOM_RIGHT)`, margini 20 px e 20 px + altezza barra; visibilità calcolata in `applyChrome()` = `nav && !desktop && route ∈ {NOTES, SEARCH, FINANCE}`.
- [ ] **Step 4:** test + suite verdi (se `ThotEditorUiTest` cercava il "+" nella barra, puntarlo a `#fab-new` mantenendo la stessa asserzione).
- [ ] **Step 5:** commit `Float the new button over the phone screens`.

### Task 8: Desktop a tre colonne

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/app/DesktopWorkspace.java`
- Modify: `thot-ui/src/main/java/app/thot/ui/app/AppShell.java` (`buildNavigation`, `activate`, `applyChrome`, `applyBreakpoint`, `openNote`/`showNoteFile`, `leaveEditor`, `noteDeleted`, `goBack`, `updateNavState`)
- Modify: `screens/EditorScreen.java` (`applyBreakpoint`: `editor-back` nascosto su DESKTOP), `screens/NotesScreen.java` (`setCompact(boolean)`: albero sovrapposto all'elenco come su telefono)
- Modify: `thot-style.css` (`.desktop-sidebar`, `.workspace-list`, `.workspace-detail`, `.workspace-empty`, riga aperta)
- Test: `thot-ui/src/test/java/app/thot/ui/ThreeColumnUiTest.java`; adeguare solo i test che a ≥ 1025 px asseriscono che l'editor sostituisce l'elenco (`grep -rn "new Scene(shell, 1[0-9][0-9][0-9]" thot-ui/src/test` → oggi `VaultTreeUiTest`, `SearchFinanceUiTest`; leggerli prima)

**Interfaces:**
- Produces: `DesktopWorkspace extends HBox` con `setList(Node)`, `setDetail(Node)`, `showEmpty()`, `setFull(Node)`, `listWidth = 340`. In `AppShell`: campo `Route listRoute` (NOTES o SEARCH) che resta nella colonna 2 mentre l'editor è nella 3; `boolean threeColumns()` = `breakpoint == DESKTOP && context.hasVault() && !context.isLocked()`.
- Comportamento (dalla spec § Desktop a tre colonne): colonna 1 barra laterale 232 px (logo `thot-64`, nome vault + numero note, "Nuova" → `showCreateSheet()`, Note, Cerca con `Ctrl K`, Finanze, Albero, Grafo, Impostazioni in fondo) al posto del `nav-rail`; Note/Cerca → colonna 2, editor o stato vuoto in colonna 3; **Grafo, Finanze, Impostazioni, Nuovo vault, Welcome → colonne 2+3** (`setFull`; scelta del piano: il grafo in 340 px non si legge); Albero → `toggleTree()` di `NotesScreen` in modalità compatta dentro la colonna 2; tornando a Note da una schermata piena, colonna 3 ritrova la nota aperta. Ciclo di vita: una schermata riceve `onShown` quando entra in una colonna e `onHidden` quando ne esce; editor e lista possono essere entrambi "mostrati". `currentRoute` = EDITOR quando il focus è sull'editor, così scorciatoie, titolo finestra e salvataggio funzionano come oggi.

- [ ] **Step 1: test che falliscono** — `ThreeColumnUiTest`, scena 1280×800, vault con `A.md`, `B.md`, `cartella/C.md`:
  - `openingANoteKeepsTheList()`: click su "A" → `.notes-list` e l'editor di A entrambi visibili; titolo finestra "A — Thot".
  - `switchingNoteSavesThePrevious()`: aprire A, scrivere "ciao" nell'editor, click su B → `Files.readString(A.md)` contiene "ciao" (dopo `WaitForAsyncUtils`); editor mostra B.
  - `deletingTheOpenNoteShowsEmpty()`: aprire A, cancellarla da `NoteActions` della sua cella → `.workspace-empty` visibile, elenco visibile, nessuna eccezione.
  - `renamingTheOpenNoteUpdatesTitle()`: rinominare A in "A2" → titolo editor e finestra "A2".
  - `financeTakesBothColumnsAndBackRestoresNote()`: aprire B, click Finanze → `.notes-list` non visibile; click Note → elenco + editor di B.
  - `resizeAcrossDesktopBreakpoint()`: aprire B a 1280; `stage.setWidth(800)` → editor a schermo pieno, `.bottom-nav` visibile; `stage.setWidth(1280)` → tre colonne, editor ancora su B; contenuto di B su disco invariato.
  - `sidebarHasTheSameActions()`: la barra laterale contiene Nuova, Note, Cerca, Finanze, Albero, Grafo, Impostazioni (per testo i18n) e "Nuova" apre il foglio di creazione.
  - `escapeFromEditorFocusesTheList()`: con l'editor a fuoco, `Esc` → focus su `.notes-list`, nota ancora aperta.
- [ ] **Step 2:** FAIL.
- [ ] **Step 3:** implementare `DesktopWorkspace` e il ramo `threeColumns()` in `activate`/`showNoteFile`/`leaveEditor`/`noteDeleted` (al posto di `showNotes()` → `workspace.showEmpty()` restando sull'elenco) e `applyBreakpoint` (riposiziona lista ed editor senza ricrearli né chiudere la sessione); sotto 1025 px il percorso di oggi resta identico.
- [ ] **Step 4:** test nuovi + `BackNavigationUiTest`, `VaultTreeUiTest`, `SearchFinanceUiTest`, `LiveShellUiTest`, `AutoLockUiTest`, `ProtectionUiTest` + suite verdi.
- [ ] **Step 5:** `ponytail-review` sul diff di `AppShell` (è la parte più rischiosa); correggere.
- [ ] **Step 6:** commit `Show the list and the note side by side on the desktop`.

### Task 9: Blocco e splash

**Files:**
- Modify: `screens/LockScreen.java` (badge → `ImageView` id `lock-logo` da `/app/thot/ui/icons/thot-128.png`, 96 px), `screens/SplashScreen.java` (logo al posto di parola e blocchi; dissolvenza 300 ms; `TOTAL_MS` 900; con movimento ridotto logo fermo 600 ms)
- Modify: `thot-style.css` (`.lock-*`, `.splash-*`)
- Test: estendere `ProtectionUiTest` o nuovo `LockLookUiTest`: `#lock-logo` presente e visibile da bloccato; `#lock-unlock`, `#lock-biometric` (se abilitato) invariati.

- [ ] **Step 1:** test che fallisce (`#lock-logo` assente).
- [ ] **Step 2:** FAIL.
- [ ] **Step 3:** implementare. Il campo PIN e il pulsante Sblocca restano (il tastierino del mockup non viene aggiunto: cambierebbe l'interazione); stile: campo grande centrato senza bordo pesante, puntini via `-fx-font-size`, pulsante pieno.
- [ ] **Step 4:** test + `ThotBrandingTest` + suite verdi; screenshot del blocco nei due temi.
- [ ] **Step 5:** commit `Put the stele on the lock screen and the greeting`.

### Task 10: Velocità, Android, documenti, verifica finale

**Files:**
- Modify: secondo la misura (vedi passi)
- Modify: `docs/ARCHITECTURE.md:154-180`, `README.md:8-16,88-95`, `docs/screenshots/README.md`
- Modify: `docs/superpowers/plans/2026-11-27-granito-sabbia-tempi.md`

- [ ] **Step 1:** Rimisurare come nel Task 0 (stesso vault, 5 prove). Se un tempo è peggiorato, trovare la causa con i marcatori di `StartupTiming` e correggerla prima di proseguire.
- [ ] **Step 2:** Dai marcatori, prendere le tre voci più costose di `first-frame` e di `close-request → stopped`. Per ciascuna, un cambio a parte che non cambia il comportamento (candidati da verificare con la misura, non da applicare alla cieca: caricamento di `NotoEmoji-Regular.ttf` solo quando serve su desktop, schermate costruite prima di essere visibili, lavoro sincrono in `openVaultFolder`, attese di thread in `shutdown`/`context.close()`), misurato prima e dopo, un commit ciascuno. Fermarsi se il guadagno è < 5% della mediana.
- [ ] **Step 3:** Android: build (`scripts/package-android.sh`), installazione su dispositivo, controllo dell'icona nel launcher (normale, a tema monocromatica, maschere diverse) e dello screenshot `phone-11-app-info-logo.png` rifatto; poi controllo a occhio di Note, Editor (titolo con emoji), Finanze, Blocco nei due temi; `TotalTime` come nel Task 0. Eseguire le skill `android-permissions-security` e `android-intent-security` sul manifest generato e `play-policy-insights` sull'APK: riportare i risultati, non correggere nulla di funzionale senza chiedere.
- [ ] **Step 4:** Aggiornare i documenti (niente Silkscreen, serif solo `.md-h1`, colori per cartella/categoria, tre colonne, "+" fluttuante, `Palette` come unica fonte dei colori Java) e la tabella "dopo" dei tempi.
- [ ] **Step 5:** Suite completa verde; `code-review` sul branch; screenshot finali di `ScreensUiTest` accanto ai mockup; `impeccable` audit finale.
- [ ] **Step 6:** commit `Document the granite and sand look and its timings`.

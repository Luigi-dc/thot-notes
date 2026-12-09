# Pillola di vetro: la barra in basso dell'app mobile (piano)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** sull'app mobile, la barra in basso a tutta larghezza e il pulsante flottante lasciano il posto a una pillola sospesa di vetro sfocato. Le voci sono Note · Cerca · **+** · Finanze · Impostazioni, e il + sta sempre al centro dello schermo.

**Architecture:**
- **`GlassPill`** è un nodo autonomo che disegna la pillola, in vetro semplice.
- **`GlassBackdrop`** le dà la sfocatura: a ogni pulse dopo il layout controlla una "firma" di quello che sta sotto la pillola (scorrimenti, schermata, tema, dimensioni). Solo se la firma cambia fa uno snapshot a ¼ di `screenHost`, limitato al rettangolo della pillola, e lo sfoca con `BoxBlur`.
- **`FrameBudget`** misura il costo e decide il ripiego.
- **`AppShell`** usa la pillola solo quando `Platform.isMobile()`. Il desktop resta com'è.

**Tech Stack:** Java 21, JavaFX 21, JUnit 5, TestFX/Monocle; Gluon (GraalVM) per l'APK.

**Spec:** `docs/superpowers/specs/2026-12-04-pillola-vetro-design.md` (approvata). Mockup di riferimento, non nel repo: `.superpowers/brainstorm/7973-1796400406/content/app-tour.html`.

**Cosa c'è già e va riusato:**
- `AppShell`: `buildNavigation`, `navButton`, `navButtons`/`updateNavState`, `applyChrome`, `updateFloatingInsets`, `showCreateSheet`, `applyFinanceVisibility`, `applyProtectionSettings`. La classe `has-fab` e le sue regole CSS servono a dare spazio in fondo alle liste.
- `Platform.isMobile()`, cioè la proprietà di sistema `thot.mobile`.
- `AndroidImeInsets.keyboardHeight()`.
- `AndroidVisibility`: oggi ha un solo listener, usato da `SyncController`.
- `AppSettings.getBoolean`/`setBoolean`.
- `SettingsScreen.row(key, hintKey, control)` e `registerFilter`.
- I file-ponte scritti da `MainActivity` attraverso le patch di `scripts/package-android.sh` (`thotWriteAppVisible`).

## Global Constraints

- **Solo mobile:** tutto passa da `Platform.isMobile()`. Su desktop, anche in finestra stretta, restano `bottomNav` e `fab` come oggi, e i loro test esistenti (`FabUiTest`) passano senza modifiche.
- **Pillola:** alta 62, a 22 dal fondo, centrata, del tutto arrotondata.
  - Voci da 56×48 con icona 22, **senza etichette** (`ContentDisplay.GRAPHIC_ONLY`). Restano `accessibleText` e tooltip.
  - Voce attiva: fondo con il colore del testo al 12 % in tema scuro e al 9 % in tema chiaro.
- **+ "sabbia velata":** cerchio da 50, fondo accent al 20 %, bordo 1 px accent al 35 %, glifo `-fx-accent`. Niente riempimento pieno e niente ombra.
- **Vetro forte:** sfocatura 32 (cioè `BoxBlur` 8×8 con 3 iterazioni sull'immagine a ¼), tinta `-fx-bg-surface` al 30 %, saturazione 1.5×, bordo 1 px del colore del testo all'11 %, ombra morbida sotto. **Vetro semplice** (il ripiego): stessa pillola, tinta all'86 %, nessuna immagine.
- **Pillola sempre simmetrica e centrata, + al centro:** con Finanze nascoste, al loro posto c'è **Grafo** (`#pill-graph`, `Route.GRAPH`, icona `SHARE_2`). Scelta dell'utente del 2026-12-04, che sostituisce la pillola asimmetrica.
- **Visibilità:**
  - la pillola c'è dove oggi c'è la barra (`Screen.showNavigation(breakpoint)`);
  - sparisce con la tastiera aperta (`keyboardHeight() > 0`);
  - nell'editor del tablet c'è, ma sempre in vetro semplice.
- **Il + apre `showCreateSheet()`** ovunque, anche in Impostazioni.
- **Impostazione "Effetto vetro"** in Aspetto, solo su mobile, accesa di default. **Nessuna etichetta "NUOVO".**
  - Chiavi: `glass.effect` (default `true`) e `glass.slowDevice` (default `false`).
  - Testi it: `settings.glassEffect=Effetto vetro`, `settings.glassEffectHint=Sfoca ciò che scorre sotto la barra. Spento: vetro semplice, consuma meno.`
  - Testi en: `settings.glassEffect=Glass effect`, `settings.glassEffectHint=Blurs what scrolls under the bar. Off: plain glass, uses less battery.`
- **Ripiego misurato:** se la mediana delle ultime 30 misure supera 4 ms, si passa al vetro semplice per la sessione e si salva `glass.slowDevice=true`. Riaccendere "Effetto vetro" a mano azzera `glass.slowDevice`.
- **Vetro semplice senza snapshot anche:** con il risparmio energetico di Android attivo, con l'app in background e con l'app bloccata.
- **Test UI solo headless:** `env -u DISPLAY -u WAYLAND_DISPLAY mvn -pl thot-ui test -Dtest='<classi>' -DargLine='-Dtestfx.robot=glass -Dtestfx.headless=true -Dprism.order=sw -Dprism.text=t2k -Dglass.platform=Monocle -Dmonocle.platform=Headless -Djava.awt.headless=true'`, un solo processo alla volta. Le classi di test che vogliono il mobile impostano `System.setProperty("thot.mobile","true")` in `@Start`, prima di creare `AppShell`, e lo ripristinano in `@Stop`, come in `AndroidPermissionsTest`.
- **APK:** `GRAALVM_HOME=$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final ANDROID_HOME=$HOME/android-sdk ANDROID_SDK=$HOME/android-sdk ANDROID_NDK=$HOME/android-sdk/ndk/25.2.9519653 MVN=$HOME/.sdkman/candidates/maven/3.8.8/bin/mvn ./scripts/package-android.sh`, poi `~/android-sdk/platform-tools/adb install -r dist/Thot-<versione>-debug.apk`.

## Review Focus

1. **Rotazione o cambio di larghezza** da telefono a tablet con la pillola visibile: il + resta al centro e il rettangolo dello snapshot segue la pillola. Test nel Task 2 (`plusStaysCentredAcrossBreakpoints`) e nel Task 3 (`resizeRedrawsBackdrop`).
2. **Cambio di tema** con la pillola visibile: lo sfondo sfocato si rifà, altrimenti resterebbe granito su sabbia. Test nel Task 3 (`themeChangeRedrawsBackdrop`).
3. **Lista vuota o più corta dello schermo** (vault con 0 note): niente eccezioni e snapshot del solo fondo. Test nel Task 3 (`emptyListDrawsWithoutError`).
4. **Blocco o app in background durante uno scorrimento a inerzia:** nessuno snapshot finché è nascosta o bloccata, e uno solo al ritorno. Test nel Task 4 (`noSnapshotWhileLockedOrHidden`).
5. **Menu + aperto sopra la pillola:** il velo dell'overlay non entra nello snapshot (si fotografa solo `screenHost`), e chiudendo il menu non resta nessuna velatura nella pillola. Test nel Task 3 (`overlaysAreNotInTheBackdrop`).

---

### Task 1: `GlassPill`, la pillola in vetro semplice

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/nav/GlassPill.java`
- Modify: `thot-ui/src/main/resources/app/thot/ui/theme/thot-style.css` (sezione "Bars")
- Test: `thot-ui/src/test/java/app/thot/ui/GlassPillTest.java`

**Interfaces:**
- Produces:
  - `public final class GlassPill extends StackPane`, con id `glass-pill` e style class `glass-pill`. I figli, dal basso: `backdrop` (`ImageView`, vuota in questo task), `tint` (`Region`, classe `glass-pill-tint`), `row` (`HBox`).
  - `GlassPill(List<Button> left, Button plus, List<Button> right)`. `left` sono Note e Cerca, `right` sono Finanze e Impostazioni. Il + riceve la classe `pill-plus` e l'id `pill-new`. Le altre voci ricevono `pill-item` e `ContentDisplay.GRAPHIC_ONLY`.
  - `double plusCentreOffset()`: quanto il centro del + dista dal centro della pillola. È positivo se il + sta a destra e tiene conto solo delle voci `managed`.
  - `ImageView backdrop()`
  - `void setPlain(boolean plain)`: aggiunge o toglie la classe `plain`. Con `plain` la tinta è all'86 % e il backdrop è nascosto.
  - `boolean isPlain()`

- [ ] **Step 1: test che falliscono** in `GlassPillTest`. Pillola isolata in una `Scene` 400×800 con `thot-theme.css` e `thot-style.css`.
  - `itemsShowIconsOnly`: ogni `pill-item` ha `getContentDisplay()==GRAPHIC_ONLY` e `getAccessibleText()` non vuoto.
  - `pillGeometry`: altezza 62±0.5. Ogni `pill-item` è 56×48. `pill-new` è 50×50.
  - `plusIsCentredWithFiveItems`: con 2+2 voci, `plusCentreOffset()` vale 0±0.5.
  - `plusOffsetWithFinanceHidden`: con la prima voce di `right` non `managed`, `plusCentreOffset()` vale 29±1, cioè (56+2)/2.
  - `plainHidesBackdrop`: `setPlain(true)` rende `backdrop().isVisible()==false` e la tinta ha opacità di fondo ≥ 0.85. `setPlain(false)` la riporta a 0.30±0.01.
- [ ] **Step 2:** comando headless con `-Dtest=GlassPillTest`. Atteso: FAIL perché la classe non esiste.
- [ ] **Step 3:** implementare `GlassPill` e le regole CSS `.glass-pill`, `.glass-pill-tint`, `.glass-pill.plain .glass-pill-tint`, `.pill-item`, `.pill-item.active`, `.pill-plus`, con i valori dei Global Constraints in tutti e due i temi. Il clip del `backdrop` è un `Rectangle` con `arcWidth/arcHeight` pari all'altezza, legato alla dimensione della pillola. In `thot-style.css` mancano i token con alfa: aggiungerne di precomputati accanto a `-fx-bg-surface` (`-fx-glass-tint`, `-fx-glass-tint-plain`, `-fx-glass-edge`, `-fx-plus-veil`, `-fx-plus-edge`) per tutti e due i temi, e i gemelli in `Palette` se `PaletteTest` li richiede.
- [ ] **Step 4:** stesso comando. Atteso: PASS, e anche `PaletteTest` passa.
- [ ] **Step 5: commit** `git commit -m "A glass pill: four places and a veiled + in the middle"`.

### Task 2: `AppShell` usa la pillola su mobile

**Files:**
- Modify: `thot-ui/src/main/java/app/thot/ui/app/AppShell.java` (`buildNavigation`, `buildFab`, `applyChrome`, `updateFloatingInsets`, `applyFinanceVisibility`)
- Modify: `thot-ui/src/main/resources/app/thot/ui/theme/thot-style.css` (le regole `.has-fab …` valgono anche per `.has-pill …`)
- Test: `thot-ui/src/test/java/app/thot/ui/GlassPillUiTest.java`

**Interfaces:**
- Consumes: `GlassPill` (Task 1).
- Produces:
  - In `AppShell`: il campo `private GlassPill pill`, `null` su desktop.
  - `boolean pillShown()`, package-private o pubblico per i test.
  - `void refreshPill()`, che ricalcola visibilità, modalità vetro e posizione. Viene chiamato da `applyChrome`, da `applyFinanceVisibility` e dal listener di `keyboardHeight()`.
  - La classe di stile `has-pill` sulla radice quando la pillola è visibile.

- [ ] **Step 1: test che falliscono** in `GlassPillUiTest`. Setup come `FabUiTest`, con `thot.mobile=true` e 30 note.
  - `pillReplacesBarAndFabOnMobile`: `#glass-pill` è visibile. `.bottom-nav` e `#fab-new` non sono visibili. `frame.getBottom()==null`, cioè il contenuto scorre sotto la pillola.
  - `plusOpensTheCreateSheet`: un clic su `#pill-new` apre il foglio con "New note".
  - `plusStaysCentredAcrossBreakpoints`: con finestra a 400 e poi a 800, il centro di `#pill-new` in coordinate di scena è a `larghezza/2 ± 1`.
  - `plusStaysCentredWithFinanceHidden`: dopo `context.setFinanceVisible(false)` e `applyProtectionSettings()`, il centro di `#pill-new` è ancora a `larghezza/2 ± 1`, e nella pillola ci sono 3 `pill-item` visibili.
  - `hiddenInPhoneEditorShownInTabletEditor`: aprendo una nota a 400 la pillola non è visibile. A 800 è visibile e `isPlain()==true`.
  - `hidesWhileKeyboardIsOpen`: un setter per test di `AndroidImeInsets` (aggiungere `static void setKeyboardHeightForTest(double)`) porta l'altezza a 300, e la pillola non è visibile. A 0 torna visibile.
  - `lastRowStaysReachable`: come in `FabUiTest.lastRowStaysReachable`, ma con `has-pill`. L'ultima riga della lista, scorsa in fondo, finisce sopra il bordo alto della pillola.
  - `toastsRiseAboveThePill`: un toast mostrato ha il bordo basso sopra il bordo alto della pillola.
  - `desktopKeepsTheBar`: con `thot.mobile` non impostata, `#glass-pill` non esiste e `.bottom-nav` è visibile a 400.
- [ ] **Step 2:** comando headless con `-Dtest=GlassPillUiTest`. Atteso: FAIL.
- [ ] **Step 3: implementare.**
  - Su mobile si costruiscono le voci della pillola con `navButton(...)`, così finiscono in `navButtons` e `updateNavState` le accende.
  - Il + è un `Button` nuovo con `setOnAction(e -> showCreateSheet())`.
  - La pillola si aggiunge ai figli della radice tra `frame` e `fab` con `StackPane.setAlignment(pill, BOTTOM_CENTER)` e un margine basso di 22. Su mobile non si chiama `frame.setBottom(bottomNav)`.
  - `translateX = -plusCentreOffset()`, ricalcolato quando cambia la larghezza della pillola.
  - `pillShown = nav && !desktop && !locked && keyboardHeight==0`. `setPlain(true)` se `currentRoute == EDITOR`, altrimenti la decide il Task 4 (per ora `false`).
  - `updateFloatingInsets` usa 22+62 come altezza della barra quando c'è la pillola.
- [ ] **Step 4:** comando headless con `-Dtest='GlassPillUiTest,FabUiTest'`. Atteso: PASS tutti e due.
- [ ] **Step 5: commit** `git commit -m "On a phone or tablet the bar is a floating pill with the + in the middle"`.

### Task 3: `GlassBackdrop`, la sfocatura che si rifà solo quando serve

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/nav/GlassBackdrop.java`
- Modify: `AppShell.java` (crea e collega il backdrop alla pillola)
- Test: `thot-ui/src/test/java/app/thot/ui/GlassBackdropUiTest.java`

**Interfaces:**
- Consumes: `GlassPill.backdrop()`, `GlassPill.isPlain()`, `AppShell.screenHost`.
- Produces:
  - `public final class GlassBackdrop`, con `GlassBackdrop(GlassPill pill, Region source, Supplier<String> theme)`.
  - `void install(Scene scene)`, che registra un `Scene.addPostLayoutPulseListener`, e `void uninstall()`.
  - `void invalidate()`, che forza un nuovo disegno al prossimo pulse.
  - `int snapshotsTaken()` e `WritableImage image()`, per i test.
  - `void setTimingListener(LongConsumer nanos)`: riceve la durata di ogni snapshot e la usa il Task 4.

- [ ] **Step 1: test che falliscono** in `GlassBackdropUiTest`. Setup mobile come nel Task 2.
  - `stillListTakesNoSnapshots`: dopo l'avvio e due `waitForFxEvents`, si legge `n = snapshotsTaken()`. Dopo altri 500 ms senza input, il valore è ancora `n`.
  - `scrollTakesASnapshot`: scorrendo `#notes-list` di 10 righe, `snapshotsTaken()` cresce.
  - `snapshotIsQuarterSizeAndReused`: `image().getWidth()` vale circa `(larghezza pillola + 2·32)/4` ±2. Lo stesso oggetto `image()` è identico (`assertSame`) prima e dopo uno scorrimento.
  - `plainTakesNoSnapshots`: con `pill.setPlain(true)` e uno scorrimento, il contatore non cambia.
  - `themeChangeRedrawsBackdrop`: passando da `theme=dark` a `light` con `ThemeManager.apply`, il contatore cresce e il pixel centrale di `image()` ha luminanza > 0.6.
  - `resizeRedrawsBackdrop`: passando da 400 a 800 di larghezza, il contatore cresce e la larghezza di `image()` segue la nuova pillola.
  - `emptyListDrawsWithoutError`: un vault vuoto si avvia senza eccezioni (handler sul thread FX) e fa almeno 1 snapshot.
  - `overlaysAreNotInTheBackdrop`: con il foglio del + aperto, il pixel centrale di `image()` ha luminanza uguale ±0.05 a quella che aveva prima di aprirlo.
- [ ] **Step 2:** comando headless con `-Dtest=GlassBackdropUiTest`. Atteso: FAIL.
- [ ] **Step 3: implementare.**
  - **Firma** = valori di tutte le `.scroll-bar` sotto `source` (la lista si mette in cache e si rilegge a ogni `invalidate()` o cambio di schermata), larghezza e altezza di `source`, `theme.get()`, bounds della pillola in coordinate di `source`. Se la firma non cambia e non c'è stato un `invalidate()`, non si fa niente. Questo evita il ciclo snapshot → immagine sporca → pulse → snapshot.
  - **Snapshot:** `source.snapshot(params, image)` con `Scale(0.25, 0.25)`. Il viewport è il rettangolo della pillola allargato di 32 per lato, moltiplicato per 0.25. Il fill è il colore `-fx-bg-app` del tema.
  - **Immagine:** si riusa la `WritableImage` e se ne crea una nuova solo quando cambia la dimensione. La `ImageView` ha `fitWidth/fitHeight` pari alla pillola più i margini, `setSmooth(true)`, `translate` di -32, effetto `BoxBlur(8, 8, 3)` dentro un `ColorAdjust(saturation 0.5)`.
  - **Momento del lavoro:** dentro il listener del pulse, se uno snapshot sincrono lì crea problemi, con un `Platform.runLater`. Va misurato col tempo in nanosecondi e passato al timing listener.
  - **Wiring:** `AppShell` chiama `invalidate()` a ogni `place(...)` o cambio di schermata e quando cambia il tema.
  - **Contatore di debug:** con la proprietà di sistema `thot.glass.debug=true`, sopra la pillola compare una piccola `Label` (id `glass-debug`) con la mediana in ms delle ultime 30 misure. Senza la proprietà la `Label` non esiste.
- [ ] **Step 4:** comando headless con `-Dtest='GlassBackdropUiTest,GlassPillUiTest'`. Atteso: PASS.
- [ ] **Step 5: commit** `git commit -m "The pill blurs what lies under it, and only when that changes"`.
- [ ] **Step 6: misura sul telefono, prima del Task 4** (è il prototipo di misura della spec). Costruire l'APK con `-Dthot.glass.debug=true` (passato come le altre proprietà di avvio del launcher mobile) e installarlo. L'utente scorre Note, Finanze e Impostazioni e legge la mediana. Va annotata nel piano, accanto a questo step.
  - Se è molto sotto i 4 ms, il budget del Task 4 resta 4 ms.
  - Se è vicina o sopra, il budget diventa 1,5× la mediana.
  - Se l'aspetto o la fluidità non convincono l'utente, ci si ferma e si torna alla spec.

### Task 4: ripiego misurato, risparmio energetico, background e blocco

**Files:**
- Create: `thot-ui/src/main/java/app/thot/ui/nav/FrameBudget.java`
- Create: `thot-ui/src/main/java/app/thot/ui/platform/AndroidPowerSave.java`
- Modify: `thot-ui/src/main/java/app/thot/ui/platform/AndroidVisibility.java` (aggiunge una proprietà osservabile, `setListener` resta)
- Modify: `thot-core/src/main/java/app/thot/core/settings/AppSettings.java`
- Modify: `AppShell.java` (`refreshPill` decide `plain`)
- Test: `thot-ui/src/test/java/app/thot/ui/FrameBudgetTest.java`, `thot-core/src/test/java/app/thot/core/settings/AppSettingsGlassTest.java`, più dei casi in `GlassBackdropUiTest`

**Interfaces:**
- Produces:
  - `final class FrameBudget`, con `FrameBudget(int window, long budgetNanos)`. Il budget è quello deciso nello Step 6 del Task 3. `boolean record(long nanos)` restituisce `true` la prima volta che, con la finestra piena, la mediana supera il budget. `boolean exceeded()`. Valori di produzione: `new FrameBudget(30, 4_000_000)`.
  - `AppSettings`: `boolean glassEffect()` (default true), `void setGlassEffect(boolean on)` (accenderlo azzera `glass.slowDevice`), `boolean glassSlowDevice()`, `void setGlassSlowDevice(boolean slow)`.
  - `AndroidPowerSave`: `static ReadOnlyBooleanProperty powerSave()` legge ogni secondo `files/thot_power_save.txt` (`"on"`/`"off"`), solo su mobile. `static void install()`, `static void setForTest(boolean)`.
  - `AndroidVisibility.hidden()`, di tipo `ReadOnlyBooleanProperty`, aggiornata dove oggi si chiama il listener. `static void setHiddenForTest(boolean)`.
  - In `AppShell`: `plain = route == EDITOR || !settings.glassEffect() || settings.glassSlowDevice() || budgetExceeded || powerSave || hidden || locked`. Il backdrop non fa snapshot quando `plain` è vero, che è già coperto dal Task 3.

- [ ] **Step 1: test che falliscono.**
  - `FrameBudgetTest.quietUnderBudget`: 30 valori da 2 ms danno sempre `false`.
  - `FrameBudgetTest.tripsOnceOverBudget`: 30 valori da 6 ms danno `true` una volta sola, al trentesimo, e poi `false`, con `exceeded()` vero.
  - `FrameBudgetTest.medianIgnoresSpikes`: 28 valori da 2 ms e 2 da 50 ms danno `false`.
  - `AppSettingsGlassTest.defaults`: `glassEffect()` vero e `glassSlowDevice()` falso.
  - `AppSettingsGlassTest.turningOnClearsSlowDevice`: dopo `setGlassSlowDevice(true)` e `setGlassEffect(true)`, `glassSlowDevice()` è falso.
  - `GlassBackdropUiTest.slowDeviceFallsBackAndIsRemembered`: si inietta un timing listener con durate finte da 10 ms (aggiungere a `AppShell` un hook per test che sostituisce le durate misurate), si scorre più di 30 volte, e risultano `isPlain()` vero e `settings.glassSlowDevice()` vero.
  - `GlassBackdropUiTest.powerSaveMakesItPlain`: `AndroidPowerSave.setForTest(true)` rende `isPlain()` vero. Con `false` torna `false`.
  - `GlassBackdropUiTest.noSnapshotWhileLockedOrHidden`: con `AndroidVisibility.setHiddenForTest(true)` e uno scorrimento programmato, il contatore resta fermo. Con `false` c'è al più 1 snapshot in più. Lo stesso vale con `lockApp()` e lo sblocco.
- [ ] **Step 2:** `mvn -pl thot-core test -Dtest=AppSettingsGlassTest`, poi il comando headless con `-Dtest='FrameBudgetTest,GlassBackdropUiTest'`. Atteso: FAIL.
- [ ] **Step 3:** implementare le firme sopra. `AppShell` registra listener su `powerSave()`, su `hidden()` e sul cambio di lock, e ognuno chiama `refreshPill()`. Quando `FrameBudget.record` restituisce vero, si chiama `setGlassSlowDevice(true)` e poi `refreshPill()`. `AndroidPowerSave.install()` si chiama accanto a `AndroidVisibility.install` in `ThotApp`.
- [ ] **Step 4:** stessi comandi. Atteso: PASS.
- [ ] **Step 5: commit** `git commit -m "Plain glass on slow phones, in battery saver, in the background and when locked"`.

### Task 5: "Effetto vetro" nelle Impostazioni

**Files:**
- Modify: `thot-ui/src/main/java/app/thot/ui/screens/SettingsScreen.java` (scheda Aspetto)
- Modify: `thot-ui/src/main/resources/app/thot/ui/i18n/messages_it.properties`, `messages_en.properties`
- Modify: `AppShell.java` (un metodo pubblico `applyGlassSetting()` che chiama `refreshPill()`)
- Test: `thot-ui/src/test/java/app/thot/ui/GlassSettingUiTest.java`

**Interfaces:**
- Consumes: `AppSettings.glassEffect()/setGlassEffect` (Task 4), `AppShell.refreshPill()`.
- Produces: il `CheckBox` con id `settings-glass-effect`.

- [ ] **Step 1: test che falliscono.**
  - `glassRowOnlyOnMobile`: con mobile, `#settings-glass-effect` esiste, è selezionato e la sua riga contiene il testo dell'hint inglese. Senza mobile non esiste.
  - `noNewBadge`: nella scheda Aspetto nessun `Labeled` ha testo "NEW" o "NUOVO".
  - `turningOffMakesThePillPlain`: un clic lo spegne, e risultano `isPlain()` vero e `settings.glassEffect()` falso. Un altro clic lo riaccende, e risultano `isPlain()` falso e `glassSlowDevice()` falso.
  - `searchFindsIt`: con "vetro" (in italiano) nel campo di ricerca delle impostazioni, la scheda Aspetto resta visibile.
- [ ] **Step 2:** comando headless con `-Dtest=GlassSettingUiTest`. Atteso: FAIL.
- [ ] **Step 3:** aggiungere la riga con `row("settings.glassEffect", "settings.glassEffectHint", checkBox)` dopo il tema, solo se `Platform.isMobile()`. Aggiungere `settings.glassEffect` alle chiavi di `registerFilter` della scheda e i testi esatti dei Global Constraints.
- [ ] **Step 4:** stesso comando. Atteso: PASS.
- [ ] **Step 5: commit** `git commit -m "Settings: a switch for the glass effect"`.

### Task 6: Android scrive lo stato del risparmio energetico, e la prova sul telefono

**Files:**
- Modify: `scripts/package-android.sh` (la patch di `MainActivity`)

- [ ] **Step 1:** nella patch di `MainActivity`, accanto a `thotWriteAppVisible`, aggiungere `thotWritePowerSave()`. Scrive `"on"`/`"off"` da `PowerManager.isPowerSaveMode()` in `thot_power_save.txt`, passando da un `.tmp` e da `rename` come per `thot_app_visible.txt`. Va chiamato in `onResume` e da un `BroadcastReceiver` per `PowerManager.ACTION_POWER_SAVE_MODE_CHANGED`, registrato in `onCreate` e tolto in `onDestroy`. La patch deve restare idempotente, con lo stesso stile di guardia `if "…" not in s`.
- [ ] **Step 2:** costruire l'APK con il comando dei Global Constraints. Atteso: `dist/Thot-<versione>-debug.apk` creato. Controllare che il `MainActivity.java` generato in `thot-mobile/target/gluonfx/.../MainActivity.java` contenga `thot_power_save.txt`.
- [ ] **Step 3: prova sul telefono dell'utente.** Installare l'APK. Attivare il risparmio energetico e controllare che la pillola passi al vetro semplice entro circa 1 s, poi disattivarlo e controllare che torni sfocata. Provare anche la tastiera in Cerca, Finanze nascoste e l'interruttore "Effetto vetro".
- [ ] **Step 4: commit** `git commit -m "Android tells Thot when battery saver is on"`.

### Task 7: suite completa

- [ ] **Step 1:** suite `thot-core` e `thot-ui` headless, un solo processo. Atteso: tutto verde, tranne `LiveIndexScrollUiTest.eachWheelTurnOverATableScrollsThePage`, che è già noto come instabile. Ogni altro fallimento va capito e sistemato. Un test esistente si aggiorna solo se codifica un comportamento che la spec cambia, e bisogna dire perché.
- [ ] **Step 2:** aggiornare `docs/QA-CHECKLIST.md` con una voce "Pillola di vetro" che copra: scorrimento, tastiera, Finanze nascoste, editor del tablet, risparmio energetico, interruttore. Poi fare il commit.

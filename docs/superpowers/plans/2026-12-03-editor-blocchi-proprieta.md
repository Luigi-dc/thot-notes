# Editor senza simboli, tappa 5: gli altri blocchi disegnati e le proprietà (piano)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Immagini sole sulla riga, paragrafi con formule, note a piè di pagina e linee orizzontali restano sempre disegnati (mai grezzi sotto il cursore) e si modificano col tocco. Il front matter YAML non si vede più: al suo posto c'è una riga sottile "Proprietà · N" che apre il pannello Info sulla scheda Proprietà.

**Architecture:** Un finder per righe `DrawnBlocks` (core), gemello di `Tables`, trova questi blocchi nel testo attuale, d'accordo con commonmark. L'editor li tratta come le tabelle della tappa 4:
- le loro righe sono nascoste e disegnate;
- il cursore le salta;
- nessuna modifica li taglia o li fonde con il testo vicino, con una verifica sul **risultato** della modifica e non sulla forma dell'intervallo.

Il tocco apre l'azione del blocco: visore, prompt di più righe, selezione della linea, pannello Info.

**Tech Stack:** Java 21, JavaFX 21, RichTextFX 0.11.4, commonmark 0.24 (GFM tables, footnotes, YAML front matter), JUnit 5, TestFX/Monocle.

**Spec:** `docs/superpowers/specs/2026-11-28-editor-senza-simboli-design.md`, sezioni 5, 6 e 7. Le tappe 1-4 sono già sul ramo `granito-sabbia`. Quello che c'è e va riusato:
- `Tables`/`Tables.Span`, con il confronto con commonmark in `TablesTest`;
- in `EditRules`: `refusesTable`, `writeAboveTable`, `writeBelowTable`, `leavesTextBelowAnyTable`, `isHiddenLine`, `snap`/`step`, `writableNear`;
- in `MarkdownTextArea`: `replace` (unico punto di passaggio, con il redirect) e `reading(text)`/`tables(text)` in cache per testo;
- in `MarkdownEditor`: `findIslands` (oggi solo le tabelle nostre restano disegnate sotto il cursore, ME:725), `reconcileGraphics`/`showsAnotherGraphic`, `writeLineBelowFinalBlock`/`writeLineAboveInitialTable`, `insertionPoint()`, `rawReplace`;
- `TouchTextEditing.TAP`/`HANDLED`, `OverlayHost.prompt`/`promptTwo`/`showPanel`/`confirm`, `ImageViewer`, `InfoPanel`.

## Global Constraints

- Il file resta Markdown puro. Aprire una nota, scorrerla o sincronizzarla non ne cambia i byte.
- Lettura, esportazione e Thot web non cambiano: i blocchi si disegnano con `MarkdownReader.renderBlockOf` come oggi.
- **I blocchi "tenuti"** sono solo questi, e solo al primo livello: non dentro liste, citazioni o callout.
  - `IMAGE`: un paragrafo che è solo un'immagine, cioè `Islands.IMAGE_ALONE`.
  - `FORMULA`: un paragrafo con `$…$` o `$$…$$`, come in `Islands.MATH_IN`.
  - `FOOTNOTE`: una definizione `[^x]: …` con le sue righe di continuazione.
  - `RULE`: una linea orizzontale `---`, `***` o `___` (con spazi ammessi) che commonmark legge come `ThematicBreak`.
  - `PROPERTIES`: il front matter chiuso in cima alla nota.
  - Tutto il resto resta come oggi.
- **Invariante:** una riga è nascosta solo se al suo posto c'è un disegno. `DrawnBlocks.find` deve dare gli stessi intervalli di riga di commonmark (con le estensioni dell'editor) su ogni campione dei test. Dove c'è dubbio, il blocco non è tenuto e resta com'è oggi.
- **Mai grezzi:** con i simboli nascosti, un blocco tenuto resta disegnato anche col cursore o la selezione addosso. "Modifica come testo" e la ricerca mostrano tutto grezzo come oggi; una corrispondenza dentro un blocco rivela il blocco intero, come per le tabelle.
- **Cursore:** non si ferma mai su una riga nascosta di un blocco tenuto. Le frecce lo saltano, il tocco su un blocco non sposta il cursore e la tastiera non si apre.
- **Nessuna modifica cambia un blocco tenuto che non copre per intero.** Vale per lettere, incolla, IME, Backspace e Canc ai bordi, unioni di righe e selezioni. Dopo la modifica, il blocco deve essere ritrovato con la stessa sorgente; se non lo è, la modifica viene rifiutata.
  - Il testo scritto sulla riga vuota attaccata a un blocco va su una riga sua, con una riga vuota tra il testo e il blocco, come `writeAboveTable` e `writeBelowTable`.
  - Togliere il blocco intero, cioè una selezione che lo copre, è permesso.
- **Front matter:**
  - Mai scritto né tagliato dall'editor coi simboli nascosti: la verifica sul risultato vale anche qui.
  - La riga "Proprietà · N" (`properties.row`, "Proprietà · %d" / "Properties · %d") sta sulla prima riga del front matter. N è il numero di chiavi di primo livello.
  - Toccarla o cliccarla apre il pannello Info sulla scheda Proprietà (`InfoPanel` indice 3).
  - Il cursore va al primo carattere del corpo. Una nota con solo front matter riceve una riga per scrivere solo su Giù, Ctrl+Fine o tocco sotto (regola della tappa 3), mai all'apertura o alla sincronizzazione.
  - Il calcolo del confine è economico (`---` … `---`/`...`) e non usa SnakeYAML a ogni tasto. N si calcola con `FrontMatterParser.parse` solo quando cambia il testo del front matter.
  - Un front matter non chiuso non è tenuto, e allora non si nasconde nessuna tabella: regola I3 della tappa 4.
- **Tocchi** (PC: clic primario; telefono: `TouchTextEditing`, con la riga ritrovata dalla posizione a schermo):
  - **Immagine:** visore come oggi. Il visore riceve un'azione `image.removeFromNote` ("Rimuovi dalla nota" / "Remove from note"), con conferma, che toglie il paragrafo e una riga vuota adiacente (prima quella dopo) in un passo di annulla. Prima di togliere ritrova il blocco nel testo attuale (stessa sorgente; unica se lo era all'apertura); altrimenti toast `block.changed` ("Il blocco è cambiato nel frattempo" / "The block changed meanwhile") e nulla.
  - **Formula:** prompt di più righe (`formula.edit`, "Formula") col testo del paragrafo.
    - Conferma con testo diverso: riscrive il paragrafo in un `rawReplace`.
    - Testo vuoto: toglie il paragrafo come l'immagine.
    - Stessa verifica `block.changed`.
  - **Nota a piè di pagina:** prompt di più righe (`footnote.edit`, "Nota a piè di pagina") col testo dopo `[^x]: ` (le righe di continuazione senza il rientro). Alla conferma riscrive la definizione, con le righe dopo la prima rientrate di 4 spazi. Vuoto toglie la definizione. Stessa verifica.
  - **Linea orizzontale:** il tocco la seleziona (selezione = la sua riga) e il disegno mostra lo stato selezionato (classe `drawn-selected`). Canc o Backspace tolgono la linea e una riga vuota adiacente in un passo; qualunque altro tasto o tocco la deseleziona.
  - I pezzi interattivi dei disegni (link, rimandi `[^1]`, caselle) restano prioritari, come ora.
- **Barra:** ogni azione che inserisce uno di questi blocchi lo mette in `insertionPoint()`, con una riga vuota prima e dopo se le vicine non sono vuote, e il cursore dopo il blocco; mai nel front matter o nel codice. Le azioni sono: immagine/allegato, formula, linea, nota a piè di pagina, se esistono.
- **Prestazioni:** nessun lavoro O(n) in più per tasto o per movimento del cursore.
  - I blocchi si trovano nella stessa scansione di `InlineMarks.read` e sono in cache per testo, come `tables(text)`. Non si passano a `MarkdownHighlighter.compute` ricalcolandoli.
  - La verifica sul risultato guarda solo le righe vicine alla modifica.
  - `showsAnotherGraphic` resta limitato alle righe visibili.
- Nessuna riflessione nel codice di prodotto (build nativa GluonFX).
- **Test UI solo headless:** `env -u DISPLAY -u WAYLAND_DISPLAY mvn -pl thot-ui test -Dtest='<classi>' -DargLine='-Dtestfx.robot=glass -Dtestfx.headless=true -Dprism.order=sw -Dprism.text=t2k -Dglass.platform=Monocle -Dmonocle.platform=Headless -Djava.awt.headless=true'`, un solo processo alla volta. `LiveIndexScrollUiTest.eachWheelTurnOverATableScrollsThePage` è instabile nella suite intera.
- APK: `GRAALVM_HOME=$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final ANDROID_HOME=$HOME/android-sdk ANDROID_SDK=$HOME/android-sdk ANDROID_NDK=$HOME/android-sdk/ndk/25.2.9519653 MVN=$HOME/.sdkman/candidates/maven/3.8.8/bin/mvn ./scripts/package-android.sh`, poi `~/android-sdk/platform-tools/adb install -r dist/Thot-2.1.0-debug.apk`.

## Review Focus

1. **Testo attaccato a un blocco.** Esempi: una riga scritta subito sopra `---` (diventerebbe un titolo setext), testo sotto un'immagine o una formula (si fonderebbe nel paragrafo), una riga sotto una definizione di nota (continuazione pigra). La regola è la stessa delle tabelle: mai attaccato, il testo va su una riga sua (Task 2).
2. **Blocchi che commonmark non legge come noi.** Esempi: `---` dopo un paragrafo (titolo setext, non linea), `$` isolati e prezzi ("5$ e 10$"), un'immagine con testo dopo, una nota senza testo, front matter non chiuso o con `...`, CRLF, schede. Se l'agreement non è certo, il blocco non è tenuto (Task 1).
3. **Sincronizzazione o modifica mentre un prompt è aperto.** La conferma non deve scrivere sul testo nuovo né su un blocco gemello (Task 4).
4. **Il front matter non deve mai essere toccato.** Né da Backspace all'inizio del corpo, né da Ctrl+Home, né da Su dalla prima riga, né da una selezione che parte dal corpo e sale, né dall'incolla (Task 2, 3).
5. **Telefono:** il tocco su un blocco non apre la tastiera e non sposta il cursore; la tastiera vera, scrivendo vicino a un blocco, non fa riapparire lettere (composizione IME) (Task 2, 5).

---

## File

- Create `thot-core/src/main/java/app/thot/core/markdown/DrawnBlocks.java` e il test `DrawnBlocksTest.java`, con il confronto con commonmark.
- Modify `thot-ui/.../editor/InlineMarks.java` (`Reading.blocks()`, nascosti), `MarkdownHighlighter.java`, `EditRules.java` (regole generiche sui blocchi tenuti), `MarkdownTextArea.java` (`drawnBlocks(text)`), `MarkdownEditor.java` (isole mai rivelate, riga Proprietà, tocchi, barra).
- Modify `thot-ui/.../overlay/OverlayHost.java` (`promptText`), `thot-ui/.../reader/ImageViewer.java` (azione Rimuovi), `thot-ui/.../info/InfoPanel.java` (`showProperties()`), `thot-ui/.../screens/EditorScreen.java` (aggancio), i18n `messages_it.properties`/`messages_en.properties`, CSS (`drawn-selected`, riga Proprietà).
- Test: `DrawnBlocksTest`, `EditRulesTest`, `InlineMarksTest`, nuovo `DrawnBlocksUiTest`, aggiornare `LiveEditorUiTest`/`LiveReadFeaturesUiTest` dove verificano "grezzo sotto il cursore" per questi blocchi.

### Task 1: DrawnBlocks, il finder per righe

**Interfaces:**
- Produces: `enum DrawnBlocks.Kind { IMAGE, FORMULA, FOOTNOTE, RULE, PROPERTIES }`; `record DrawnBlocks.Span(Kind kind, int firstLine, int lastLine, int start, int end)` (end = fine dell'ultima riga, senza `\n`); `static List<Span> find(String text)` ordinato e senza sovrapposizioni con le tabelle (`Tables.find`); `static Span at(List<Span>, int offset)`; `static int propertiesEnd(String text)` (fine del front matter chiuso o -1, economico).
- [ ] **Step 1: Test che falliscono** (`DrawnBlocksTest`), con un `sameAsCommonmark(text)` che confronta gli intervalli di riga di `find` con quelli dei blocchi di primo livello di commonmark. Il parser deve essere configurato come quello dell'editor, con le estensioni tabelle, note e YAML, e con `Islands.isIsland(node, source, true)` per IMAGE e FORMULA. Campioni minimi:
  - **Linee:** `a\n\n---\n\nb` (RULE), `a\n---` (titolo setext, nessun blocco), `***`, ` - - -`, `___  `.
  - **Immagini:** `![x](y.png)` sola (IMAGE), `![x](y.png) testo` (nessuno), `![[img.png]]`, immagine seguita da riga non vuota (paragrafo misto: nessuno).
  - **Formule:** `$x$`, `testo $x^2$ testo` su due righe (FORMULA che copre le due righe), `costa 5$ e 10$` (deve seguire `MATH_IN`), `$$\na\n$$`.
  - **Note:** `[^1]: testo`, `[^1]: a\n    b`, `[^1]: a\nb` (continuazione pigra), nota seguita da un'altra nota.
  - **Front matter:** `---\na: 1\n---\ntesto` (PROPERTIES righe 0-2), con `...`, non chiuso (nessuno), `---` non alla riga 0.
  - **Righe:** CRLF, tab, e tutti i campioni dentro una lista o una citazione, dove non c'è nessun blocco.
- [ ] **Step 2:** `mvn -pl thot-core test -Dtest=DrawnBlocksTest`. Atteso FAIL.
- [ ] **Step 3:** Implementare `DrawnBlocks` in un passaggio per righe, sul modello di `Tables`. Riusare `Islands.IMAGE_ALONE` e `MATH_IN` per decidere IMAGE e FORMULA sul paragrafo intero, e `Tables` per non sovrapporsi.
- [ ] **Step 4:** Il test passa, e passa anche `TablesTest`.
- [ ] **Step 5:** Commit `A line finder for images, formulas, footnotes, rules and properties`.

### Task 2: L'editor tiene i blocchi: mai grezzi, cursore fuori, protetti

**Interfaces:**
- Consumes: Task 1.
- Produces:
  - `MarkdownTextArea.drawnBlocks(String text) -> List<DrawnBlocks.Span>`, in cache per testo come `tables`, dalla stessa lettura di `InlineMarks.read`.
  - In `EditRules`, le regole delle tabelle generalizzate a "blocchi tenuti": tabelle più `DrawnBlocks`, escluso PROPERTIES, che ha regole sue. Cioè `isHiddenLine`, `snap`, `step`, `backspaceRange`/`deleteRange`, `refuses`, `writableNear`, la scrittura sulla riga vuota attaccata con riga vuota in mezzo, e la verifica sul risultato `breaksHeldBlock(text, held, start, end, inserted) -> boolean`.
  - PROPERTIES: il cursore non entra mai (snap al primo carattere del corpo), nessuna modifica lo tocca se non lo copre per intero, e non si scrive mai sopra.
- [ ] **Step 1: Test che falliscono.**
  - `EditRulesTest`:
    - per ogni tipo, il cursore salta le righe del blocco;
    - per ogni tipo, scrivere sulla riga vuota sopra o sotto dà `\n`+testo o testo+`\n` e il blocco resta uguale;
    - Backspace all'inizio della riga dopo il blocco e Canc alla fine della riga prima non cambiano il blocco;
    - una selezione che taglia il blocco viene rifiutata, una che lo copre per intero è permessa;
    - incollare `x\n` all'inizio del blocco lo lascia intatto;
    - `a` scritto subito sopra `---` viene rifiutato o scritto su una riga sua;
    - PROPERTIES: Backspace all'offset del corpo, Su dalla prima riga, Ctrl+Home, selezione dal corpo fino all'offset 0 e incolla all'offset 0 lasciano il front matter intatto;
    - il test di prestazione `writingALetterLeavesTheDrawingsAsTheyAre` resta verde.
  - Nuovo `DrawnBlocksUiTest`:
    - una nota con i cinque tipi si apre con tutti disegnati e nessuna riga nascosta senza disegno;
    - cursore su ogni blocco (frecce, `moveTo`): il disegno resta e il cursore sta fuori;
    - la riga Proprietà mostra `Proprietà · 2` per due chiavi;
    - "Modifica come testo" mostra tutto grezzo e al ritorno tutto torna disegnato;
    - annulla e ripeti di una modifica vicina ridisegnano giusto.
  - Aggiornare `LiveReadFeaturesUiTest.aParagraphWithAFormulaIsDrawnOffTheCaretsLine` e `LiveEditorUiTest.referencesFootnotesAndRulesReadAsInReadMode`: i blocchi restano disegnati col cursore addosso.
- [ ] **Step 2:** Eseguire `EditRulesTest,InlineMarksTest,DrawnBlocksUiTest`. Atteso FAIL.
- [ ] **Step 3: Implementare.**
  - `findIslands` tratta i blocchi tenuti come le tabelle nostre (ME:725).
  - Highlighter e `InlineMarks` nascondono le loro righe dai `drawnBlocks(text)` passati, senza ricalcolo.
  - La riga Proprietà è il graphic della prima riga del front matter: una riga sottile, cliccabile, con `properties.row`.
  - `reconcileGraphics` ridisegna quando cambiano i blocchi.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,DrawnBlocksUiTest,LiveEditorUiTest,LiveReadFeaturesUiTest,TableEditingUiTest,CodeBlockUiTest,EditorRoundTripUiTest,LiveRoundTripUiTest,EditorIslandWidthUiTest`. Atteso PASS.
- [ ] **Step 5:** Commit `Images, formulas, footnotes, rules and properties stay drawn, the caret steps over them and edits never cut them`.

### Task 3: Tocchi, prompt, visore e barra

**Interfaces:**
- Consumes: Task 2 (`drawnBlocks`, `DrawnBlocks.at`).
- Produces:
  - `OverlayHost.promptText(String title, String initial, String confirmLabel, Consumer<String> onConfirm)`: area di testo di più righe; la conferma passa anche il testo vuoto.
  - `ImageViewer(AppContext, AppShell, Path, String caption, Runnable onRemove)`, con `onRemove` null se non viene dall'editor. `AppShell.showImage(Path, String, Runnable onRemove)`.
  - `InfoPanel.showProperties()`, ed `EditorScreen.showProperties()` che apre il pannello Info su quella scheda.
  - In `MarkdownEditor`: `whereTheBlockIs(Span atOpen, boolean wasUnique) -> int` (sul modello di `whereTheTableIs`) e `removeBlock(Span)`, che toglie il blocco e una riga vuota adiacente.
- [ ] **Step 1: Test che falliscono** (`DrawnBlocksUiTest`).
  - Il clic e il tocco simulato del telefono (`TouchTestHook`) su un'immagine aprono il visore. "Rimuovi dalla nota" con conferma toglie il paragrafo e una riga vuota, e un annulla lo riporta.
  - Formula: il tocco apre `promptText` con il testo del paragrafo. Conferma con un testo cambiato: il testo è riscritto e un annulla riporta l'originale. Conferma uguale: nessuna scrittura. Conferma vuota: paragrafo tolto.
  - Nota a piè di pagina: stessa cosa, con continuazione rientrata di 4 spazi.
  - Linea: il tocco la seleziona (selezione = sua riga, classe `drawn-selected`). Canc la toglie con la riga vuota adiacente in un passo; una lettera la deseleziona senza scrivere sulla linea.
  - Riga Proprietà: il tocco chiama `showProperties` (gancio di test) senza spostare il cursore.
  - Una sincronizzazione (`replaceContent`) mentre il prompt è aperto, che cambia il blocco, porta al toast `block.changed` e a nessuna scrittura. Lo stesso con due formule identiche, cambiando la prima.
  - Barra: inserire linea e formula su una riga con testo mette righe vuote attorno e il cursore dopo; nel front matter o nel codice non succede nulla.
  - Un link dentro una nota a piè di pagina apre il link, non il prompt.
- [ ] **Step 2:** Eseguire `DrawnBlocksUiTest`. Atteso FAIL.
- [ ] **Step 3:** Implementare. I tocchi vanno marcati con `TouchTextEditing.TAP` sui disegni, o gestiti in `tapTarget`/`islandStartAt` come per le tabelle, con `HANDLED`. Le chiavi i18n nuove vanno in it e en: `image.removeFromNote`, `image.removeConfirm`, `formula.edit`, `footnote.edit`, `block.changed`, `properties.row`.
- [ ] **Step 4:** Eseguire la lista del Task 2 più `DrawnBlocksUiTest`. Atteso PASS.
- [ ] **Step 5:** Commit `A tap on a drawn block opens its action, and the bar inserts blocks on their own lines`.

### Task 4: Suite intera e telefono

- [ ] **Step 1:** Suite `thot-core` e `thot-ui` headless, un solo processo. Atteso solo l'instabile noto; ogni altro fallimento va capito e sistemato. Un test va aggiornato solo se codifica un comportamento che la spec cambia, e va detto perché.
- [ ] **Step 2:** APK e `adb install -r`. Atteso `Success`.
- [ ] **Step 3: Sul telefono**, in una nota di prova nuova, mai nelle note dell'utente:
  - front matter con 2 chiavi → riga "Proprietà · 2", che toccata apre Info sulla scheda Proprietà;
  - un'immagine → il visore si apre e "Rimuovi dalla nota" la toglie;
  - una formula → il prompt si apre e la modifica viene salvata;
  - una nota a piè di pagina → il prompt si apre e la modifica viene salvata;
  - una linea → toccata si seleziona, Canc la toglie;
  - scrivere con la tastiera vera sopra e sotto ogni blocco;
  - annulla dopo ogni azione.
  - Fare le schermate con `adb exec-out screencap -p`, e tenere lo schermo acceso con `svc power stayon usb` (rimettere `false` alla fine).
- [ ] **Step 4:** Revisione finale della tappa (modello più capace), correzioni, nuovo APK, consegna all'utente con l'elenco di cosa provare.

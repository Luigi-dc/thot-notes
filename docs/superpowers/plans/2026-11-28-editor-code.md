# Editor senza simboli, tappa 3: i blocchi di codice (piano)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In the editor un blocco di codice recintato (```` ``` ```` o `~~~`) si scrive direttamente dentro il suo riquadro: le righe di recinto non si vedono mai, il codice ha lo stile monospaziato su sfondo del blocco, in alto a destra c'è l'etichetta del linguaggio (si tocca per cambiarlo) con il pulsante copia, e il pulsante Codice della barra si accende dentro un blocco e, premuto, lo toglie.

**Architecture:** Un modello puro `CodeFences` (core, line-based) trova i blocchi chiusi e "nostri"; lo usano sia `Islands` (che smette di disegnare quei blocchi nell'editor) sia l'editor, in una sola scansione in cache per testo (la stessa di `InlineMarks.read`). Le righe di recinto diventano caratteri nascosti per `InlineMarks.hidden` e per l'evidenziatore (stessi caratteri, test di coerenza), la prima riga è una fascia con il graphic `CodeHeader` (etichetta + copia), le righe di codice hanno classi di paragrafo `code-paragraph`. Le giunzioni delle righe di recinto sono protette da ogni modifica.

**Tech Stack:** Java 21, JavaFX 21, RichTextFX 0.11.4, commonmark, JUnit 5, TestFX.

**Spec:** `docs/superpowers/specs/2026-11-28-editor-senza-simboli-design.md` (sezione 3). Tappe 1-2 già sul ramo `granito-sabbia`: `InlineMarks`, `EditRules`, `MarkdownTextArea`, `Callouts` (modello da imitare), stati accesi della barra (`activeStyles()`), tocco del telefono via `TouchTextEditing.TAP`.

## Global Constraints

- Il file resta Markdown puro. Aprire una nota non ne cambia mai i byte.
- La lettura (`MarkdownReader`), l'esportazione e Thot web disegnano i blocchi di codice come oggi: `Islands.isIsland(node, source)` a due argomenti non cambia.
- Restano isole nell'editor, come oggi: i blocchi indentati di 4 spazi (`IndentedCodeBlock`), i blocchi con info che comincia per `thot-finance` (li disegna `FinanceBlock`), i blocchi non chiusi, i blocchi senza righe di codice (`` ```\n``` ``) e il codice dentro callout o citazioni (le righe cominciano per `>`).
- Un blocco è "nostro" solo se: recinto di apertura a inizio riga (fino a 3 spazi o tab di rientro, come `MarkdownHighlighter.FENCE`), recinto di chiusura dello stesso carattere e di lunghezza almeno pari (`MarkdownHighlighter.isClosingFence`), almeno una riga di codice in mezzo, fuori dal front matter, info che non comincia per `thot-finance`.
- Ogni modifica passa da `MarkdownTextArea.replace` (utente) o `raw(...)`/`rawReplace` (programma). Un passo di annulla per azione.
- Nessuna regressione di prestazioni: `writingALetterLeavesTheDrawingsAsTheyAre`, `aNewLineIsAWholeLineHighAtOnce`, `undoTakesBackWhatWasWrittenNotTheStylesOfTheCaretMoving` restano verdi. Nessun lavoro O(n) in più per tasto: i blocchi si trovano nella stessa scansione di `InlineMarks.read`, in cache per testo.
- Dalle tappe 1-2: ogni azione che modifica un blocco rilegge il blocco dal testo ATTUALE (mai da un record in cache vecchio, la cache ha 80 ms di ritardo); `InlineMarks.hidden` e i caratteri `md-hidden` dell'evidenziatore devono coincidere (test di coerenza fissato, anche casuale); il tocco sul telefono passa dalla proprietà `TouchTextEditing.TAP` messa sul graphic intero, con la riga ritrovata dalla posizione a schermo e mai scorrendo tutti i paragrafi; niente di riflessivo che la build nativa GluonFX non veda.
- I test UI si lanciano con `DISPLAY=:0`, un solo processo JavaFX alla volta. Falliscono già per ragioni di schermo: ThreeColumnUiTest, ShareUiTest, 3 in FabUiTest; `LiveIndexScrollUiTest.eachWheelTurnOverATableScrollsThePage` è instabile.
- Lingue del menu: `text` (nessun linguaggio, info vuota), `bash`, `c`, `cpp`, `csharp`, `css`, `diff`, `go`, `html`, `java`, `javascript`, `json`, `kotlin`, `markdown`, `python`, `rust`, `sql`, `typescript`, `xml`, `yaml`, più "Altro…" (campo di testo). Cambiare il linguaggio sostituisce solo la prima parola dell'info e lascia il resto (`python title="x"` → `rust title="x"`).
- APK: `GRAALVM_HOME=$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final ANDROID_HOME=$HOME/android-sdk ANDROID_SDK=$HOME/android-sdk ANDROID_NDK=$HOME/android-sdk/ndk/25.2.9519653 MVN=$HOME/.sdkman/candidates/maven/3.8.8/bin/mvn ./scripts/package-android.sh`, poi `~/android-sdk/platform-tools/adb install -r dist/Thot-2.1.0-debug.apk`.

## Review Focus

1. **Giunzioni dei recinti**: Backspace all'inizio della prima riga di codice, Canc alla fine dell'ultima, Backspace all'inizio della riga dopo il blocco, Canc alla fine della riga prima del blocco, taglia/incolla/sostituisci che taglia un recinto. Nessuna deve unire una riga di recinto a una vicina (si romperebbe il blocco e comparirebbe il Markdown grezzo) né perdere codice (Task 5).
2. **Nota aperta con il blocco come ultimo elemento**: aprire, scorrere, sincronizzare non scrive mai una riga vuota; solo freccia giù dall'ultima riga o il tocco sotto il blocco la creano (Task 5).
3. **Dentro il codice i comandi di testo sono inerti**: grassetto/corsivo/titolo/elenco/citazione/link della barra, Invio (nessuna continuazione di elenco o citazione, per esempio sulla riga di codice `- a` o `> b`), Tab (nessun rientro di elenco): non devono mai scrivere simboli nel codice (Task 5, 6).
4. **Blocchi non nostri vicino a blocchi nostri**: finance, non chiuso, vuoto, indentato, in callout. Restano disegnati come oggi e non rubano né regalano righe (Task 1, 2).
5. **Un recinto di chiusura dentro il codice incollato** (incollare del testo con ```` ``` ````): il blocco cambia struttura ma nessun testo si perde e lo stato torna coerente al ridisegno (Task 3).

---

## File

- Create `thot-core/src/main/java/app/thot/core/markdown/CodeFences.java` (modello puro) e test `thot-core/src/test/java/app/thot/core/markdown/CodeFencesTest.java`.
- Modify `thot-core/.../Islands.java` (regola dell'editor) e `IslandsTest`.
- Modify `thot-ui/.../editor/InlineMarks.java` (prefisso `FENCE`, blocchi nella lettura), `MarkdownHighlighter.java` (nasconde i recinti), `EditRules.java`, `MarkdownEditor.java`, `MarkdownTextArea.java` (cache dei blocchi), `FormatBar.java`.
- Modify `thot-ui/src/main/resources/app/thot/ui/theme/thot-theme.css` e, solo se serve, `thot-mobile.css`; i18n `messages_it.properties` e `messages_en.properties`.
- Test: `InlineMarksTest`, `EditRulesTest`, `LiveEditorUiTest`, nuovo `CodeBlockUiTest` (come `CalloutTapUiTest`).

---

### Task 1: CodeFences, il modello, e Islands

**Files:** Create `CodeFences.java`, `CodeFencesTest.java`; modify `Islands.java`, `IslandsTest.java`.

**Interfaces:**
- Produces in core `app.thot.core.markdown.CodeFences`:
  - `record Block(int openLine, int closeLine, int openStart, int openEnd, int closeStart, int closeEnd, String fence, String info)`; `openStart..openEnd` e `closeStart..closeEnd` sono il testo delle due righe di recinto, newline esclusi; `fence` è la sequenza di apertura (es. "```"); `info` è quanto segue, tolti gli spazi; `String language()` è la prima parola di `info` o `"text"`.
  - `Block.contentStart()` = `openEnd + 1`; `Block.contentEnd()` = `closeStart - 1` (il newline prima del recinto di chiusura); `Block.firstCodeLine()` = `openLine + 1`; `Block.lastCodeLine()` = `closeLine - 1`.
  - `static List<Block> find(String text)`: i blocchi "nostri" (vedi Global Constraints), in ordine. Una passata sul testo; salta il front matter con `FrontMatterParser`.
  - `static Block at(List<Block> blocks, int line)`: il blocco con `openLine <= line <= closeLine`, o null.
  - `static final java.util.regex.Pattern FENCE` e `static boolean isClosingFence(String candidate, String open)`: uguali a quelle di `MarkdownHighlighter`; un test confronta `FENCE.pattern()` con quella dell'evidenziatore.
- Produces in `Islands`: `static boolean isIsland(Node node, String source, boolean editor)` esiste già; con `editor == true` un `FencedCodeBlock` è isola solo se il blocco NON è nostro (si decide con `CodeFences.find(source)` sul testo del blocco: nostro se trova un blocco che comincia alla riga 0 del sorgente). Il resto invariato.

- [ ] **Step 1: Test che falliscono.**
  - `CodeFencesTest`: `"x\n```java\nint a;\n```\ny"` → un blocco, `openLine==1`, `closeLine==3`, `language()=="java"`, `contentStart` alla "i" di `int`, `contentEnd` prima del `\n` che precede il recinto di chiusura.
  - Info vuota → `language()=="text"`; `~~~` chiusura `~~~~` ok, chiusura con carattere diverso non chiude; blocco non chiuso → nessun blocco; ```` ```\n``` ```` (nessuna riga di codice) → nessun blocco; ```` ```thot-finance ```` → nessun blocco; recinto dentro il front matter → nessun blocco; recinto con 4 spazi di rientro non è un recinto (come l'evidenziatore); due blocchi consecutivi; recinto dentro un altro blocco (la riga ``` nel mezzo è chiusura, non apertura).
  - Test di coerenza del pattern con `MarkdownHighlighter.FENCE`.
  - `IslandsTest`: con `editor==true` un blocco di codice nostro non è isola; finance, non chiuso, vuoto, indentato restano isole; con `editor==false` tutto come prima.
- [ ] **Step 2:** `mvn -q -pl thot-core test -Dtest='CodeFencesTest,IslandsTest' -Dsurefire.failIfNoSpecifiedTests=false`. Atteso: FAIL.
- [ ] **Step 3:** Implementare `CodeFences` (scansione per righe con lo stesso tracciamento dei recinti di `InlineMarks.parse`) e la regola in `Islands`.
- [ ] **Step 4:** Stesso comando. Atteso: PASS.
- [ ] **Step 5:** Commit `A pure model of the code blocks the editor writes in`.

### Task 2: I recinti sono nascosti, mai visibili

**Files:** Modify `InlineMarks.java`, `MarkdownHighlighter.java`, `EditRules.java` (solo dove si fa lo `switch` su `PrefixKind`), test `InlineMarksTest`, `LiveEditorUiTest`.

**Interfaces:**
- Consumes: `CodeFences.find`.
- Produces: `InlineMarks.PrefixKind.FENCE`. Per ogni blocco nostro, le due righe di recinto sono ciascuna un `LinePrefix(lineStart, lineStart, lineEnd, FENCE)` che copre tutto il testo della riga (newline escluso). `InlineMarks.hidden` le copre. `InlineMarks.Reading` (ciò che restituisce `read`) espone `List<CodeFences.Block> codeBlocks()`, calcolati nella stessa scansione (nessuna seconda passata sul testo) e `MarkdownTextArea` ne tiene la cache per testo, accanto a `reading(text)`.
- L'evidenziatore marca come MARKER (nascosto) esattamente gli stessi caratteri; l'interno del blocco resta con lo stile `md-code` come oggi.
- Per ora un prefisso `FENCE` non accende nessun tasto della barra e Backspace non lo tratta in modo speciale (Task 5 lo sistema); aggiungere un commento che lo dice.

- [ ] **Step 1: Test che falliscono.**
  - `InlineMarksTest`: `prefixes("a\n```java\nx\n```\nb")` contiene `FENCE(2,2,9)` e `FENCE(12,12,15)`; `hidden(..)` copre quei caratteri e non il `\n`; un blocco finance o non chiuso non ha prefissi `FENCE`.
  - Il test di coerenza `theHighlighterHidesExactlyWhatTheMarksAre` (16 campioni + casuale) cresce: blocco di codice, con info, con `~~~`, due blocchi vicini, un blocco finance, un blocco non chiuso, un blocco dentro un callout, un blocco dopo il front matter. Nel casuale si aggiungono i pezzi ```` ```java\n ````, `\n```\n`, `~~~\n`.
  - `LiveEditorUiTest.aCodeBlocksFencesAreHiddenEvenWithTheCaretInIt`: nota `a\n```java\nx = 1\n```\nb`, caret in `x = 1`: i caratteri dei due recinti sono `md-hidden`, quelli di `x = 1` no, e il testo della sessione è invariato.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare. `MarkdownEditor.isIsland` passa `editor=true` anche per il codice (ora decide `Islands`); i blocchi nostri non sono più isole.
- [ ] **Step 4:** `DISPLAY=:0 mvn -pl thot-ui test -Dtest='EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest'`. Atteso: PASS (perf compresi).
- [ ] **Step 5:** Commit `A code block's fences are hidden like any other line prefix`.

### Task 3: Il riquadro del codice

**Files:** Modify `MarkdownEditor.java` (`updateParagraphStyle`, la factory del graphic, `graphicAt`/`graphicKey`), `MarkdownTextArea.java`, CSS, i18n, test `LiveEditorUiTest`, nuovo `CodeBlockUiTest`.

**Interfaces:**
- Consumes: `MarkdownTextArea.codeBlocks()` (cache per testo), `CodeFences.at`, `Block.language()`.
- Produces:
  - Classi di paragrafo per ogni riga del blocco, prima di `quote-paragraph`/`mark-paragraph`: `code-paragraph` su tutte; `code-first` sulla riga del recinto di apertura (la fascia di intestazione); `code-last` sull'ultima riga di codice; `code-fence-close` sulla riga del recinto di chiusura (altezza zero, nessun padding).
  - Nuovo graphic `CodeHeader` sulla prima riga: a destra l'etichetta del linguaggio (testo `language()`, stile `code-language`, mutevole) e il pulsante copia (`Feather.COPY`, stessa icona e stesso testo `editor.copyCode` della lettura). Se `RichTextFX` non lascia al graphic la larghezza piena del paragrafo, l'etichetta e la copia vanno a sinistra, subito dopo il bordo: scegliere con le immagini e dirlo nel rapporto. La chiave del graphic = lingua + flag "una sola riga di codice", mai gli offset (non si rifà a ogni lettera).
  - La fascia `code-first` ha altezza minima 30px (il testo del recinto è nascosto), sfondo del blocco, angoli superiori arrotondati 8px; `code-last` ha angoli inferiori arrotondati e 10px di padding sotto; le righe di codice hanno sfondo `-fx-bg-surface` (come `.reader-code-block`), padding sinistro 14px, `-fx-line-spacing` 0, carattere monospaziato (`md-code` già c'è). Tema chiaro e scuro, token `-fx-cat-*` non servono.
  - Una riga di codice lunga va a capo come ogni altra riga (l'editor ha `setWrapText(true)`): nessuno scorrimento orizzontale nel blocco.
  - Una riga di codice vuota dentro il blocco ha l'altezza di una riga normale.
- i18n: `code.language` ("Linguaggio" / "Language") per il titolo del menu del Task 4, `code.other` ("Altro…" / "Other…"), `code.noLanguage` ("Nessuno" / "None").

- [ ] **Step 1: Test che falliscono** (`LiveEditorUiTest`/`CodeBlockUiTest`):
  - `aCodeBlockIsWrittenInNotDrawn`: nessuna isola per quelle righe; classi `code-paragraph` su tutte, `code-first` sulla prima, `code-last` sull'ultima riga di codice, `code-fence-close` sulla chiusura.
  - `aCodeBlockWithAFinanceInfoStaysDrawn`: info `thot-finance` → `IslandHolder` come oggi. Lo stesso per un blocco non chiuso e per uno senza righe di codice.
  - `aCodeBlockThatGrowsMovesItsLastLine`: Invio e una nuova riga in fondo spostano `code-last` senza classi vecchie rimaste; poi cancellare la riga lo riporta.
  - `aCodeBlockWhoseFenceIsDamagedBecomesPlainText`: togliere un backtick dal recinto di chiusura (con la modifica diretta del testo, non dalla tastiera) → nessuna classe `code-*`, il blocco torna testo grezzo; rimetterlo lo ripristina.
  - `aLetterInACodeLineKeepsTheHeader`: scrivere una lettera non rifà il `CodeHeader` (la chiave non cambia).
  - Presa di immagini sul PC con un test usa-e-getta non committato (390x800, scuro e chiaro; una nota con due blocchi, uno vuoto di una riga, uno lungo che va a capo, un blocco `thot-finance`): guardarle e correggere il CSS finché il riquadro, l'etichetta e la copia sono allineati.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest,CodeBlockUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `A code block is written in its own box, not drawn over its Markdown`.

### Task 4: Il linguaggio si cambia, il codice si copia

**Files:** Modify `EditRules.java`, `MarkdownEditor.java`, `CodeBlockUiTest`, `EditRulesTest`.

**Interfaces:**
- Produces in `EditRules`: `static Edit codeLanguage(String text, CodeFences.Block block, String language, int caret)`. Rilegge il blocco dal testo attuale (`CodeFences.find` sul testo, blocco con lo stesso `openStart`; null se non c'è più). Riscrive la riga di apertura sostituendo solo la prima parola dell'info (info vuota: la aggiunge; `text`/nessun linguaggio: toglie la prima parola e lascia il resto); il recinto e il resto invariati. Il caret si sposta della differenza di lunghezza solo se sta dopo la parola.
- In `MarkdownEditor`: `languageMenu(Block)` con `shell.showActions(anchor, i18n.t("code.language"), items)`: una voce per lingua della lista dei Global Constraints (la corrente con "✓" nel dettaglio), "Nessuno" e "Altro…" (apre `shell.overlays().prompt` con un campo; il valore pulito: una sola parola senza spazi né backtick, vuoto non salva). Ogni azione è un solo `rawReplace`.
- Tocco: la proprietà `TouchTextEditing.TAP` e i gestori del mouse (come `calloutHeader`: premere/rilasciare consumati) vanno sull'etichetta e, separati, sul pulsante copia, entrambi come bersagli grandi quanto un dito (almeno 44 dp di larghezza ciascuno). La riga si ritrova dalla posizione a schermo del graphic con `area.hit(...)`, non scorrendo i paragrafi. Dopo la copia: `Clipboard` + `AndroidClipboard.copy` + toast `common.copied`, come la lettura; il testo copiato è il contenuto del blocco riletto dal testo attuale (senza i recinti).
- Il clic destro sulla fascia dell'intestazione apre il menu del linguaggio; sulle righe di codice resta la barra di selezione.
- Un gancio di test `languageMenusOpened()`, come `calloutMenusOpened()`.

- [ ] **Step 1: Test che falliscono.**
  - `EditRulesTest`: `codeLanguage` su info vuota, su ``python``→``rust``, su `python title="x"`→`rust title="x"`, "Nessuno" su `python title="x"` → resta `title="x"`; un record vecchio (blocco scritto prima di un cambio del recinto) rilegge e non cancella; blocco sparito → null.
  - `CodeBlockUiTest`: il tocco simulato (TouchTextEditing vero come in `CalloutTapUiTest`) sull'etichetta apre il menu e non sposta il caret; lo stesso con il clic; il tocco sulla copia mette nel Clipboard il codice senza recinti e non apre il menu; scorrere 400 righe non costruisce più di una manciata di graphic per tocco.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest,CodeBlockUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `A code block's language is changed from its label and its code is copied`.

### Task 5: Scrivere nel codice senza rompere i recinti

**Files:** Modify `EditRules.java`, `MarkdownEditor.java` (`handleKey`: Backspace, Canc, Invio, frecce, Tab; il gestore dei clic/tocchi sotto l'ultima riga), `MarkdownTextArea.java`, test.

**Interfaces:**
- Produces in `EditRules`:
  - La protezione delle giunzioni, dentro `adjust`, `backspaceRange`, `deleteRange` e `backspaceAtPrefix`, con i blocchi nostri passati dal chiamante (la lista in cache, come per i callout). Regola: un'unità recinto è la riga di recinto con il newline che la collega al codice (per l'apertura il newline che la segue, per la chiusura quello che la precede). Una modifica non può tagliarne un pezzo né unire un recinto a una riga vicina: Backspace all'inizio della prima riga di codice, Canc alla fine dell'ultima riga di codice, Backspace all'inizio della riga dopo il blocco, Canc alla fine della riga prima del blocco, e ogni selezione che cominci o finisca dentro un recinto senza coprirlo intero, NON modificano il testo (le frecce e il caret spostano soltanto: Backspace all'inizio della prima riga di codice o della riga dopo il blocco muove il caret alla riga di codice vicina più vicina). Sono permesse: la modifica che copre interi blocchi con i loro recinti (anche selezione di tutta la nota), la cancellazione del blocco vuoto (una sola riga di codice vuota) con Backspace dall'inizio di quella riga, che rimuove il blocco intero (i due recinti e la riga) in un solo passo.
  - `static Edit codeOff(String text, CodeFences.Block block, int caret)`: toglie le due righe di recinto con i loro newline e lascia le righe di codice come testo normale; il caret mappato.
- In `MarkdownEditor`:
  - Invio dentro il blocco (caret su una riga di codice, non in un recinto) scrive solo `\n`: niente continuazione di elenco o citazione (`ListContinuation` non deve toccare le righe di codice; se oggi lo fa, la regola dei recinti va passata a `onEnter` o il ramo va saltato per le righe in un blocco), niente rientro automatico.
  - Freccia giù dall'ultima riga di codice va alla riga dopo il blocco; se il blocco è l'ultimo elemento della nota (il recinto di chiusura è l'ultima riga, senza newline finale), scrive UN newline in fondo (un passo di annulla) e mette il caret lì. Un tocco o clic nell'area sotto l'ultimo paragrafo, quando il testo finisce con un blocco nostro, fa lo stesso. Mai dal listener del caret e mai in apertura nota o sincronizzazione: solo da freccia giù e dal tocco/clic dell'utente.
  - Freccia su dall'inizio della prima riga di codice va alla riga prima del blocco (salta la fascia); freccia destra dalla fine dell'ultima riga di codice va alla riga dopo; sinistra dall'inizio della riga dopo, alla fine dell'ultima riga di codice. Con il caret già salvo dal salto dei recinti nascosti (`EditRules.snap`/`step`) questo dovrebbe già funzionare: scrivere i test prima.
  - Tab e Maiusc+Tab nel codice non fanno il rientro di elenco: Tab scrive due spazi nel codice; Maiusc+Tab toglie fino a due spazi iniziali dalla riga.
  - Con "Modifica come testo" (marks visibili) nulla di tutto questo si applica: testo semplice.
- [ ] **Step 1: Test che falliscono.** `EditRulesTest`: ognuna delle giunzioni sopra (testo prima/dopo, nessuna modifica); selezione che copre un blocco intero (permesso); selezione che parte nel recinto (rifiutata); Backspace sul blocco vuoto che lo rimuove; `codeOff`. `LiveEditorUiTest`: `enterInACodeBlockWritesOnlyANewLine` (anche su `- a`, `> b`, `1. c` come righe di codice), `downFromTheLastCodeLineLeavesTheBlock`, `downFromTheLastCodeLineOfAFinalBlockCreatesTheLine` (un solo passo di annulla, e prima non c'era), `openingANoteThatEndsWithABlockWritesNothing` (testo della sessione identico dopo apertura e dopo `session.replaceContent`), `aTapBelowAFinalBlockCreatesTheLine`, `backspaceAtTheStartOfTheLineAfterABlockDoesNotJoinTheFence`, `deleteAtTheEndOfTheLastCodeLineDoesNotJoinTheFence`, `tabInACodeBlockIsTwoSpacesNotAListIndent`.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare, partendo dalle regole pure in `EditRules`.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest,CodeBlockUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `Writing in a code block never breaks its fences`.

### Task 6: Il pulsante Codice e i comandi inerti nel codice

**Files:** Modify `EditRules.java`, `MarkdownEditor.java` (`codeBlock()`, `lineButton`, `wrapSelection`/`wrapWordOrWait`, `link()`/`wikilink()`, `refreshActiveStyles`), `FormatBar.java`, test.

**Interfaces:**
- Chiave `"code"` in `activeStyles()`: accesa quando il caret, o una riga della selezione, sta in un blocco nostro (recinti compresi); il pulsante Codice usa `styleButton`. Non accesa con "Modifica come testo". Calcolata nel passaggio unico del refresh, con la lista in cache.
- `codeBlock()` con i marchi nascosti:
  - acceso → `codeOff` per il blocco del caret, riletto dal testo attuale (un passo di annulla);
  - non acceso, con una selezione o con il caret su una riga non vuota: le righe selezionate (o la riga del caret) vengono avvolte, aggiungendo sopra ```` ```\n ```` e sotto ```` \n``` ```` come righe intere, senza altro; nessuna riga vuota da aggiungere (un recinto interrompe un paragrafo e il testo dopo il recinto di chiusura non è un'estensione). Il caret resta dove stava;
  - non acceso, riga vuota: ```` ```\n\n``` ```` con il caret nella riga di mezzo (come oggi); mai prima o dentro il front matter (la regola `insertionPoint()` c'è già);
  - con "Modifica come testo": il comportamento di oggi.
- `EditRules.codeOn(String text, int from, int to, int caret)` pura per l'avvolgimento.
- Dentro un blocco nostro, o su una riga di recinto, i pulsanti Grassetto, Corsivo, Titolo, Casella, Elenco, Citazione, Link e Link a nota non fanno nulla (nessuna modifica, nessun segnale) e non si accendono; un grassetto "in attesa" non si arma. Anche i tasti rapidi corrispondenti e la barra di selezione flottante non applicano stili dentro il codice. Gli inserimenti a blocco (tabella, callout, matematica) dentro il codice non fanno nulla: la barra non scrive un blocco dentro un altro.
- Il pulsante Codice non si accende per i blocchi non nostri.

- [ ] **Step 1: Test che falliscono.** `EditRulesTest`: `codeOn` (riga, due righe, riga vuota, selezione che finisce a inizio riga: stessa regola `to-1` dei callout), caret mappato. `LiveEditorUiTest`: `theCodeButtonIsLitInACodeBlockAndTurnsItOff` (testo rimasto, un passo di annulla), `theCodeButtonMakesALineIntoACodeBlock`, `theCodeButtonOnAnEmptyLineWritesAnEmptyBlock`, `aCodeBlockNeverGoesInTheProperties`, `theCodeButtonIsLitWhenTheBarIsBuilt`, `theTextButtonsDoNothingInACodeBlock` (per ciascuno dei pulsanti elencati il testo e il caret restano identici), `aStaleCodeBlockCannotBeTurnedOffWrongly` (premere "acceso" subito dopo aver battuto, nei 80 ms di ritardo della cache: non cancella codice).
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest,CodeBlockUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `The bar's Code button shows a code block and takes it off`.

### Task 7: Prova sul telefono

- [ ] **Step 1:** Suite `thot-core` e `thot-ui` con `DISPLAY=:0`, un solo processo, solo se l'utente ha detto che lo schermo del PC è libero. Atteso: solo i fallimenti noti di schermo.
- [ ] **Step 2:** APK (comando dei Global Constraints), `adb install -r`. Atteso: `Success`.
- [ ] **Step 3: Sul telefono**, in una nota di prova nuova (mai toccare le note dell'utente): premere il pulsante Codice su una riga vuota; scrivere codice con la tastiera, andare a capo più volte; toccare l'etichetta e cambiare linguaggio; toccare copia e incollare altrove; Backspace all'inizio del codice e Canc alla fine (non devono rompere nulla); freccia giù e tocco sotto un blocco finale; il pulsante acceso dentro il blocco, premuto, lo toglie; titoli/grassetto/elenchi premuti dentro il codice non scrivono nulla; un blocco `thot-finance` e uno non chiuso restano come prima. Screenshot con `adb exec-out screencap -p`.
- [ ] **Step 4:** Consegnare all'utente con l'elenco di cosa provare.

---

## Tappe successive

Restano la tappa 4 (tabelle, pannello con celle formattate), la 5 (immagini, formule, note a piè, proprietà) e il pulsante Finanze.

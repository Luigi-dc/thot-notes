# Editor senza simboli: piano della tappa 1 (testo)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** I simboli Markdown inline e di riga (`**`, `*`, `~~`, `` ` ``, `[..](..)`, `[[..]]`, `#`, `- `, `- [ ] `, `1. `, `> `) non si vedono mai nell'editor, nemmeno sulla riga del cursore. Il cursore, la scrittura e la cancellazione si comportano come se i simboli non ci fossero, e il file resta Markdown identico.

**Architecture:** Il testo dell'area resta il Markdown. Una nuova classe pura, `InlineMarks`, trova i segni e i prefissi di riga. Le regole del cursore e delle modifiche stanno in un'altra classe pura, `EditRules`, testabile senza JavaFX. Tutte le modifiche passano da un unico punto: una sottoclasse dell'area che sovrascrive `replace(...)` e applica `EditRules`. `MarkdownEditor` smette di rivelare i simboli. Le isole (tabelle, callout, codice) continuano invece a rivelarsi come oggi, finché le tappe 2-4 non le sostituiscono.

**Tech Stack:** Java 21, JavaFX 21, RichTextFX 0.11.4, JUnit 5, TestFX (Monocle), GluonFX per Android.

**Spec:** `docs/superpowers/specs/2026-11-28-editor-senza-simboli-design.md`

## Global Constraints

- Il file resta Markdown puro. Aprire una nota non deve mai cambiarne i byte.
- Un solo editor per tutte le piattaforme (`MarkdownEditor`, `live` sempre vero).
- "Modifica come testo" (`toggleEditAsText`) e la ricerca (`findReveal`) continuano a mostrare il Markdown.
- Nessun peggioramento delle prestazioni. Devono restare verdi `writingALetterLeavesTheDrawingsAsTheyAre`, `aNewLineIsAWholeLineHighAtOnce` e `undoTakesBackWhatWasWrittenNotTheStylesOfTheCaretMoving`.
- Ogni modifica passa da un solo punto, che copre tastiera, taglia, incolla e `ThotInputBridge` (`commitText`, `deleteSurroundingText`, `replaceText`).
- I test UI si lanciano con `DISPLAY=:0`. Su questa macchina 14 test UI falliscono già, per ragioni di schermo (finestre viste come tablet): `ThreeColumnUiTest`, `ShareUiTest` e 3 test di `FabUiTest`. Non sono regressioni. Conta solo che non ne compaiano di nuovi.
- Comando APK: `GRAALVM_HOME=$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final ANDROID_HOME=$HOME/android-sdk ANDROID_SDK=$HOME/android-sdk ANDROID_NDK=$HOME/android-sdk/ndk/25.2.9519653 MVN=$HOME/.sdkman/candidates/maven/3.8.8/bin/mvn ./scripts/package-android.sh`, poi `~/android-sdk/platform-tools/adb install -r dist/Thot-2.1.0-debug.apk`.

## Review Focus

1. **Emoji e caratteri composti accanto a un simbolo nascosto** (`**😀**`): il cursore e la cancellazione devono rispettare i grafemi (`Grapheme`) e non spezzare una coppia di surrogati. Test in Task 2 e Task 3.
2. **La tastiera Android che sostituisce una parola intera.** Correzione automatica o suggerimento arrivano come `replaceText` o `commitText` su un intervallo che include `**`: il grassetto deve sopravvivere. Test in Task 3 (`replace` su un intervallo che copre i segni).
3. **Annulla dopo una modifica adattata.** Un Backspace che toglie lettera e simboli insieme deve tornare indietro in un solo passo. Test in Task 3.
4. **Stili annidati o adiacenti** (`***x***`, `**a***b*`, `` `**` `` dentro il codice): niente cursore incastrato e niente simboli mangiati dentro il codice inline. Test in Task 1 e Task 2.
5. **Incollare Markdown** (`**x**` copiato da Obsidian): va inserito così com'è e si nasconde subito, senza "riparazioni". Test in Task 3.

---

## File

- Create `thot-ui/src/main/java/app/thot/ui/editor/InlineMarks.java`: trova i segni inline e i prefissi di riga di un testo.
- Create `thot-ui/src/main/java/app/thot/ui/editor/EditRules.java`: regole pure per il cursore, la scrittura, la cancellazione e i prefissi.
- Create `thot-ui/src/main/java/app/thot/ui/editor/MarkdownTextArea.java`: sottoclasse di `StyleClassedTextArea` con l'unico punto delle modifiche.
- Modify `thot-ui/src/main/java/app/thot/ui/editor/MarkdownEditor.java`:
  - `area` (riga 71);
  - `revealedLines` (554);
  - `findIslands` (576);
  - `openItems` (1397);
  - `snapToItemText` (1537);
  - `handleKey` (1688-1800);
  - `wrapSelection` (2091);
  - `followLinkAt` (662);
  - i metodi `ThotInputBridge` (circa 2560).
- Modify `thot-ui/src/main/java/app/thot/ui/editor/FormatBar.java`: lo stato "in attesa" dei pulsanti di stile.
- Test `thot-ui/src/test/java/app/thot/ui/editor/InlineMarksTest.java` e `EditRulesTest.java` (puri, senza FX).
- Test `thot-ui/src/test/java/app/thot/ui/LiveEditorUiTest.java`.

---

### Task 1: InlineMarks, il modello dei segni

**Files:** Create `InlineMarks.java`, `InlineMarksTest.java`.

**Interfaces:**
- Produces:
  - `record Mark(Kind kind, int openStart, int openEnd, int closeStart, int closeEnd)`, con `kind` tra `BOLD, ITALIC, STRIKE, CODE, LINK, WIKILINK`.
  - Per `LINK`, `[testo](url)`: il segno di apertura è `[` e quello di chiusura è `](url)`.
  - Per `WIKILINK`, `[[nota|nome]]`: apertura `[[nota|`, chiusura `]]`. Senza alias, apertura `[[` e chiusura `]]`.
  - `int contentStart()` / `int contentEnd()`.
  - `record LinePrefix(int lineStart, int start, int end, PrefixKind kind)`, con `kind` tra `HEADING, BULLET, ORDERED, TASK, QUOTE`. Gli indici sono `start`/`end` del prefisso intero, per esempio `## ` oppure `> - [ ] `.
  - `static List<Mark> marks(String text)`, ordinati per `openStart`.
  - `static List<LinePrefix> prefixes(String text)`.
  - `static boolean[] hidden(String text)`: vero per ogni carattere di un segno o di un prefisso.
- **Come trovarli:** si riusano le stesse regex di `MarkdownHighlighter` (`styleLine`), che sono la verità su cosa è un segno. I segni non si cercano dentro il codice inline, i blocchi recintati e il front matter.

- [ ] **Step 1: Test che falliscono.**
  - `marks("Un **grassetto** e [[Altra nota]].")` dà `BOLD(3,5,14,16)` e `WIKILINK(19,21,31,33)`.
  - `marks("[sito](https://x.it)")` dà `LINK(0,1,5,20)`.
  - `marks("`**`")` è vuoto, perché quello è codice.
  - `marks("***x***")` dà un `BOLD` e un `ITALIC` annidati, che insieme coprono i 3+3 asterischi.
  - `prefixes("## T\n- a\n> - [ ] b\n1. c")` dà `HEADING(0,0,3)`, `BULLET(5,5,7)`, `QUOTE+TASK` come un solo prefisso `(9,9,17,TASK)` e `ORDERED(19,19,22)`.
  - `hidden("**a**")` dà `[t,t,f,t,t]`.
- [ ] **Step 2:** `mvn -q -pl thot-ui test -Dtest=InlineMarksTest`. Atteso: FAIL, la classe non esiste.
- [ ] **Step 3:** Implementare `InlineMarks`.
- [ ] **Step 4:** Stesso comando. Atteso: PASS.
- [ ] **Step 5:** Commit con il messaggio `Find Markdown's marks and line prefixes in one place`.

### Task 2: Il cursore salta i simboli, che non si vedono mai

**Files:** Create `EditRules.java` e `EditRulesTest.java`. Modify `MarkdownEditor.java`, `LiveEditorUiTest.java`.

**Interfaces:**
- Consumes: `InlineMarks.hidden(String)`.
- Produces: `static int snap(String text, boolean[] hidden, int oldPos, int newPos)`.
  - Restituisce `newPos`, oppure il bordo del gruppo nascosto in cui `newPos` cade: la fine se `newPos >= oldPos`, l'inizio altrimenti.
  - Un gruppo nascosto si attraversa in un solo passo.
  - Rispetta `Grapheme`.

- [ ] **Step 1: Test puri.** Testo `x **ab** y`, con le posizioni `x`=0, `**`=2-3, `a`=4, `b`=5, `**`=6-7, `y`=9.
  - `snap(t,h,2,3)` è 4: freccia destra da prima di `**` arriva a prima di `a`.
  - `snap(t,h,6,7)` è 8: freccia destra da dopo `b` arriva dopo i `**` finali.
  - `snap(t,h,8,7)` è 6.
  - `snap(t,h,4,3)` è 2.
  - Prefisso: in `## T`, `snap(t,h,4,0)` è 3. Un tocco a inizio riga di un titolo mette il cursore prima di `T`.
- [ ] **Step 2: Test UI.**
  - Riscrivere `theMarkdownShowsOnlyOnTheLineBeingWrittenAndTakesNoRoomElsewhere` in `theMarkdownNeverShowsNotEvenOnTheLineBeingWritten`. Con il cursore su "grassetto", `hidden(bold)` e `hidden(link)` restano veri, e la voce "- punto" ha il pallino anche con il cursore dentro.
  - Aggiungere `arrowsCrossHiddenMarksInOneStep`: il cursore prima di `**`, Destra lo porta dopo `**`, sulla `g`.
  - `tablesAndCodeAreDrawnAsInReadModeAndShowTheirMarkdownWhenWrittenIn` resta così com'è: le isole si rivelano ancora.
- [ ] **Step 3:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 4: Implementazione in `MarkdownEditor`.**
  - `revealedLines()` diventa `islandRevealLines()` e la usa solo `findIslands`.
  - Il nascondere dei segni usa un intervallo vuoto, salvo `asText` e `findReveal`.
  - `openItems()` restituisce `Set.of()` salvo `asText`.
  - `snapToItemText` è sostituito da un listener sulla posizione del cursore che chiama `EditRules.snap`, con la guardia `snapping` e solo senza selezione.
  - La gestione di LEFT/RIGHT in `handleKey` (circa riga 1724) calcola `nextActive` e poi lo passa a `snap`.
- [ ] **Step 5:** Eseguire `EditRulesTest` e `LiveEditorUiTest`. Atteso: PASS, test sulle prestazioni compresi.
- [ ] **Step 6:** Commit con il messaggio `Never show Markdown's marks; the caret steps over them`.

### Task 3: Un solo punto per le modifiche

**Files:** Create `MarkdownTextArea.java`. Modify `EditRules.java`, `MarkdownEditor.java` (campo `area`, `handleKey` BACK_SPACE/DELETE, i metodi del bridge), `EditRulesTest`, `LiveEditorUiTest`.

**Interfaces:**
- Produces:
  - `record Edit(int start, int end, String text, int caret)`.
  - `static Edit adjust(String text, List<InlineMarks.Mark> marks, int start, int end, String inserted)`. Le regole, in ordine:
    1. **Inserimento a un bordo** (`start == end`, testo non vuoto). Se `start` è la `closeEnd` di un segno, inserisce lì, cioè fuori dallo stile. Se è la `openStart` di un segno, inserisce lì, cioè prima. Se cade dentro un'apertura, si sposta a `openStart`; se cade dentro una chiusura, si sposta a `closeEnd`.
    2. **Cancellazione o sostituzione di un intervallo.** Si rimuovono solo i caratteri visibili nell'intervallo e i segni restano. Se di un segno non resta contenuto visibile, si tolgono anche i suoi segni.
    3. **Intervallo che è esattamente un segno intero** (`openStart`..`closeEnd`): si toglie tutto.
    4. **Incolla.** Il testo inserito non viene toccato, si applica solo la regola 1 per la posizione.
  - `MarkdownTextArea extends StyleClassedTextArea`. Sovrascrive `replace(int start, int end, StyledDocument<...> replacement)`: calcola `adjust` e applica il risultato con una sola chiamata a `super.replace`, così l'annulla vede un solo passo.
  - `void raw(Runnable edit)`: esegue `edit` senza adattamenti. Serve alle modifiche del programma: barra, caselle, `ListContinuation`, sessione e annulla/ripeti.
- **Backspace/Canc senza selezione.** Il carattere da cancellare è il grafema visibile precedente o successivo, saltando i gruppi nascosti. Va calcolato in `EditRules.backspaceRange(text, hidden, caret)` / `deleteRange(...)`, poi l'intervallo va ad `adjust`.

- [ ] **Step 1: Test puri.**
  - `adjust("**ab**",…,6,6,"c")` inserisce a 6, quindi il testo diventa `**ab**c`.
  - Selezione `**bo` (0..4) di `**bold**` cancellata: il risultato è `**ld**`.
  - L'ultima lettera di `**a**` cancellata: il risultato è `""`.
  - `backspaceRange("x **a**", h, 7)` è (4,5), cioè la `a`, e il testo diventa `x `.
  - `deleteRange` con `😀` dentro `**😀**` toglie entrambe le unità del surrogato.
  - Replace della tastiera su (0,8) di `**bold**` con "bald" dà `**bald**`. Regola: se l'intervallo copre esattamente un segno intero e il testo nuovo non contiene segni, il testo va dentro i segni.
  - Incollare `**x**` a 0 in `ab` dà `**x**ab`.
- [ ] **Step 2: Test UI.**
  - `typingAfterBoldWritesOutsideIt`.
  - `backspaceOverBoldEatsTheLetterNotTheMarks`.
  - `oneUndoTakesBackAnAdjustedDelete`.
  - `pastedMarkdownStaysAsIs`.
- [ ] **Step 3:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 4: Implementazione.**
  - Il campo `area` diventa `new MarkdownTextArea()`.
  - Tutte le modifiche del programma in `MarkdownEditor`, cioè le chiamate dirette a `area.replaceText`, `insertText` e `deleteText` fuori dai rami di scrittura dell'utente, vanno avvolte in `area.raw(...)`.
  - I rami BACK_SPACE e DELETE di `handleKey` usano `backspaceRange`/`deleteRange`. `deleteSurroundingText` del bridge usa gli stessi.
- [ ] **Step 5:** Eseguire tutto `LiveEditorUiTest`, `ThotEditorUiTest` ed `EditRulesTest`. Atteso: PASS.
- [ ] **Step 6:** Commit con il messaggio `Route every edit through one place that keeps the marks whole`.

### Task 4: Prefissi di riga (titolo, elenco, citazione)

**Files:** Modify `EditRules.java`, `MarkdownEditor.handleKey`, `ListContinuation` se serve, test.

**Interfaces:**
- Produces: `static Edit backspaceAtPrefix(String text, List<InlineMarks.LinePrefix> prefixes, int caret)`.
  - Restituisce null se `caret` non è la `end` di un prefisso.
  - Altrimenti toglie il prefisso. In un `QUOTE+TASK` toglie prima la parte interna (`- [ ] `), poi al Backspace successivo il `> `.
  - Il cursore va al nuovo inizio del testo.

- [ ] **Step 1: Test puri.**
  - `## Titolo`, Backspace a 3: il testo diventa `Titolo` e il cursore va a 0.
  - `> - [ ] a`, Backspace a 8: il testo diventa `> a`. Backspace di nuovo: diventa `a`.
  - Su `a\n- b` con il cursore a 4 (dopo `- `), un Backspace dà `a\nb`.
- [ ] **Step 2: Test UI.**
  - `backspaceAtAHeadingsStartMakesItText`.
  - `enterOnAnEmptyItemEndsTheList`: verificare se `ListContinuation` lo fa già, e in quel caso tenere solo il test.
  - `enterInAQuoteContinuesIt`, `enterOnAnEmptyQuoteLineEndsIt`.
- [ ] **Step 3:** Eseguire i test. Atteso: FAIL dove manca il comportamento.
- [ ] **Step 4:** Implementare. Il ramo BACK_SPACE chiama prima `backspaceAtPrefix`, e questo sostituisce il ciclo attuale su `listItems`. Invio sulle citazioni va in `ListContinuation.onEnter`.
- [ ] **Step 5:** Eseguire i test. Atteso: PASS.
- [ ] **Step 6:** Commit con il messaggio `Backspace and Enter treat a line's prefix as one thing`.

### Task 5: Barra di stile senza selezione

**Files:** Modify `MarkdownEditor.wrapSelection`, `FormatBar.java`, test.

**Interfaces:**
- Produces:
  - `MarkdownEditor.pendingStyle()`, una `ObjectProperty<String>` con il segno in attesa (`"**"`, `"*"`, `"~~"`) oppure null. `FormatBar` la usa per evidenziare il pulsante.
  - `static int[] wordAt(String text, boolean[] hidden, int caret)`, in `EditRules`: l'intervallo della parola visibile attorno al cursore, oppure null se il cursore è tra due spazi, a inizio o fine riga vuota.

- [ ] **Step 1: Test UI.**
  - `boldWithTheCaretInAWordBoldsTheWord`: "ciao mondo" con il cursore in "mondo" dà `ciao **mondo**`.
  - `boldWithNoWordBoldsWhatIsWrittenNext`: riga vuota, Grassetto, scrivere "ab", e il risultato è `**ab**` con il cursore tra `b` e `**`.
  - `pendingBoldIsDroppedByMovingTheCaret`.
  - `neverEmptyMarks`: Grassetto e poi Grassetto di nuovo non lasciano `****`.
  - `boldPressedAgainWhereItEndsLeavesIt` va adattato: il cursore esce dallo stile e il grassetto resta.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3: Implementazione.**
  - `wrapSelection` senza selezione: se `wordAt` non è null, avvolge la parola. Altrimenti imposta `pendingStyle`.
  - Il primo carattere scritto con uno stile in attesa viene inserito come `segno + carattere + segno`, attraverso `raw`, e il cursore va dopo il carattere.
  - Uno spostamento del cursore non causato da questa scrittura azzera lo stato.
- [ ] **Step 4:** Eseguire i test. Atteso: PASS.
- [ ] **Step 5:** Commit con il messaggio `Bold, italic and strike from the bar never leave empty marks`.

### Task 6: Link senza simboli

**Files:** Modify `MarkdownEditor.followLinkAt` e `TouchTextEditing` (il ramo che chiama `followLinkAt`), stringhe i18n, test.

**Interfaces:**
- Produces: `void linkMenu(InlineMarks.Mark link, Node anchor)`. È un `shell.showActions` con tre voci:
  - "Apri link", che segue il link come oggi;
  - "Modifica link", un prompt con due campi (testo e destinazione) che riscrive il Markdown del segno con `raw`;
  - "Rimuovi link", che lascia il solo testo.
- Chiavi i18n: `link.open`, `link.edit`, `link.remove`, `link.text`, `link.target`, in italiano e in inglese.
- **Sul PC:** il clic normale mette il cursore, Ctrl+clic apre il link, il clic destro sul link apre il menu.
- **Sul telefono:** il tocco su un link apre il menu.

- [ ] **Step 1: Test UI.**
  - `ctrlClickOpensALinkAPlainClickPlacesTheCaret`.
  - `editingALinkRewritesItsMarkdown`: chiamare l'azione di modifica direttamente, con i valori del prompt finti, partendo da `[a](x)`. Atteso: `[b](y)`.
  - `removingALinkKeepsItsText`.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare. `followLinkAt` non usa più `revealedLines()` per decidere.
- [ ] **Step 4:** Eseguire i test. Atteso: PASS.
- [ ] **Step 5:** Commit con il messaggio `Links show only their text; a menu opens, edits or removes them`.

### Task 7: Prova sul telefono

- [ ] **Step 1:** Lanciare l'intera suite `thot-core`, `thot-ui`. Atteso: gli stessi 14 errori di schermo e nessun altro.
- [ ] **Step 2:** Comando APK dei Global Constraints, poi `adb install -r`. Atteso: `Success`.
- [ ] **Step 3: Sul telefono**, in una nota di prova creata apposta, senza toccare le note dell'utente:
  1. Scrivere `**ciao**`: i simboli spariscono.
  2. Frecce e tocchi attorno al grassetto.
  3. Backspace dentro e ai bordi.
  4. Suggerimento della tastiera su una parola in grassetto.
  5. Titolo con `# ` e Backspace a inizio titolo.
  6. Elenco puntato e caselle.
  7. Tocco su un link.

  Fare screenshot con `adb exec-out screencap -p`.
- [ ] **Step 4:** Consegnare l'APK all'utente per la sua prova.

---

## Tappe successive (ognuna con un suo piano quando arriva il turno)

- **Tappa 2, callout:** isola solo nell'editor, `Islands.isIsland` con un parametro `editor`.
  - Classi di paragrafo `callout-paragraph`, `callout-first` e `callout-<tipo>`.
  - `> [!tipo]` e `> ` diventano prefissi di `InlineMarks`.
  - Menu del tipo sull'icona, e Invio/Backspace come per le citazioni.
  - Un callout con dentro tabelle, codice o altri callout resta un'isola e si modifica da un prompt.
- **Tappa 3, codice:** le righe di recinto diventano prefissi nascosti, con le classi `code-paragraph`, `code-first` e `code-last`.
  - Etichetta del linguaggio, e la riga dopo un blocco finale si crea solo su richiesta.
- **Tappa 4, tabelle:** `TablePanel`, con una griglia di celle (ognuna una `MarkdownTextArea` di una riga con le regole della tappa 1) e le operazioni su righe e colonne.
  - `TableMarkdown.parse/format`, con andata e ritorno e i `\|`.
  - Nessuna scrittura se nulla è cambiato. La barra "Tabella" apre il pannello vuoto.
- **Tappa 5:** le isole restanti (immagine, formula, nota a piè di pagina, linea orizzontale) non tornano mai grezze e hanno i loro prompt o menu. Il front matter è nascosto e sostituito dalla riga "Proprietà · N".

# Editor senza simboli: design

Data: 2026-11-28. Branch di partenza: `granito-sabbia`.

## Intento

L'utente vuole un editor "più snello e meno macchinoso". Mentre scrive deve vedere la nota solo come risultato finito: grassetto, titoli, elenchi, tabelle, callout, codice. Non deve mai vedere i simboli Markdown (`**`, `#`, `- [ ]`, `|`, `> [!tip]`, gli spazi tra i segni di codice), nemmeno sulla riga dove sta il cursore. Oggi l'editor mostra quei simboli sulla riga del cursore, e un blocco disegnato torna testo grezzo per intero quando lo si tocca. Questo passaggio "disegnato → grezzo → disegnato" è ciò che l'utente trova macchinoso.

L'utente scrive sia sul telefono (Android) sia sul PC. Il telefono è il caso più delicato.

## Obiettivi

- Nessun simbolo Markdown visibile durante la scrittura normale, su ogni riga, cursore compreso.
- Si continua a scrivere testo normalmente: il cursore, la selezione, il copia/incolla e l'annulla funzionano come oggi.
- Gli elementi si creano dalla barra di formattazione, oppure scrivendo le scorciatoie Markdown che si trasformano subito (`# `, `- `, `- [ ] `, `> `, `**testo**`).
- Callout e blocchi di codice si modificano scrivendo direttamente dentro il loro riquadro.
- Le tabelle si modificano senza mai vedere i `|`.

## Non-obiettivi

- Il file resta Markdown puro, identico a oggi. Nessun formato nuovo, niente HTML: la nota deve restare leggibile da Obsidian e da qualsiasi editor di testo.
- L'editor non si riscrive da zero e resta su RichTextFX (approccio A, scelto dall'utente).
- Non si modificano le tabelle cella per cella dentro il testo della nota (lo farebbe solo un editor a blocchi).

## Anti-obiettivi (sarebbe un fallimento anche se funziona)

- Perdere o alterare il testo della nota: un simbolo nascosto cancellato per sbaglio, un grassetto che si "rompe", una tabella riscritta male.
- Peggiorare la scrittura sul telefono: la tastiera, il cursore che salta, lo scorrimento, la lentezza nel digitare.
- Un cursore che si "incastra" o che sparisce dentro simboli invisibili, cioè frecce o tocchi che sembrano non fare nulla.

## Vincoli

- **RichTextFX 0.11.4.** Il documento è il testo Markdown, e lo stile è dato da classi CSS su intervalli di caratteri.
  - Un carattere nascosto (`.md-hidden`, `font-size: 0.01px`) esiste ancora nel testo. Il cursore può fermarcisi e la selezione lo include.
  - Ogni riga (paragrafo) può avere un solo "graphic" a sinistra. I blocchi disegnati (`Islands`) usano proprio quello.
  - Un nodo non si può inserire a metà riga.
- **Android (GluonFX, JavaFX 21-ea).**
  - L'input passa da `ThotInputBridge` (composing text, `commitText`, `deleteSurroundingText`) e il tocco da `TouchTextEditing`.
  - Ogni cambiamento va provato sul telefono vero.
  - Una build APK richiede circa 5 minuti.
- **Prestazioni.** Ci sono test e cache che evitano di ridisegnare a ogni tasto: `restyleWhatChanged`, `islandViews`, `writingALetterLeavesTheDrawingsAsTheyAre`. Non vanno peggiorati.
- **Un solo editor per tutte le piattaforme** (`MarkdownEditor`, flag `live` sempre vero).

## Com'è oggi (punti da toccare)

- **Righe del cursore.** `MarkdownEditor.revealedLines()` (circa riga 554) indica le righe del cursore. Lì `MarkdownHighlighter.applyLive` non nasconde i `MARKER`.
- **Isole.** `findIslands` (riga 576) salta i blocchi che toccano quelle righe, per cui una tabella o un callout toccato torna grezzo.
- **Elenchi.** Le voci hanno il simbolo nascosto e un `MarkView` (pallino, numero, casella) disegnato a fianco. Il simbolo ricompare solo quando il cursore "entra" nella voce (`openItems`, `snapToItemText`).
- **Blocchi disegnati (isole).** Sono tabelle, regole, note a piè di pagina, codice, callout (`> [!tipo]`), immagini sole sulla riga e paragrafi con formule (`Islands.isIsland`). Vengono disegnati da `MarkdownReader.renderBlockOf` come graphic, e il loro testo è nascosto con `md-island`.
- **Barra.** `table()`, `callout()` e `codeBlock()` inseriscono testo grezzo.
- **Via di fuga.** C'è già "Modifica come testo" (`toggleEditAsText`) nel menu Altro.

## Approcci considerati

1. **A, scelto dall'utente: nascondere sempre i simboli dentro l'editor attuale.** Gli elementi di testo sono stili, i callout e il codice diventano paragrafi stilizzati in cui si scrive, le tabelle si modificano in un pannello. È incrementale, a basso rischio su Android, e si consegna a tappe. Il limite è che la tabella si modifica in un pannello e non direttamente nella nota.
2. **B: editor a blocchi riscritto da zero (stile Notion).** È il risultato più vero, ma è una riscrittura totale, con un rischio alto sulla tastiera Android e mesi di lavoro. Scartato.
3. **C: rendere modificabili solo i blocchi.** È piccolo, ma i simboli restano sulla riga del cursore, cioè il problema principale. Scartato.

## Design

### 1. Simboli mai visibili sul testo

**Mai mostrati.** `revealedLines()` restituisce un intervallo vuoto anche con il fuoco nell'editor. Le uniche eccezioni sono "Modifica come testo" e la ricerca (`findReveal`), che restano come oggi. Lo stesso vale per `openItems`: il simbolo di una voce di elenco non ricompare mai.

**Il cursore non si ferma nei simboli.**
- Si generalizza `snapToItemText` a ogni gruppo di caratteri `HIDDEN`.
- Quando il cursore (senza selezione) finisce dentro un gruppo nascosto, viene spostato al bordo nella direzione del movimento. Con freccia o tocco a destra va alla fine del gruppo, a sinistra all'inizio.
- Il risultato è che ogni pressione di freccia sposta visibilmente il cursore di un carattere visibile.

**Scrivere ai bordi di uno stile.**
- Un carattere scritto subito dopo `**grassetto**` va fuori dal grassetto, dopo i `**` di chiusura.
- Un carattere scritto subito prima del grassetto va prima dei `**` di apertura.
- Per scrivere dentro, si mette il cursore tra due lettere del grassetto.

**Cancellare.**
- Backspace o Canc su un bordo salta i simboli nascosti e cancella il carattere visibile accanto.
- Quando un grassetto, corsivo o barrato resta vuoto, i suoi simboli vengono rimossi insieme all'ultimo carattere.
- Backspace all'inizio del testo di un titolo, di una voce di elenco o di una citazione toglie il prefisso: `## `, `- `, `- [ ] ` o `> `. La riga diventa testo normale e non si unisce a quella sopra.
- Un secondo Backspace unisce le righe come oggi.

**Invio.**
- Invio in una voce di elenco crea una nuova voce. Questo esiste già: `enterInATaskListGivesTheNewLineItsBoxAtOnce`.
- Invio su una voce vuota termina l'elenco e toglie il prefisso.
- Invio dentro una citazione continua con `> `, mentre su una riga di citazione vuota la termina.

**Selezione e copia.**
- La selezione include i simboli nascosti che stanno dentro di essa. Copiando si ottiene il Markdown, così incollando in Thot o in Obsidian la formattazione resta.

**Cancellare o sovrascrivere una selezione che taglia uno stile** *(scelta di chi scrive il design)*
- Si rimuovono solo i caratteri visibili, e i simboli dello stile restano intorno a ciò che rimane. Per esempio, selezionare "bo" in **bold** e cancellare lascia **ld** in grassetto.
- Se dello stile non resta nulla di visibile, i suoi simboli vengono tolti.
- La regola vale per ogni via di modifica: tastiera, taglia, incolla, `commitText` e `deleteSurroundingText` di Android. Va quindi messa in un unico punto, dove passano tutte le sostituzioni di testo.

**Grassetto, corsivo e barrato dalla barra senza selezione** *(scelta di chi scrive il design)*
- Se il cursore è dentro una parola, lo stile si applica a quella parola.
- Altrimenti si attiva uno stile "in attesa", con il pulsante evidenziato. Le lettere che scrivi dopo nascono già in grassetto: i `**` vengono scritti intorno alla prima lettera e il cursore resta dentro.
- Lo stile in attesa si annulla spostando il cursore o premendo di nuovo il pulsante.
- `****` vuoto non viene mai inserito.

**Link.**
- `[testo](url)` mostra solo "testo", e lo stesso vale per `[[nota|nome]]`.
- Un tocco su un link mostra un piccolo menu con "Apri", "Modifica link" e "Rimuovi link". Oggi il tocco sul link lo segue (`followLinkAt`).
- "Modifica link" apre un prompt con testo e URL o nota, poi riscrive il Markdown.
- Sul PC, il clic normale mette il cursore e Ctrl+clic apre il link.

**Scorciatoie Markdown.** Le scorciatoie scritte a mano funzionano già da sole, perché il testo è Markdown. `**ciao**` si nasconde appena viene chiuso. `# ` a inizio riga diventa titolo appena si scrive lo spazio, e lo stesso vale per `- ` e `1. `. Finché un segno non è chiuso (per esempio `**ciao` senza i `**` finali) resta visibile come testo normale. È accettato.

### 2. Callout come testo modificabile

- Un callout (`> [!tipo] Titolo` seguito da righe `> `) non è più un'isola. Si toglie da `Islands.isIsland` solo per l'editor, mentre la lettura e Thot web continuano a disegnarlo com'è.
- Diventa una serie di paragrafi con lo stile del callout:
  - sfondo e barra laterale del colore del tipo;
  - la prima riga mostra l'icona e il titolo (o il nome del tipo se il titolo manca), con `> [!tipo]` nascosto;
  - le righe successive hanno `> ` nascosto.
- Si scrive direttamente dentro. Invio aggiunge una riga `> ` al callout, Invio su una riga vuota del callout ne esce.
- Un tocco sull'icona del callout apre un menu per cambiare il tipo (nota, consiglio, attenzione e gli altri supportati dal lettore) o rimuovere il callout. Rimuoverlo tiene il testo e toglie i simboli.
- Un callout chiudibile (`[!tip]-`) si mostra sempre aperto nell'editor.
- **Callout con dentro altri blocchi** *(scelta di chi scrive il design)*: vale per i callout che contengono una tabella, un blocco di codice o un altro callout, cosa rara. Restano disegnati come oggi e non tornano grezzi. Un tocco apre un prompt con il loro contenuto, e da lì si può usare "Modifica come testo". Elenchi e citazioni dentro un callout invece si scrivono normalmente, perché sono testo.
- La barra "Callout" inserisce `> [!note]` con una riga vuota pronta, e il cursore va nella riga vuota.

### 3. Blocchi di codice come testo modificabile

- I blocchi di codice delimitati da ``` non sono più isole nell'editor. Le righe ``` sono nascoste, e quelle in mezzo hanno lo stile del codice: carattere monospaziato, sfondo del blocco e angoli sulla prima e sull'ultima riga.
- In alto a destra del blocco c'è un'etichetta con il linguaggio, che si tocca per cambiarlo.
- Invio dentro il blocco va a capo nel codice. Per uscire si usa la freccia giù o un tocco dopo il blocco.
- Se il blocco è l'ultimo elemento della nota, il file non viene toccato aprendolo. *(scelta di chi scrive il design)* La riga vuota dopo il blocco si crea solo quando serve: con un tocco sotto il blocco o con la freccia giù dall'ultima riga del blocco. Lo stesso vale dopo una tabella o un callout finali.
- I blocchi indentati di 4 spazi restano isole come oggi, perché sono rari.

### 4. Tabelle in un pannello

- La tabella resta disegnata come oggi (isola), e non torna mai grezza.
- Toccandola si apre un **pannello Tabella**: un foglio a schermo intero sul telefono, un dialogo sul PC. Contiene:
  - una griglia di celle modificabili, con la prima riga come intestazione;
  - aggiungi riga o colonna, elimina riga o colonna, sposta riga su o giù, allineamento della colonna;
  - "Fatto" e "Annulla". "Elimina tabella" rimuove il blocco dalla nota.
- Ogni cella si modifica formattata, come la nota: grassetto, corsivo, barrato, codice e link già applicati e senza simboli, con i pulsanti per applicarli. *(scelta dell'utente)* Sotto c'è un piccolo editor di una riga che segue le stesse regole del punto 1.
- Con "Fatto" la tabella viene riscritta come Markdown pulito, con colonne allineate e i `|` dentro le celle protetti con `\|`. La modifica entra nell'annulla come un unico passo.
- Se nessuna cella è cambiata, "Fatto" non tocca il file: la tabella resta identica, byte per byte. *(scelta di chi scrive il design)*
- La barra "Tabella" apre lo stesso pannello vuoto, 2 colonne per 2 righe, e alla conferma lo inserisce nella posizione del cursore.

### 5. Gli altri blocchi disegnati

Restano isole e non tornano mai grezzi.
- **Immagine:** il tocco la apre nel visore, come oggi. Il menu del visore offre "Rimuovi dalla nota".
- **Formula** (paragrafo con `$…$`): il tocco apre un prompt con il testo del paragrafo.
- **Nota a piè di pagina:** il tocco apre un prompt con il testo.
- **Linea orizzontale:** il tocco la seleziona. Canc o Backspace la rimuovono.

### 6. Proprietà (front matter)

- Il blocco YAML in cima non si vede più nell'editor. Al suo posto c'è una riga sottile "Proprietà · N" che apre il pannello Info sulla scheda Proprietà (già esistente).
- La modifica delle proprietà da quel pannello non fa parte di questo lavoro. Se oggi il pannello è in sola lettura, per cambiarle resta "Modifica come testo".

### 7. Via di fuga

"Modifica come testo" resta nel menu Altro e mostra tutto il Markdown, come oggi.

## Consegna a tappe

Ogni tappa termina con test verdi, un APK installato sul telefono dell'utente e una sua prova. L'ordine segue quello che l'utente usa di più e il rischio crescente:

1. Testo senza simboli: punto 1, compresi i link.
2. Callout: punto 2.
3. Codice: punto 3.
4. Tabelle: punto 4.
5. Altri blocchi e proprietà: punti 5 e 6.

## Test

- I test di `LiveEditorUiTest` che oggi verificano "il Markdown compare sulla riga del cursore" vanno riscritti per verificare il contrario. Tra questi `theMarkdownShowsOnlyOnTheLineBeingWrittenAndTakesNoRoomElsewhere` e `tablesAndCodeAreDrawnAsInReadModeAndShowTheirMarkdownWhenWrittenIn`.
- Servono test nuovi per ogni regola:
  - movimento del cursore che salta i simboli;
  - scrittura e cancellazione ai bordi;
  - Backspace su un prefisso e Invio negli elenchi, nelle citazioni e nei callout;
  - riscrittura delle tabelle andata e ritorno, con celle che contengono `|`, celle vuote e allineamenti;
  - cambio del tipo di callout.
- Ogni tappa va provata sul telefono, scrivendo con la tastiera vera: digitazione, cancellazione, cursore e tastiera che resta aperta.

## Lasciato a chi costruisce

- Come generalizzare lo "scatto" del cursore: listener sulla posizione oppure filtro sugli eventi di tasti e tocchi. Va scelto in base a cosa regge con `ThotInputBridge`.
- La struttura interna degli stili del callout e del codice: classi di paragrafo, sullo stesso modello di `quote-paragraph` e `heading-paragraph`.
- L'aspetto del pannello Tabella, coerente con il design system granito-sabbia.
- Quali test esistenti adattare e quali sostituire.

# Guida a Thot

Benvenuto! Questa nota spiega Thot passo per passo, dall'inizio. Non serve sapere niente di informatica: segui i passi nell'ordine e prova mentre leggi.

Nella guida trovi due simboli:

- **📱 Telefono**: cosa toccare sull'app Android.
- **🖥️ Computer**: cosa cliccare o premere sull'app per computer.

Quando non c'è nessun simbolo, il passo è uguale su entrambi.

> [!tip] Consiglio
> Questa guida è una nota come le altre. Puoi modificarla, scriverci sopra per fare pratica o cancellarla. Se la cancelli e la rivuoi, vai in **Impostazioni → Avanzate → Guida → Aggiungi la guida**.

## Indice

Tocca un capitolo per andarci subito. Per tornare qui, usa il pulsante **↑** che compare in basso a destra quando scorri una nota lunga.

- [[#1. Cos'è Thot e dove sono i tuoi file|1. Cos'è Thot e dove sono i tuoi file]]
- [[#2. Muoversi nell'app|2. Muoversi nell'app]]
- [[#3. Le note: creare, aprire, organizzare|3. Le note: creare, aprire, organizzare]]
- [[#4. Scrivere|4. Scrivere]]
- [[#5. Markdown in pratica|5. Markdown in pratica]]
- [[#6. Collegare le note|6. Collegare le note]]
- [[#7. Immagini e allegati|7. Immagini e allegati]]
- [[#8. Cercare|8. Cercare]]
- [[#9. Versioni: tornare indietro|9. Versioni: tornare indietro]]
- [[#10. Esportare|10. Esportare]]
- [[#11. Finanze|11. Finanze]]
- [[#12. Protezione con PIN|12. Protezione con PIN]]
- [[#13. Impostazioni|13. Impostazioni]]
- [[#14. Sincronizzare tra i tuoi dispositivi|14. Sincronizzare tra i tuoi dispositivi]]
- [[#15. Solo sul computer: scorciatoie e funzioni extra|15. Solo sul computer: scorciatoie e funzioni extra]]
- [[#16. Usare Thot con un'AI|16. Usare Thot con un'AI]]
- [[#17. Problemi comuni|17. Problemi comuni]]

## 1. Cos'è Thot e dove sono i tuoi file

### Le parole da conoscere

- **Nota**: un foglio dove scrivi. Ogni nota è un file di testo con estensione `.md`.
- **Vault**: la cartella che contiene tutte le tue note. Thot lavora sempre dentro un vault.
- **Markdown**: un modo semplice di formattare il testo con pochi simboli, per esempio `**grassetto**`. Non è obbligatorio: puoi anche scrivere testo normale.

### I tuoi file restano tuoi

- Le note sono file normali nella cartella del vault. Puoi aprirle con qualsiasi programma di testo, anche senza Thot.
- Thot non manda niente su internet e non ha un cloud.
- Il salvataggio è automatico: dopo ogni modifica, in alto sotto il titolo compare **Salvato**.

### Dove si trova il vault

- **📱 Telefono**: al primo avvio Thot mostra la schermata di benvenuto. Tocca **Crea un vault** per crearne uno nuovo, oppure **Apri una cartella** per usarne uno che hai già. Se lasci la posizione proposta, il vault sta nella memoria interna dell'app e le altre app (per esempio un programma di sincronizzazione) non possono vederlo. Se vuoi una cartella visibile, leggi il capitolo 13.
- **🖥️ Computer**: il vault è la cartella che hai scelto quando l'hai creato o aperto.

Per vedere il percorso: **Impostazioni → Vault**.

## 2. Muoversi nell'app

### 📱 Telefono

In basso c'è una barra con cinque pulsanti:

1. **Note**: l'elenco delle note.
2. **Cerca**: la ricerca in tutto il vault.
3. **Nuova**: crea una nuova nota (o una nuova transazione, se usi Finanze).
4. **Finanze**: entrate e uscite.
5. **Impostazioni**: la lingua, il tema, il vault e il resto.

Il **Grafo** si apre dall'icona in alto nell'elenco delle note.

Per vedere il vault come un **albero** di cartelle, note e altri file, nella schermata **Note** scorri il dito da sinistra verso destra, oppure tocca l'icona del **pannello** accanto a **Tutte**. Parti un po' dentro lo schermo: dal bordo, Android lo prende come il gesto Indietro. Tocca una cartella per aprirla o chiuderla, una nota o un file per aprirlo. Per chiudere l'albero scorri verso sinistra, tocca di nuovo l'icona del pannello o premi Indietro.

Quando apri una nota, la barra sparisce per lasciare spazio al testo. Per tornare indietro tocca la **freccia ←** in alto a sinistra.

### 🖥️ Computer

A sinistra c'è una colonna con le stesse voci: **Note**, **Cerca**, **Nuova**, **Finanze**, e in basso **Grafo** e **Impostazioni**. Puoi usare anche la tastiera (capitolo 15).

La voce **Albero** apre, accanto all'elenco delle note, il vault come albero di cartelle, note e altri file.

## 3. Le note: creare, aprire, organizzare

### Creare una nota

1. Tocca **Nuova** (📱 nella barra in basso, 🖥️ nella colonna a sinistra) oppure il **+** in alto nell'elenco delle note.
2. 📱 Se compare un menu, scegli **Nuova nota**.
3. Si apre una nota chiamata **Nuova nota**. Scrivi subito: il testo si salva da solo.

La prima riga che inizia con `# ` è il titolo visibile. Per cambiare il nome del file usa **Rinomina** (vedi sotto).

### Aprire una nota

Nella schermata **Note**, tocca (o clicca) la nota. Le note più recenti sono in cima.

### Organizzare con l'albero

Nell'albero (vedi il capitolo 2) ogni riga ha i tre puntini **···**:

- **Cartella**: **Nuova sottocartella**, **Colore**, **Rinomina**, **Elimina**. Per una cartella nella radice del vault tocca l'icona in alto a destra nell'albero. Se la cartella contiene note, Thot chiede conferma due volte.
- **Nota**: **Rinomina**, **Sposta**, **Colore**, **Elimina**, come nell'elenco delle note.
- **Altro file** (immagine, PDF...): **Rinomina**, **Sposta**, **Elimina**. Rinominando o spostando, i collegamenti nelle note si aggiornano da soli. Prima di eliminare, Thot avvisa se una nota usa quel file.

Quello che elimini finisce nel cestino del vault, la cartella nascosta `.thot/trash`. I file della cartella **Finanze** non hanno i puntini: li gestisce la sezione Finanze. Una cartella vuota non passa all'altro dispositivo con la sincronizzazione, finché non ci metti un file.

### Trovare una nota nell'elenco

- Scrivi nella casella **Cerca nel vault**, in alto: l'elenco si filtra mentre scrivi (titolo, cartella, tag e testo).
- Sotto ci sono i filtri **Tutte** e **Segnalibri**, e i pulsanti dei tag più usati (per esempio `#lavoro`).

### Il menu ··· di una nota

Ogni nota ha un pulsante **···**. 🖥️ Puoi anche fare clic destro sulla nota. Contiene:

| Voce | Cosa fa |
| --- | --- |
| **Apri** | Apre la nota. |
| **Rinomina** | Cambia il nome. Thot aggiorna da solo i collegamenti che puntano alla nota. |
| **Sposta** | La mette in un'altra cartella. Puoi anche creare una **Nuova cartella**. |
| **Duplica** | Crea una copia. |
| **Aggiungi ai segnalibri** | La mette tra i **Segnalibri** per trovarla subito. |
| **Colore** | Sceglie il colore del pallino della nota (vedi sotto). |
| **Condividi** | 📱 La manda a un'altra app, come testo o come PDF. |
| **Esporta** | La salva come Markdown, HTML o PDF (capitolo 10). |
| **Versioni** | Mostra le versioni precedenti (capitolo 9). |
| **Elimina** | La sposta nel cestino del vault. |

Lo stesso menu c'è anche dentro una nota aperta, con il **···** in alto a destra.

### Dare un colore alle note e alle cartelle

Ogni nota ha un pallino colorato nell'elenco, e di solito prende il colore della sua cartella. Per sceglierlo tu, apri **···** e tocca **Colore** (anche sul menu di una cartella nell'albero): scegli tra **Blu**, **Terracotta**, **Ocra**, **Malva**, **Verde** e **Sabbia**, oppure **Nessun colore**. Se una nota o una cartella ha un colore scelto, compare anche **Automatico**, che la fa tornare a seguire la sua cartella. I colori si salvano nel file `.thot-colors.yml` nel vault e passano agli altri dispositivi con la sincronizzazione.

> [!note] Le cartelle
> Le cartelle si creano solo da **Sposta → Nuova cartella**. L'elenco mostra sempre tutte le note insieme, dalla più recente.

> [!warning] Spostare non aggiorna i collegamenti
> **Rinomina** aggiorna i collegamenti alla nota, **Sposta** no. Dopo uno spostamento controlla i link che puntavano alla nota.

### 📱 Condividere con altre app

**Da Thot a un'altra app.** Apri **··· → Condividi** e scegli:

- **Come testo**: la nota arriva pulita, senza i simboli del Markdown, pronta da leggere in una chat o in una mail. Le attività restano caselle, spuntate o no.
- **Come PDF**: la nota impaginata, con le immagini.

Poi scegli l'app: WhatsApp, Telegram, la mail, Quick Share... I riepiloghi delle finanze (capitolo 11) restano sempre fuori.

**Da un'altra app a Thot.** In qualsiasi app, condividi un testo, un link, una foto o un PDF e scegli **Thot**. Nel riquadro **Aggiungi a…**:

- **Nuova nota**: crea una nota con quello che hai condiviso.
- **Nota esistente**: scegli la nota e il contenuto viene aggiunto in fondo.

I link diventano cliccabili e le foto vanno nella cartella degli allegati, già inserite nella nota. Funziona anche se Thot è chiuso; se hai il PIN, Thot te lo chiede prima.

### Il cestino

**Elimina** non cancella davvero la nota: la sposta nella cartella nascosta `.thot/trash` dentro il vault, in una sottocartella con data e ora. Thot non ha (ancora) un pulsante per ripristinarla: per recuperarla, riporta il file nella cartella del vault con un gestore di file.

## 4. Scrivere

### Leggere e scrivere nella stessa nota

Non ci sono modalità da cambiare: la nota è sempre impaginata, con titoli, tabelle, immagini e caselle da spuntare, e ci scrivi direttamente. Tocca un link, un tag, una casella o un'immagine e Thot fa quello che ti aspetti; tocca il testo e scrivi.

Nelle note lunghe, quando scorri verso il basso compare in basso a destra il pulsante **↑**: toccalo per tornare subito all'inizio.

### Scrivere senza vedere i simboli

La nota ha già il suo aspetto finito mentre scrivi, su telefono e computer: non vedi mai simboli come `**`, `#` o `|`, nemmeno dove sta il cursore. Scrivi e basta, e il testo si formatta mentre lo scrivi:

- Premi **Grassetto** (o scrivi `**parola**`) e quello che scrivi dopo viene in grassetto. Per i titoli e gli elenchi puoi anche scrivere all'inizio della riga `# `, `- ` o `1. ` seguiti da uno spazio.
- Il cursore si muove una lettera alla volta: i simboli nascosti non lo fermano e non si cancellano per sbaglio. **Backspace** all'inizio di un titolo, di un elenco o di una citazione toglie prima il segno e lascia il testo.
- Alcune parti si modificano direttamente nel loro riquadro (callout e codice). Altre si toccano e si apre un pannello o un riquadro: tabelle, immagini, formule, note a piè di pagina e linee orizzontali (capitolo 5).
- Un segno non ancora chiuso (per esempio `**ciao` senza i `**` finali) resta visibile come testo normale, finché non lo chiudi.

### Scrivere tutta la nota come testo

Se preferisci vedere tutta la nota con i suoi simboli Markdown, apri **··· → Modifica come testo**. È comodo per ritoccare in blocco una tabella o le proprietà. Per tornare alla nota impaginata: **··· → Mostra la nota formattata**.

### Annullare e ripetere

**Annulla** e **Ripeti** (nella barra, 🖥️ anche Ctrl+Z e Ctrl+Maiusc+Z) tornano indietro o avanti di un'azione alla volta: una parola scritta, una tabella confermata, un blocco tolto. Se togli per sbaglio una tabella o un'immagine, **Annulla** la riporta.

### Trovare una parola nella nota

Apri **··· → Trova nella nota** e scrivi la parola. Vedi quante volte compare (per esempio **2 di 5**); le frecce **Precedente** e **Successivo** ti portano da una all'altra.

### Salvataggio e conteggio

- Il salvataggio è automatico, mezzo secondo dopo che smetti di scrivere.
- Sotto il titolo vedi **Salvataggio…**, poi **Salvato**. Se compare un errore, tocca **Riprova**.
- In basso c'è il conteggio di **parole** e **caratteri**.

### La barra di formattazione

In Scrittura, la barra con le icone ha questi pulsanti, da sinistra:

1. **Annulla** e **Ripeti**
2. **Grassetto**, **Corsivo**, **Titolo**
3. **Attività** (casella da spuntare), **Elenco**, **Citazione**, **Codice**, **Link**, **Wikilink**
4. **Tabella**, **Formula**, **Callout**, **Allegato**, **Emoji** (🖥️ solo sul computer)

I pulsanti di stile (**Grassetto**, **Corsivo**, **Titolo**, **Attività**, **Elenco**, **Citazione**, **Codice**, **Callout**...) si accendono quando il punto dove sei è già in quello stile, e si spengono toccandoli di nuovo: come un interruttore. Uso tipico: seleziona una parola, poi tocca **Grassetto**; per toglierlo, tocca di nuovo. Senza selezione, dentro una parola lo stile si applica alla parola; altrimenti si accende e vale per quello che scrivi dopo.

**Tabella**, **Formula** e **Allegato** inseriscono il blocco su righe tutte sue.

Differenze:

- **📱 Telefono**: per le emoji usa la tastiera del telefono. **Wikilink** inserisce `[[]]`: mentre scrivi il nome, Thot suggerisce le note da collegare.
- **🖥️ Computer**: **Emoji** apre una finestra con categorie e ricerca. **Wikilink** mostra l'elenco delle note da scegliere.

Anche scrivendo `[[` a mano, su telefono e computer, Thot suggerisce le note da collegare.

### Elenchi automatici

Se premi **Invio** alla fine di un elenco, Thot continua l'elenco da solo (anche numerato o con caselle). Premi **Invio** su una voce vuota per uscire dall'elenco. 🖥️ **Tab** e **Maiusc+Tab** aumentano o riducono il rientro. Lo stesso vale per le citazioni e per i callout: **Invio** su una riga vuota ne esce.

### Copiare e incollare

- **📱 Telefono**: tieni premuto su una parola. Compare il menu del telefono con **Taglia**, **Copia**, **Incolla** e **Seleziona tutto**. Trascina le maniglie per allargare la selezione.
- **🖥️ Computer**: Ctrl+C, Ctrl+X, Ctrl+V, oppure clic destro.

Quando copi, i simboli nascosti vengono con il testo: incollando in un'altra nota (o in un altro programma di Markdown) la formattazione resta.

### Solo sul computer

- Scrivi `/` all'inizio di una riga: compare un menu per inserire titoli, tabelle, callout e altro.
- Scrivi `:smile:` o `:sorriso:` e premi Spazio: diventa 😀 (si attiva in **Impostazioni → Editor → Abbreviazioni emoji**).
- Puoi incollare un'immagine con Ctrl+V o trascinare un file dentro la nota.

## 5. Markdown in pratica

Qui trovi cosa puoi scrivere in una nota e come appare. Nella nota vedi solo il risultato; sotto ogni voce c'è il testo che Thot scrive nel file, utile se un giorno apri la nota con un altro programma. Se vuoi provare a mano, copia gli esempi in una nota con **··· → Modifica come testo**, poi torna alla nota formattata.

> [!note] Il file resta Markdown
> Anche se non vedi i simboli, la nota è sempre un normale file Markdown (`.md`): niente formati speciali, la apri con qualsiasi programma di testo.

### Testo

Con **Grassetto**, **Corsivo** e **Titolo** nella barra, oppure scrivendo i segni a mano, che si nascondono appena li chiudi. Nel file:

```markdown
# Titolo grande
## Titolo medio
### Titolo piccolo

**grassetto**
*corsivo*
~~barrato~~
`codice`
```

### Elenchi e attività

Dalla barra (**Elenco**, **Attività**) o scrivendo `- `, `1. ` o `- [ ] ` all'inizio della riga. Nel file:

```markdown
- un punto
- un altro punto
  - un punto rientrato

1. primo
2. secondo

- [ ] cosa da fare
- [x] cosa fatta
```

Le caselle si spuntano con un tocco: la nota si salva da sola.

### Date e promemoria

Un'attività può avere una **scadenza** e un **promemoria**. Metti il cursore sulla riga dell'attività e tocca **Data** nella barra di formattazione (l'icona del calendario: compare solo sulle righe con la casella). Si apre **Data e promemoria**:

1. In **Scadenza** scegli **Oggi**, **Domani**, **Tra una settimana** o un giorno del calendario.
2. Per farti avvisare, accendi **Promemoria**, scegli il giorno e l'ora (**9:00**, **18:00** o un'ora scritta da te).
3. Tocca **Fatto**. **Togli** cancella scadenza e promemoria.

Nella nota la data diventa un'etichetta, per esempio **20 dic · 9:00**, con una campanella se c'è un promemoria; è rossa se la scadenza è passata e l'attività non è fatta. Tocca l'etichetta per cambiarla. **Fatto** resta spento finché l'ora del promemoria è già passata.

Nel file la data è scritta così, come fanno altre app per Markdown:

```markdown
- [ ] Pagare l'affitto 📅 2026-12-20 ⏰ 2026-12-20 09:00
```

📱 Sul telefono il promemoria arriva come notifica, anche con Thot chiuso, con qualche minuto di tolleranza. La prima volta Android chiede il permesso: se lo neghi, le notifiche si riattivano dalle impostazioni di Android. Tocca la notifica per aprire la nota. Un promemoria che scade a telefono spento non arriva dopo.

🖥️ Sul computer non ci sono notifiche: le date si vedono nella nota e nella pagina Task.

### La pagina Task

In cima all'elenco delle **Note** c'è la riga **Task**, con quante attività sono scadute e quante scadono oggi. Toccala per vedere le attività aperte di tutte le note, divise in **Scaduti**, **Oggi**, **Prossimi** e **Senza data**. Tocca la casella per spuntarla (si salva nella nota), tocca il testo per aprire la nota su quella riga. **Mostra fatti** fa vedere anche quelle già fatte.

In cima alla pagina c'è la **settimana**: sotto ogni giorno, un puntino per ogni attività (rosso se è scaduta) e un cerchietto se c'è la nota del giorno. Scorri la settimana di lato per passare alle altre. Tocca un giorno per vedere solo gli **Scaduti** e quel giorno, con la sua **Nota del giorno** in cima (se non c'è ancora, **Crea la nota del giorno** la crea). **Oggi**, o un altro tocco sullo stesso giorno, riporta all'elenco completo. Tocca il nome del mese per vedere il mese intero e scegliere un giorno da lì.

### Tabelle

Una tabella si vede già impaginata e non mostra mai i simboli `|`. Per modificarla:

1. Tocca (🖥️ clicca) la tabella. Per una nuova, usa **Tabella** nella barra: parte vuota, con 2 colonne e 2 righe.
2. Si apre il pannello **Tabella** (📱 a schermo intero, 🖥️ in una finestra): scrivi in ogni cella, anche in grassetto, corsivo, codice o con un link. La prima riga è l'intestazione.
3. Con i pulsanti aggiungi o elimini righe e colonne (**Aggiungi riga**, **Aggiungi colonna**, **Elimina riga**, **Elimina colonna**), le sposti (**Sposta su**, **Sposta giù**) e scegli l'allineamento (**Allinea colonna**).
4. **Fatto** scrive la tabella nella nota; **Annulla** lascia la nota com'era. **Elimina tabella** la toglie dalla nota, dopo una conferma. 📱 Anche **Indietro** conferma come **Fatto**.

Se non cambi niente, la nota non viene toccata. Nel file:

```markdown
| Nome | Quantità |
| --- | ---: |
| Mele | 3 |
| Pere | 5 |
```

### Link e citazioni

Un link mostra solo il suo testo.

- 📱 Toccalo: compare un menu con **Apri link**, **Modifica link** e **Rimuovi link**.
- 🖥️ **Ctrl+clic** apre il link; il **clic destro** mostra lo stesso menu.

Le citazioni si fanno con **Citazione** o scrivendo `> ` all'inizio della riga. Nel file:

```markdown
[Sito di esempio](https://example.com)

> Una citazione.
```

### Callout (riquadri colorati)

Un callout è un riquadro colorato con un'icona e un titolo. Lo inserisci con **Callout** e ci scrivi dentro come in qualsiasi altro punto. Tocca (🖥️ clicca) l'icona o il titolo per cambiarne il tipo o per **Rimuovi callout** (il testo resta). Nel file:

```markdown
> [!tip] Un consiglio
> Il testo del riquadro.
```

Al posto di `tip` puoi usare: `note`, `info`, `warning`, `danger`, `success`, `question`, `quote`, `example`, `bug`.

### Formule

Una formula si vede già composta. Tocca (🖥️ clicca) la formula: si apre un riquadro **Formula** con il suo testo. Se lo svuoti e confermi, la formula viene tolta. Nel file:

```markdown
Nel testo: $E = mc^2$

$$ \int_0^1 x^2 \, dx = \frac{1}{3} $$
```

Scrivi la formula `$$ … $$` tutta su una riga.

### Codice

Un blocco di codice è un riquadro in cui scrivi direttamente, con il carattere a spaziatura fissa. In alto a destra c'è l'etichetta con il linguaggio (**Linguaggio**): toccala (🖥️ clicca) per cambiarlo. Per uscire dal blocco usa la freccia in giù o tocca sotto il blocco. Nel file:

````markdown
```python
print("ciao")
```
````

Il blocco di codice ha il pulsante **Copia codice**.

### Note a piè di pagina

Tocca (🖥️ clicca) la nota a piè di pagina: si apre un riquadro **Nota a piè di pagina** con il suo testo. Se lo svuoti e confermi, la nota viene tolta. Nel file:

```markdown
Una frase con una nota.[^1]

[^1]: Il testo della nota.
```

### Linee orizzontali

Una linea orizzontale separa due parti della nota. Per toglierla:

- **📱 Telefono**: tocca la linea. Compare il foglio **Linea orizzontale** con **Rimuovi la linea**.
- **🖥️ Computer**: clicca la linea per selezionarla, poi premi **Canc** o **Backspace**.

Nel file è una riga con `---`.

## 6. Collegare le note

Questa è la parte più utile di Thot: le note collegate tra loro diventano una rete.

### Creare un collegamento

Scrivi il nome di un'altra nota tra doppie parentesi quadre:

```markdown
[[Lista della spesa]]
[[Lista della spesa|la mia lista]]
[[Lista della spesa#Frutta]]
```

La seconda riga mostra un testo diverso ("la mia lista"), la terza apre direttamente la sezione "Frutta".

Tocca il collegamento e scegli **Apri link** per aprire la nota. Se la nota non esiste, Thot chiede **Vuoi crearla?**: tocca **Crea nota** e la nota nasce subito.

### Tag

Scrivi `#` seguito da una parola, per esempio `#lavoro` o `#casa/bollette` (tag dentro un altro tag). Tocca un tag per vedere tutte le note che lo usano.

### Il pannello Informazioni

- **📱 Telefono**: dentro una nota, **··· → Pannello informazioni**.
- **🖥️ Computer**: il pulsante **(i)** in alto, oppure **Ctrl+Maiusc+I**.

Contiene:

- **Indice**: i titoli della nota. Toccane uno per saltarci.
- **Backlink**: le note che collegano questa. **Menzione non collegata** indica le note che citano il titolo senza collegarlo.
- **Uscita**: le note collegate da questa.
- **Campi**: le proprietà della nota (per esempio `stato: bozza`). Tocca **Aggiungi proprietà**, scrivi la **Chiave** e poi il **Valore**. Nella nota le proprietà non si vedono: in cima c'è una riga sottile **Proprietà · 2** (il numero cambia) che, toccata, apre questa scheda.
- **Tag**: i tag della nota.

### Il grafo

Il **Grafo** disegna le note come punti e i collegamenti come linee.

1. Apri il grafo: 📱 l'icona del grafo in alto nell'elenco delle note; 🖥️ **Grafo** nella colonna a sinistra.
2. **Globale** mostra tutto il vault, **Locale** solo le note vicine a quella che stavi leggendo.
3. Allarga con due dita (🖥️ rotella del mouse) e trascina per spostarti. **Adatta** rimette tutto in vista.
4. Tocca un punto per aprire la nota.

## 7. Immagini e allegati

### Aggiungere un allegato

1. Apri la nota in **Scrittura** e metti il cursore dove vuoi l'allegato. L'immagine va su una riga tutta sua.
2. Tocca **Allegato** nella barra.
3. **📱 Telefono**: scegli **Immagine** o **Documento**, poi il file. Compare **Allegato aggiunto**.
   **🖥️ Computer**: scegli il file dalla finestra. Puoi anche trascinarlo nella nota o incollare un'immagine con Ctrl+V.

Thot copia il file nella cartella **Allegati** del vault e scrive il collegamento nella nota, per esempio `![[Allegati/foto.jpg]]`.

> [!tip] Foto troppo pesanti?
> 📱 **Impostazioni → Editor → Mantieni le foto originali**: se è spento, Thot salva le foto in una versione più leggera.

### Guardare le immagini

- Tocca (🖥️ clicca) un'immagine per vederla a schermo intero, con **Ingrandisci**, **Riduci** e **Adatta alla finestra**.
- Per toglierla dalla nota, dal visore scegli **Rimuovi dalla nota** e conferma. Il file resta nel vault; **Annulla** la rimette nella nota.
- Tieni premuto (🖥️ clic destro) su un'immagine per cambiarne la dimensione: **Piccola**, **Media**, **Grande**, **Larghezza piena**.
- I documenti (per esempio un PDF) compaiono come riquadro: toccalo per aprirli con un'altra app.

## 8. Cercare

1. Apri **Cerca** (📱 barra in basso; 🖥️ colonna a sinistra o **Ctrl+F**).
2. Scrivi una o più parole: Thot trova le note che le contengono tutte. I risultati compaiono mentre scrivi.
3. Tocca un risultato per aprirlo.

Ricerche avanzate:

| Scrivi | Trova |
| --- | --- |
| `tag:lavoro` | le note con il tag `#lavoro` (e i tag dentro, come `#lavoro/clienti`) |
| `path:progetti` | le note nella cartella "progetti" |
| `file:spesa` | le note con "spesa" nel titolo o nel nome del file |
| `"frase esatta"` | quella frase precisa (usa le virgolette dritte `"`) |
| `-bozza` | esclude le note con la parola "bozza" |

Puoi combinarle: `tag:lavoro "riunione" -vecchio`.

Cerca trova anche i movimenti di **Finanze**, elencati dopo le note: per descrizione, note, categoria, conto, tag, data (`26/10/2026`, oppure `2026-10` per un mese) e importo. `12,50` trova quell'importo esatto, `12` ogni importo da 12 euro e qualche centesimo. Tocca un movimento per aprirlo in Finanze. Le ricerche avanzate qui sopra valgono solo per le note.

## 9. Versioni: tornare indietro

Thot salva da solo le versioni precedenti di ogni nota mentre la modifichi, e sempre prima di rinominarla o eliminarla.

Per recuperare una versione:

1. Apri il menu **···** della nota e scegli **Versioni**.
2. Tocca la versione che ti interessa (sono ordinate per data).
3. Conferma con **Ripristina**. La versione attuale viene comunque conservata nello storico.

Puoi decidere quante versioni tenere in **Impostazioni → Avanzate → Snapshot automatici** (poi tocca **Salva**).

## 10. Esportare

1. Apri il menu **···** della nota e scegli **Esporta**.
2. Scegli il formato: **File Markdown**, **Pagina HTML** o **Documento PDF**.

Dove finisce il file:

- **📱 Telefono**: nella cartella **Documenti/Thot/Esportazioni** del telefono. Il PDF si apre subito in un'altra app, da cui puoi condividerlo. Per Markdown e HTML il testo viene anche copiato negli appunti.
- **🖥️ Computer**: Thot chiede dove salvare il file.

## 11. Finanze

Finanze serve a segnare entrate e uscite e a vedere dove vanno i soldi. I dati restano nel vault, nella cartella **Finanze**.

### Aprire Finanze

📱 **Finanze** nella barra in basso; 🖥️ **Finanze** nella colonna a sinistra. Se non lo vedi, attivalo in **Impostazioni → Privacy e sicurezza → Finanze → Mostra la sezione**.

### Aggiungere una spesa o un'entrata

1. Tocca **+** in alto (📱 oppure **Nuova → Nuova transazione**).
2. Scegli **Uscita** o **Entrata**.
3. Scrivi l'**Importo**. 📱 Compare un tastierino: usa la virgola per i centesimi e tocca **Fatto**.
4. Scegli la **Categoria** e il **Conto** (all'inizio c'è **Contanti**).
5. Se vuoi, scrivi una **Descrizione** (per esempio "Spesa al mercato").
6. Tocca **Salva**.

> [!note] La data
> Non c'è un campo per la data. Una transazione nuova prende la data di oggi. Per segnarne una di un altro mese, prima vai a quel mese con le frecce ← →: la transazione prende lo stesso giorno in quel mese.

Per modificare, duplicare o eliminare una transazione, toccala nell'elenco.

### Leggere i numeri

- Le frecce **←** e **→** cambiano mese. **Anno** mostra il riepilogo dell'anno.
- In alto: **Entrate**, **Uscite** e **Saldo del mese**.
- Sotto: il **Tasso di risparmio**, il confronto con il mese e con l'anno precedente, i grafici **Uscite giornaliere** e **Uscite per categoria**.

### Il menu Gestisci (···)

| Voce | Cosa fa |
| --- | --- |
| **Conti** | Aggiungi, rinomina o archivia i conti (contanti, banca, carta…). |
| **Categorie** | Aggiungi, rinomina o archivia le categorie. |
| **Imposta budget** | Un tetto di spesa per il mese, totale o per categoria. Compare come barra di avanzamento. |
| **Ricorrenze** | Spese che si ripetono da sole (affitto, abbonamenti): scegli frequenza, importo, descrizione e categoria. |
| **Importa CSV/TSV** | Importa i movimenti della banca (vedi sotto). |
| **Esporta** | Salva il mese o l'anno in CSV. 🖥️ Anche in PDF. |
| **Regole di categorizzazione** | "Se la descrizione contiene *Esselunga*, usa la categoria *Spesa*". Vale per le importazioni. |
| **Backup** | **Crea backup** dei dati delle Finanze e, se serve, **Ripristina**. |

### Importare i movimenti della banca

1. Scarica dalla banca l'elenco dei movimenti in formato CSV.
2. In Finanze apri **··· → Importa CSV/TSV**.
   📱 Incolla il contenuto del file nel riquadro e tocca **Importa**.
   🖥️ Scegli il file.
3. Indica quale colonna contiene la **data**, l'**importo** e la **descrizione**.
4. Scegli il **Conto di destinazione** e la **Categoria predefinita**.
5. Guarda l'**Anteprima**: Thot segnala i movimenti già presenti e non li importa due volte.
6. Tocca **Importa**.

Gli importi negativi diventano uscite.

### Collegare una spesa a una nota

1. Tocca la transazione e scegli **Collega nota**.
2. Thot crea una nota con il riepilogo (per esempio "Uscita · −10,00 € · 31/10/2026 · Casa") e la apre. Lì puoi aggiungere dettagli, foto dello scontrino, ecc.
3. Nella nota compare un riquadro con **Apri in Finanze** per tornare alla transazione.

### Riepiloghi dentro una nota

Puoi mostrare le Finanze dentro una nota qualsiasi. Scrivi:

````markdown
```thot-finance
mese: 2026-10
vista: riepilogo
```
````

Per `vista` puoi usare anche: `categorie`, `transazioni`, `budget`, `anno`. Il riquadro compare nella nota al posto del testo.

## 12. Protezione con PIN

Puoi impedire che altri aprano Thot sul tuo dispositivo.

1. Vai in **Impostazioni → Privacy e sicurezza → Blocco con PIN**.
2. Tocca **Imposta PIN** e scegli un PIN di 4–12 cifre.
3. In **Blocco automatico** scegli dopo quanti minuti di inattività Thot si blocca.
4. 📱 Se il telefono lo permette, attiva **Usa biometria per sbloccare** (impronta o volto).

Per bloccare subito: **Blocca ora** (🖥️ oppure **Ctrl+L**).

> [!warning] Importante
> - Il PIN **non si può recuperare**. Se lo dimentichi, dovrai rimuoverlo dal file delle impostazioni di Thot.
> - Il PIN protegge l'app, ma **non cifra i file** del vault: chi ha accesso alla cartella può leggerli.

## 13. Impostazioni

📱 **Impostazioni** nella barra in basso. 🖥️ **Impostazioni** nella colonna, o **Ctrl+,**. In alto c'è la casella **Cerca nelle impostazioni**.

### Vault

- **Cartella**: il percorso del vault e i pulsanti per aprirne o crearne un altro.
- **Nome**: il nome del vault. Dopo una modifica tocca **Salva** accanto al campo.

### Aspetto

- **Tema**: **Sistema** (segue il dispositivo), **Scuro** o **Chiaro**.
- **Lingua**: **Italiano** o **English**. Chiudi e riapri Thot per applicarla.
- **Riduci movimento**: meno animazioni.

### Editor

- **Carattere**: **Sans**, **Serif** o **Mono**.
- **Dimensione testo**: sposta il cursore.

### Avanzate

- **Guida**: **Aggiungi la guida** riscrive questa guida nella lingua attuale. Se c'è già, quella vecchia va nel cestino del vault.
- **Cartella allegati**, **Cartella note giornaliere**, **Cartella modelli**: i nomi delle cartelle usate da Thot. Dopo una modifica tocca **Salva**.
- **Snapshot automatici**: le versioni (capitolo 9).
- **Indice di ricerca**: se la ricerca non trova note appena aggiunte da fuori, tocca **Ricostruisci indice**.

### Informazioni

La versione di Thot e i link a **Termini**, **Licenza** e **Privacy**, che si aprono sul sito di Thot.

### Usare una cartella visibile o sincronizzata

Thot sa sincronizzare da solo (vedi [[#14. Sincronizzare tra i tuoi dispositivi|Sincronizzare]]). Il vault però è una cartella normale: se preferisci puoi metterla in una cartella sincronizzata (Syncthing, Google Drive, iCloud Drive…) e aprirla su più dispositivi.

- **🖥️ Computer**: crea il vault dentro la cartella sincronizzata, oppure aprilo con **Apri vault esistente**.
- **📱 Telefono**:
  1. **Impostazioni → Vault → Nuovo vault** (o **Apri vault esistente**), e scegli una cartella nella memoria del telefono, per esempio **Documenti**.
  2. Se Thot lo chiede, tocca **Apri impostazioni** e attiva **Accesso a tutti i file** per Thot, poi torna nell'app.

Se un file cambia fuori da Thot mentre lo stai modificando, compare l'avviso **Il file è stato modificato fuori da Thot.** Scegli **Mantieni le mie modifiche** o **Ricarica dal file**.

## 14. Sincronizzare tra i tuoi dispositivi

Thot può tenere uguale un vault su telefono e computer. Non c'è nessun cloud e nessun account: i file passano cifrati solo tra i tuoi dispositivi.

> [!warning] La prima volta serve la stessa Wi-Fi
> Il collegamento con il codice e la prima sincronizzazione funzionano solo con i due dispositivi sulla stessa Wi-Fi (va bene anche l'hotspot del telefono). Dopo, per telefono e computer Linux, basta che siano vicini.

### Collegare due dispositivi

Si fa una volta sola, con Thot aperto su entrambi.

1. Sul primo dispositivo apri **Impostazioni → Sincronizzazione → Collega dispositivo → Mostra un codice**.
2. Sul secondo apri **Impostazioni → Sincronizzazione → Collega dispositivo → Inserisci un codice**, scrivi il codice e tocca **Collega**.

Il codice vale 5 minuti.

### La prima sincronizzazione

Sulla stessa Wi-Fi, accanto al dispositivo collegato tocca **Sincronizza**. Se i due vault hanno già contenuti diversi, Thot ti chiede prima se unirli. Da quel momento quel vault è lo stesso sui due dispositivi.

### Dopo: da sola

Con **Sincronizzazione automatica** attiva, le modifiche passano da sole mentre i dispositivi si vedono: di solito in meno di un minuto. Se la stessa nota cambia su entrambi, Thot non perde nessuna versione: ne conserva una copia con **conflitto** nel nome. Una nota cancellata finisce nel cestino anche sull'altro dispositivo.

Thot sincronizza solo il vault aperto, e solo se è già stato sincronizzato con quel dispositivo: un altro vault resta intatto.

### Senza una Wi-Fi in comune

Vale tra un telefono Android e un computer Linux, dopo la prima sincronizzazione. Con **Anche senza una Wi-Fi in comune** attiva sul computer:

- Il computer chiede al telefono via Bluetooth se c'è qualcosa da scambiare.
- Se c'è, entra da solo in una rete temporanea creata dal telefono, sincronizza e torna alla sua rete.
- Per quei secondi il computer resta senza internet. Se non c'è niente da scambiare, non si muove.

Il Bluetooth deve essere acceso su entrambi. Su Windows e Mac per ora serve la stessa Wi-Fi.

### 📱 Con Thot chiuso sul telefono

Di norma Thot sincronizza solo mentre è aperto. Se attivi **Impostazioni → Sincronizzazione → Anche con Thot chiuso**, il telefono continua a farlo anche chiuso e dopo un riavvio.

- Thot deve restare aperto sull'altro dispositivo.
- Android mostra una notifica fissa, e la batteria si consuma di più.
- L'arresto forzato dalle impostazioni di Android blocca tutto fino a quando riapri Thot.

## 15. Solo sul computer: scorciatoie e funzioni extra

### Scorciatoie da tastiera

Su Mac usa **Cmd** al posto di **Ctrl**.

| Tasti | Azione |
| --- | --- |
| Ctrl+N | Nuova nota |
| Ctrl+S | Salva subito |
| Ctrl+B / Ctrl+I | Grassetto / Corsivo |
| Ctrl+K | Inserisci un link |
| Ctrl+Z / Ctrl+Maiusc+Z | Annulla / Ripeti |
| Ctrl+F | Cerca |
| Ctrl+O | Selettore rapido: apri o crea una nota scrivendone il nome |
| Ctrl+P | Palette comandi |
| Ctrl+Maiusc+I | Pannello informazioni |
| Ctrl+, | Impostazioni |
| Ctrl+L | Blocca (se hai un PIN) |
| Ctrl+1 / 2 / 3 | Note / Cerca / Grafo |
| Esc | Chiude la finestra aperta |

### Palette comandi e nota di oggi

Premi **Ctrl+P** e scrivi un comando, per esempio **Nota di oggi**: Thot apre (o crea) la nota del giorno nella cartella **Note giornaliere**.

### Modelli

Se nella cartella **Modelli** crei una nota chiamata **Nota**, ogni nuova nota parte da quel testo. Con **Giornaliera** vale lo stesso per la nota di oggi. Nei modelli puoi scrivere `{{title}}` (il titolo) e `{{date}}` (la data di oggi).

## 16. Usare Thot con un'AI

Le note di Thot sono testo Markdown semplice, quindi un assistente AI come Claude, ChatGPT o DeepSeek le capisce così come sono. Thot non ha un'AI al suo interno e non manda niente da solo: sei tu a scegliere quale nota condividere e con chi.

### Mandare una nota all'AI

- **📱 Telefono**: apri il menu **···** della nota, tocca **Condividi → Come testo** e scegli l'app dell'AI.
- **🖥️ Computer**: in **Scrittura** seleziona tutto il testo (**Ctrl+A**), copialo e incollalo nella chat dell'AI.

### Cosa chiedere

Scrivi la richiesta sotto la nota incollata. Qualche esempio da copiare:

```text
Riordina questa nota: titoli, elenchi e paragrafi più chiari, senza cambiarne il senso. Rispondi solo con la nota in Markdown.

Ho anche queste note: Lista della spesa, Ricette, Viaggio a Roma. Dove ha senso, aggiungi collegamenti scritti come [[Nome della nota]]. Non inventare note che non ci sono.

Suggerisci da 3 a 5 tag per questa nota, scritti con il cancelletto davanti.

Riassumi questa nota in cinque punti.

Trova le cose da fare in questa nota e scrivile come attività: - [ ] cosa fare
```

Per i collegamenti, dai all'AI i titoli delle note che hai già: li trovi nell'elenco delle note o nel pannello Informazioni (capitolo 6). Chiedi sempre la risposta in Markdown, così in Thot resta formattata.

### Riportare la risposta in Thot

- **📱 Telefono**: nell'app dell'AI condividi la risposta e scegli **Thot**. Nel riquadro **Aggiungi a…** tocca **Nuova nota**, oppure **Nota esistente** per aggiungerla in fondo a una nota.
- **🖥️ Computer**: copia la risposta e incollala nella nota.

Se sostituisci il testo di una nota e poi cambi idea, recupera la versione di prima da **··· → Versioni** (vedi [[#9. Versioni: tornare indietro|Versioni]]).

### 🖥️ Far lavorare l'AI direttamente sul vault

Alcune app per computer (per esempio Claude Desktop, Claude Code o Cursor) possono aprire una cartella e modificarne i file. Il vault è una cartella normale, quindi puoi farla lavorare direttamente sulle note. Prima però:

1. Fai una copia della cartella del vault.
2. Ricorda che un nome cambiato fuori da Thot **non** aggiorna i collegamenti: chiedi all'AI di correggere anche i `[[ ]]` che puntano alla nota.
3. Se l'AI modifica una nota che hai aperta, compare l'avviso **Il file è stato modificato fuori da Thot.**: scegli **Ricarica dal file** per vedere le sue modifiche.

> [!warning] Privacy
> Quello che condividi viene mandato al servizio dell'AI. Non condividere le finanze o le note che proteggi con il PIN.

## 17. Problemi comuni

**Non vedo la tastiera sul telefono.**
Tocca il punto del testo dove vuoi scrivere.

**Non trovo più una nota.**
Usa **Cerca** con una parola che contiene. Se l'hai eliminata, è nella cartella `.thot/trash` del vault (capitolo 3).

**Ho rovinato una nota.**
Apri **··· → Versioni** e ripristina una versione precedente (capitolo 9).

**Un collegamento non funziona più.**
Forse la nota è stata spostata: **Sposta** non aggiorna i collegamenti. Correggi il nome tra `[[ ]]`.

**L'app è in inglese.**
**Impostazioni → Aspetto → Lingua → Italiano**, poi chiudi e riapri Thot.

**Ho dimenticato il PIN.**
Il PIN non si può recuperare: va rimosso dal file delle impostazioni di Thot (capitolo 12).

**Una tabella o un blocco non si lascia modificare come voglio.**
Se compare **La tabella è cambiata nel frattempo: modifiche non salvate** (o **Il blocco è cambiato nel frattempo**), la nota è cambiata mentre il pannello era aperto, per esempio dopo una sincronizzazione: riapri il blocco e rifai la modifica. Per ritoccare tutto a mano apri **··· → Modifica come testo**.

**Dove sono fisicamente i miei file?**
**Impostazioni → Vault** mostra il percorso. 📱 **Apri cartella** mostra l'elenco dei file.

Buona scrittura!

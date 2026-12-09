# Formato dei dati di Finanze

Thot memorizza i dati finanziari come file aperti e leggibili nel vault. Non c'è
un database proprietario: ogni mese è un CSV e la configurazione è un JSON.
L'indice SQLite (`.thot/finance.db`) è solo una cache ricostruibile dai file.

## Struttura delle cartelle

```text
Finanze/                     ← nome configurabile (default "Finanze")
├── .config.json             ← conti, categorie, budget, ricorrenze, obiettivi, regole
├── .backups/                ← snapshot ZIP (esclusi dall'indice e dai backup)
│   ├── finanze-20261023-081500-123-a1b2c3.zip
│   └── ...
├── 2026/
│   ├── 2026-01.csv
│   ├── 2026-02.csv
│   └── ...
└── ...

allegati/                    ← ricevute e allegati (riferiti dal CSV per nome)
Esportazioni/                ← CSV esportati su mobile (fuori da Finanze/)
```

## Importi

Gli importi sono **sempre interi in centesimi** (`long`), mai `double`/`float`.
Esempio: `12,34 €` → `1234`. Il segno è implicito nel tipo (`entrata`/`uscita`):
i valori scritti nel CSV sono sempre positivi.

## CSV mensile

- **Riga 1**: marcatore di versione `# thot-finance v1`.
- **Riga 2**: intestazione colonne.
- **Righe 3+**: una transazione per riga, con escape RFC 4180 (virgolette
  raddoppiate; il campo è tra virgolette se contiene virgola, virgolette o a capo).

Intestazione (v1):

```text
id,type,date,amountCents,account,category,subcategory,description,notes,tags,attachment,noteLink,transferAccount,parentId,createdAt
```

| Colonna | Tipo | Descrizione |
|---|---|---|
| id | stringa | UUID univoco (per la sincronizzazione e la deduplica) |
| type | enum | `income`, `expense` oppure `transfer` |
| date | data | `yyyy-MM-dd`, data locale **senza orario** |
| amountCents | intero | importo in centesimi, sempre positivo |
| account | stringa | nome del conto |
| category | stringa | nome categoria (vuoto se assente) |
| subcategory | stringa | nome sottocategoria (vuoto) |
| description | stringa | descrizione o beneficiario |
| notes | stringa | note libere |
| tags | stringa | tag separati da virgola |
| attachment | stringa | nome file in `allegati/` (vuoto se assente) |
| noteLink | stringa | percorso della nota collegata (vuoto) |
| transferAccount | stringa | conto di destinazione per i trasferimenti (vuoto) |
| parentId | stringa | id del padre per le righe di uno split (vuoto) |
| createdAt | timestamp | istante di creazione ISO-8601 (`Instant`) |

Regole:

- Le righe di uno **split** (`parentId` non vuoto) sommano al padre e **non** sono
  conteggiate nei totali.
- I **trasferimenti** (`type=transfer`) non contano né come entrata né come uscita.
- Le date sono locali (nessun orario) per evitare spostamenti di giorno.

## Configurazione (`.config.json`)

JSON (pretty-printed) con questo schema:

```json
{
  "version": 1,
  "folderName": "Finanze",
  "currency": "EUR",
  "firstDayOfMonth": 1,
  "firstDayOfWeek": 1,
  "accounts": [
    { "id": "…", "name": "Contanti", "currency": "EUR",
      "initialBalanceCents": 0, "icon": "", "archived": false }
  ],
  "categories": [
    { "id": "…", "name": "Casa", "parentId": "", "icon": "home",
      "order": 0, "archived": false }
  ],
  "budgets": [
    { "id": "…", "categoryId": "…", "month": "2026-10",
      "amountCents": 50000, "carryover": false }
  ],
  "recurrences": [ "…" ],
  "goals": [
    { "id": "…", "name": "Fondo emergenza", "targetCents": 1000000,
      "deadline": "2027-01-01", "accountId": "…" }
  ],
  "importRules": [
    { "id": "…", "pattern": "affitto", "category": "Casa" }
  ]
}
```

I conti e le categorie sono riferiti dal **CSV per nome** (leggibile a occhio);
budget, ricorrenze e obiettivi (che vivono nella config) li riferiscono per **id**.
`importRules` è additiva: un file senza questo campo resta valido e ottiene una
lista vuota.

## Indice (cache)

`.thot/finance.db` è una cache SQLite (con fallback automatico in memoria, ad
esempio su Android dove la libreria nativa non carica). Se viene cancellato, Thot
lo ricostruisce dai CSV. Contiene le transazioni e **aggregati incrementali per
mese** (entrate, uscite, uscite per categoria) per aprire la panoramica in fretta
anche con centinaia di migliaia di righe.

## Sincronizzazione

Ogni transazione ha un `id` univoco. Se due dispositivi modificano lo stesso mese
nella cartella sincronizzata, i file in conflitto (`2026-10 (conflitto).csv` e
simili) vengono riconosciuti e uniti **per id**, senza mai perdere una voce.

## Import CSV/TSV

La procedura guidata rileva da sola il separatore (virgola, punto e virgola o
tab), legge la prima riga come intestazione e propone la mappatura di
**data / importo / descrizione**. L'utente può cambiarle, scegliere il conto e la
categoria predefinita, e vede un'anteprima con il numero di righe nuove e
duplicate prima di confermare.

- Le date accettate sono `yyyy-MM-dd`, `dd/MM/yyyy` e `dd-MM-yyyy`.
- L'importo può usare `.` o `,` come decimale e i separatori delle migliaia;
  viene convertito in centesimi con `BigDecimal`.
- Un importo negativo crea un'**uscita**, uno positivo un'**entrata**.
- Una riga non parsabile viene saltata, senza interrompere l'import.
- La deduplica usa `tipo + data + importo + descrizione + conto`, ignorando le
  maiuscole; vale sia verso l'archivio sia all'interno dello stesso file.
- Le **regole di categorizzazione** salvate in `.config.json` vengono applicate
  prima della deduplica: la prima regola il cui `pattern` è contenuto nella
  descrizione assegna la sua `category`. Rinominare una categoria aggiorna anche
  le regole che la usano.

## Report ed export

- **CSV** (desktop e mobile): separatore `;`, UTF-8, data ISO, importi decimali
  firmati (`-12.50` per un'uscita, `1500.00` per un'entrata), colonne
  `data;tipo;importo;conto;categoria;descrizione;note`. Le celle testuali sono
  quotate secondo RFC 4180 e protette contro l'iniezione di formule nei fogli
  di calcolo.
- **PDF** (solo desktop): A4 in scala di grigi con riepilogo, uscite per
  categoria e tabella dei movimenti. Non usa `java.awt`; le date seguono il
  formato localizzato attivo.
- Le suddivisioni interne di un movimento (split) non compaiono nei report,
  così gli importi non vengono conteggiati due volte.
- Il periodo esportato è il mese o l'anno selezionato nella schermata Finanze.
- Su mobile il CSV viene scritto in `Esportazioni/` nel vault; sui desktop si
  sceglie il file con il dialogo di sistema. I PDF non sono offerti su mobile.

## Backup

I backup sono snapshot ZIP completi della cartella Finanze (config, CSV e
allegati), salvati in `Finanze/.backups/`. Non includono `.backups/` stesso né
l'indice `.thot/finance.db`, che è ricostruibile.

- La creazione salva prima `.config.json` e scrive lo ZIP su file temporaneo,
  poi lo sposta atomicamente.
- Il ripristino estrae lo snapshot in una cartella temporanea, crea un **backup
  di sicurezza** dei dati correnti, sostituisce i file e ricarica il servizio.
- I nomi degli ZIP sono validati contro il path traversal e il ripristino
  accetta solo file dentro `.backups/`.


## Privacy, visibilità e blocco PIN

I dati finanziari sono file locali in chiaro. Thot offre due controlli di
interfaccia, indipendenti dai dati:

- `finance.visible` nasconde la voce Finanze, la CTA di nuova transazione, la
  schermata e i widget `thot-finance`. È solo visibilità: i CSV restano nel
  vault e sono leggibili con un altro programma.
- Il PIN è memorizzato in `settings.properties` come hash PBKDF2-HMAC-SHA256
  (`security.pinHash`, salt casuale, 210.000 iterazioni). Non viene mai salvato
  in chiaro e non viene scritto dentro `Finanze/`.
- Il blocco è applicativo: all'avvio, manuale o per inattività. La lock screen
  è opaca e stacca la schermata dallo scene graph; overlay e toast vengono
  sospesi. Il PIN non cifra il vault e non protegge i backup.
- Su Android 9+ è disponibile lo sblocco biometrico tramite il
  `BiometricPrompt` di sistema, con il PIN come fallback. La biometria
  richiede un PIN configurato e viene disattivata se il PIN viene rimosso; su
  desktop e API < 28 il toggle è disabilitato. Non esiste alcun esito
  simulato.

Questa distinzione è deliberata: nessuna schermata descrive il PIN come
crittografia e nessun dato finanziario viene inviato fuori dal dispositivo.

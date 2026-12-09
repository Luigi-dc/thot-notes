# Rapporto blocco 8 — Privacy, PIN e protezione dei dati finanziari

Data: 23 ottobre 2026
Stato: **completato e verificato su Linux desktop**; collaudo Android eseguito
su S25 Ultra (vedi [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md)).

> Nota successiva: la pagina “Nuovo vault”, i collaudi Android e la release
> 2.0.0 hanno aggiunto test e portano la suite corrente a 104 test
> (66 core + 38 UI). Gli hash dei pacchetti in questo documento restano lo
> snapshot del blocco 8. La release 2.0.0 aggiunge lo sblocco biometrico
> Android (API 28+, PIN come fallback): le affermazioni sulla biometria
> “assente” in questo documento descrivono lo stato del blocco 8, non la
> build corrente. La build corrente è descritta in
> [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md).

## Obiettivo

Rendere la sezione Finanze nascondibile e aggiungere un blocco di accesso
opzionale, impedendo che anteprime, widget, notifiche, overlay o titoli di
finestra mostrino dati finanziari mentre l'app è bloccata o la sezione è
nascosta.

## Scelte

- **Blocco a livello applicazione**, non solo della schermata Finanze. Un lock
  limitato a Finanze non proteggerebbe anteprime di note, backlink e widget.
- **PIN come blocco di accesso**: PBKDF2-HMAC-SHA256, salt casuale di 16 byte,
  210.000 iterazioni, hash a 256 bit e confronto constant-time. Il PIN in chiaro
  non viene mai scritto su disco.
- **Nessuna cifratura AES-GCM** in questo blocco: non è stata implementata una
  cifratura del vault parziale o non testata. La UI dichiara esplicitamente che
  il PIN non cifra Markdown, CSV, allegati o backup.
- **Biometria (stato del blocco 8)**: all'epoca assente e non simulata.
  L'integrazione nativa è stata aggiunta nella release 2.0.0 su Android 9+,
  con PIN come fallback.
- **Visibilità Finanze separata dal lock**: `finance.visible` è persistito in
  `settings.properties`; `locked` è uno stato in memoria. Entrambi alimentano
  `AppContext.canShowFinance()`.

## Implementazione

- `PinLock` e `AppSettings`: hash/verifica del PIN, chiavi
  `security.pinHash`, `security.autoLockMinutes`, `security.lockOnStart` e
  `finance.visible`.
- `AppContext`: stato di protezione, gate `canShowFinance()`, soppressione di
  `notifyInfo`/`notifyError` durante il lock.
- `AppShell`: blocco all'avvio, timer di inattività riarmato da mouse,
  tastiera, touch e scroll, blocco manuale (`Ctrl+L`), rimozione della schermata
  attiva dallo scene graph, titolo neutro e ripristino dopo il PIN corretto.
- `LockScreen`: superficie opaca con PIN, errore per PIN errato e disclaimer
  sulla non-cifratura.
- `OverlayHost`: chiusura e sospensione di sheet e toast al lock.
- `FinanceBlock`/`FinanceScreen`: nessuna lettura dei dati finanziari quando il
  gate è chiuso; segnaposto neutri.
- `SettingsScreen`: card “Privacy e sicurezza” con visibilità Finanze, imposta/
  cambia/rimuovi PIN, auto-lock, blocco all'avvio e blocco immediato. Nella
  release 2.0.0 la card include anche il toggle biometrico Android.
- i18n IT/EN, CSS della lock screen e dei widget protetti.

## Test

Comando eseguito:

```bash
DISPLAY=:0 mvn test
```

Risultato: **104 test, 0 failure, 0 error, 0 skipped** (66 core + 38 TestFX).

Nota: la suite TestFX emette l'avviso di configurazione JavaFX “unnamed
module” e tre `Gtk-CRITICAL gtk_window_resize` durante il ridimensionamento dei
breakpoint. L'exit code è 0 e nessun test fallisce; sono rumore dell'host di
test, non avvisi CSS dell'app.

| Suite | Test | Copertura |
| :--- | ---: | :--- |
| `PinLockTest` | 5 | hash/verify, salt casuali, formato malformato, 4–12 cifre, niente PIN in chiaro |
| `ProtectionUiTest` | 8 | lock e distacco, PIN errato/corretto, chiusura overlay, soppressione toast, widget protetto, toggle Finanze, imposta/cambia/rimuovi PIN, tre breakpoint |
| `ProtectionStartupUiTest` | 1 | blocco prima di mostrare il vault |
| `AutoLockUiTest` | 2 | timeout di inattività e riarmo da input |
| Altre suite core/UI | 68 | regressioni vault, parser, ricerca, finanze, editor, branding |

La protezione da leak verifica anche che, sotto lock, non restino nello scene
graph importi, descrizioni, righe o widget finanziari. Le tre breakpoint
verificate sono 420, 800 e 1200 px.

## Packaging verificato

| Artefatto | Dimensione | SHA-256 | Avvio |
| :--- | ---: | :--- | :--- |
| `Thot-1.0.0-x86_64.AppImage` | 75.848.184 B | `6978ca2eaad32649a943f92645714e83c382386ec9436aee39696fff92836260` | timeout 15 s, stdout 0 B, **stderr 0 B** |
| `Thot-1.0.0.flatpak` | 72.489.584 B | `e4b35e48f102ec6ba4df559ac2af42e7b1c74a72767573c6d82051d206c95f65` | timeout 15 s, stdout 0 B, stderr 142 B (due avvisi canberra del runtime GNOME) |
| `Thot-1.0.0-debug.apk` | 53.169.148 B | `32177b96ed63c65bc9aa2ab0db5f9eb6c4e516b15dcc2f80c6e5633acc480397` | non avviato: nessun dispositivo ADB |
| `Thot-1.0.0-release.apk` | 53.195.409 B | `8ee6bf22d18419e979e834b70cb80c90c9f7d2df679c27d8731ebc680df55383` | non avviato: nessun dispositivo ADB |
| `LEGGIMI-ESEGUIBILI.txt` | 12.520 B | `54b1d02b785c332002f0cba5b7d2768f89c8f4ace28e664b1644d3232d118357` | — |

`dist/SHA256SUMS.txt` contiene tutti e cinque i file ed è stato verificato con
`sha256sum -c`.

APK: package `app.thot.notes`, minSdk 21, targetSdk 33, `arm64-v8a`, label
“Thot”. Non dichiara il permesso INTERNET: l'app non effettua chiamate di rete.
Entrambe le varianti sono firmate con la chiave debug
`CN=Android Debug` (SHA-256 certificato
`64d44a0283c4f6f0225326eb53110f401352c0995b51051f199334dc22a24b1e`);
la release non è pubblicabile su Play Store. La build release usa il fallback
debug perché non esiste un keystore di produzione.
`apksigner verify` termina con exit 0 (firme v1 e v2) e `zipalign -c 4` è OK per
entrambe le varianti.

## Limiti residui

1. **Android fisico verificato**: APK debug installato e avviato sull'S25 Ultra;
   note, impostazioni, nuovo vault e finanze controllati in portrait e
   landscape. Restano da verificare solo i punti espressamente elencati in
   [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md).
2. **Firma release assente**: manca un keystore di produzione e un AAB.
3. **Flatpak**: all'avvio il runtime host emette due righe canberra; l'app non
   produce avvisi CSS. Il manifest produce anche avvisi AppStream non bloccanti
   (homepage/metainfo upstream mancanti).
4. **PIN non cifrato**: chi accede ai file del vault può leggerli. È una scelta
   dichiarata, non un difetto nascosto.
5. **Biometria** (stato del blocco 8): non inclusa e non simulata; la release
   2.0.0 la aggiunge su Android 9+ con PIN come fallback.
6. **Nessun repository Git**: le modifiche sono file del working tree, senza
   commit o branch.

## Prossimi passi

1. Creare un keystore di produzione e produrre APK release firmato + AAB.
2. Riprendere i punti del blocco 6 rimandati: “Movimenti di oggi” nella nota
   giornaliera, ricerca finanze opt-in, riferimenti YAML e pannello delle
   transazioni collegate.

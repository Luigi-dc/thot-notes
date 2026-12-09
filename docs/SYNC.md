# Sincronizzazione (ThotSync)

Thot sincronizza un vault tra i dispositivi dell'utente (Linux, Windows, macOS,
Android) sulla rete locale: la stessa Wi-Fi oppure l'hotspot del telefono. Non
c'è cloud né server: i file passano solo tra i dispositivi, cifrati, e vengono
scritti direttamente nella cartella del vault.

## Uso

1. **Collegare due dispositivi (una volta sola)**: Impostazioni →
   Sincronizzazione → Collega dispositivo. Su uno **Mostra un codice** (6
   caratteri, valido 5 minuti), sull'altro **Inserisci un codice**.
2. **Sincronizzare**: il pulsante ⟳ dell'elenco note (con almeno un dispositivo
   collegato aggiorna e sincronizza), oppure Impostazioni → Sincronizzazione →
   Sincronizza ora / Sincronizza accanto a un dispositivo. Entrambi i
   dispositivi devono avere Thot aperto.
3. **Automatica** (Impostazioni → Sincronizzazione, attiva di norma): dopo la
   prima sincronizzazione, le copie dello stesso vault si tengono uguali da sole
   quando i dispositivi si vedono, con Thot aperto.
4. Senza una Wi-Fi in comune, dopo la prima sincronizzazione: il computer trova il
   telefono via Bluetooth e passa da solo a una rete temporanea creata dal telefono
   (vedi "Bluetooth").

## Sincronizzazione automatica

`SyncService.autoTick` gira ogni secondo. Parte quando un dispositivo collegato
ricompare in rete (avvia l'id più basso; l'altro dopo 6 s, se non è successo) e
quando questo vault differisce dalla base: 3 s dopo un salvataggio o al controllo
ogni 20 s, che copre Finanze, allegati e modifiche esterne. Solo tra copie dello
stesso vault (`Mode.AUTO`): un vault mai sincronizzato con quel dispositivo resta
intatto, non si riempie né si unisce da solo. Errori silenziosi con nuovo
tentativo dopo 15 s, 60 s se l'altro ha aperto un altro vault; avviso solo se
qualcosa è cambiato. Prima di applicare, la nota aperta viene salvata (il file
risulta cambiato e passa alla volta dopo); dopo, `checkExternalAsync` la ricarica
o mostra il banner se ci sono modifiche non salvate.

## Componenti (`thot-core`, `app.thot.core.sync`)

| Classe | Compito |
| :--- | :--- |
| `VaultManifest` | Elenco dei file che viaggiano, con SHA-256 in cache (`.thot/sync/hash-cache.tsv`, per dimensione e data). Esclusi: `.thot`, `.git`, `.trash`, `.obsidian`, `node_modules`, `Finanze/.backups`, file `*.tmp.<n>`, file di sistema. Percorsi con `/` e in Unicode NFC. |
| `SyncPlanner` | Stato finale comune a partire dall'ultimo stato condiviso ("base"). |
| `SyncApplier` | Porta il vault allo stato finale: contenuti preparati e verificati in `.thot/sync/staging`, poi spostamenti atomici; versione delle note sovrascritte, cancellazioni nel cestino del vault; salta i file modificati dall'utente durante la sincronizzazione. |
| `SyncState` | In `.thot/sync`: id del vault (`vault-id`) e base per ogni dispositivo (`base-<id>.tsv`) con numero di generazione. |
| `SyncSession` | Protocollo di una sincronizzazione su un canale cifrato. |
| `SyncDevices` | Identità del dispositivo e dispositivi collegati, nella cartella dati dell'app (`sync-devices.properties`), mai nel vault. |
| `SyncService` | Server TCP, annunci, collegamento e sincronizzazione mentre l'app è aperta. |
| `net.Pairing` | J-PAKE (RFC 8236, Bouncy Castle, gruppo NIST 2048) sul codice. |
| `net.SecureChannel` | X25519 effimero + segreto di collegamento (HKDF-SHA256), AES-256-GCM con nonce a contatore, conferma reciproca della chiave. |
| `net.Discovery` | Annunci UDP broadcast sulla porta 48270 ogni 2 s. |

Interfaccia (`thot-ui`): `SyncController` (eventi → avvisi, dialoghi,
aggiornamento dell'elenco), sezione in `SettingsScreen`, pulsante ⟳ in
`NotesScreen`.

## Regole sui file

| Caso | Risultato |
| :--- | :--- |
| Cambiato (creato, modificato, cancellato) da una parte sola | vince quella parte |
| Cancellato da una parte e modificato dall'altra | resta la modifica |
| Modificato in modo diverso da entrambe | la modifica più recente tiene il nome, l'altra diventa `nome (conflitto Dispositivo aaaa-mm-gg hhmm).ext` |
| Rinominato o spostato | copia locale per hash, nessun trasferimento |
| Finanze | i CSV in conflitto restano accanto; Finanze li unisce per id |
| File generati da Thot e mai modificati (guida così com'è, `Finanze/.config.json` predefinito) | non vincono mai su un file dell'utente e non diventano copie in conflitto |

Un vault che contiene solo file generati è "vuoto": adotta l'altro vault senza
chiedere di unirli. Ogni dispositivo segna i propri file generati
(`SyncSession.markGenerated`, `FinanceDefaults.isUntouched`) e il segno viaggia
nell'elenco dei file, perché chi pianifica non ha il contenuto dei file
dell'altro. Dopo una sincronizzazione che cambia qualcosa, Thot ricarica Finanze
(`FinanceService.reload`): configurazione e transazioni sono tenute in memoria.

Le date di modifica viaggiano con i file. Prima di sovrascrivere una nota Thot
ne salva una versione (··· → Versioni); i file eliminati vanno in
`.thot/trash/<data>/`.

## Protocollo

Ogni connessione TCP inizia con un byte in chiaro: `P` (collegamento) o `S`
(sincronizzazione, seguito dall'id del dispositivo). Poi:

- **Collegamento**: nomi dei dispositivi, J-PAKE in tre round; il segreto è
  `SHA-256("thot-pairing-v1" ‖ chiave J-PAKE)`. Il dispositivo che mostra il
  codice lo accetta una volta sola, per 5 minuti, e lo annulla dopo 5 tentativi
  sbagliati. L'alfabeto (`34679ACDEFGHJKMNPQRTUVWXY`) esclude i caratteri che si
  confondono.
- **Sincronizzazione** (`SyncSession`), dentro `SecureChannel`:
  1. HELLO: versione del protocollo, dispositivo, id del vault (chi avvia ne
     propone uno nuovo se non lo ha), vault "vuoto" (nessun file o solo la
     guida intatta), generazione della base, richiesta di unione.
  2. Accordo sul vault: stesso id; oppure il vault vuoto adotta l'altro; due
     vault con note si uniscono solo se l'utente lo conferma
     (`DIFFERENT_VAULTS` → dialogo "Unisci").
  3. Chi risponde manda il suo elenco di file (e la sua base, se ha una
     generazione più vecchia: si usa sempre la base più vecchia, che al massimo
     produce una copia in conflitto in più, mai una perdita). Chi avvia
     pianifica e manda lo stato finale.
  4. Ciascuno chiede i contenuti che non ha, per hash (una copia in conflitto
     ha un nome che l'altro non conosce); arrivano a blocchi da 256 KB in
     `.thot/sync/incoming` e sono verificati.
  5. Chi risponde applica e conferma; chi avvia applica, salva la base
     (generazione + 1) e manda il commit; chi risponde salva la base.

## Android

- Il manifest chiede `INTERNET` (Android lo richiede per qualsiasi socket, anche
  locale), `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`,
  `CHANGE_WIFI_MULTICAST_STATE`.
- La sincronizzazione funziona con Thot in primo piano: in background Android
  chiude l'app.

## Prova sul campo (Fase 0, 3 novembre 2026)

Samsung SM-S938B e PC Linux, sonda temporanea poi rimossa:

| Rete | Ricerca | Collegamento | Canale | Trasferimento |
| :--- | :--- | :--- | :--- | :--- |
| Wi-Fi di casa | 0,8–1,8 s | 0,06–0,3 s | 0,05 s | 13–33 MB/s |
| Hotspot del telefono | 0,1–0,7 s | 0,06 s | 0,04 s | 7,6–9,4 MB/s |

## Prova sul campo (Fase 1, 3 novembre 2026)

Samsung SM-S938B con "Il mio vault" e un'istanza desktop di prova con un vault
nuovo, sulla Wi-Fi di casa; collegamento e sincronizzazione fatti a mano
dall'utente.

- Prima prova: due difetti. La guida aggiornata del vault nuovo e la sua
  configurazione Finanze predefinita, più recenti, hanno vinto sui file del
  telefono, lasciando quelli veri come copie "(conflitto …)". Ripristinati a
  mano sul telefono (i file rimossi sono nel cestino del vault); corretti con i
  file generati descritti sopra.
- Seconda prova: copia completa sul PC, nessun conflitto. Impronte MD5 del
  telefono uguali prima e dopo per tutti i file tranne `opencode.md`, cambiato
  anche sul telefono: il vault del PC, appena ricreato, non conteneva quella
  nota, quindi la modifica non viene dalla sincronizzazione. Il PC ha ricevuto
  la versione nuova.
- Finanze non si aggiornava sul PC dopo la sincronizzazione: corretto con
  `FinanceService.reload`. Una transazione aggiunta sul telefono compare sul PC
  dopo ⟳ senza riavviare.

## Prova sul campo (sincronizzazione automatica, 4 novembre 2026)

Samsung e istanza desktop, vault di prova su entrambi, Wi-Fi di casa, file
cambiati dall'esterno senza toccare le app: modifica nei due versi, nota nuova,
cancellazione (va nel cestino dell'altro), rinomina e conflitto arrivano in
14–21 s, con le impronte dei file uguali sui due lati.

## Bluetooth

`radio/RadioProtocol` descrive il protocollo, `radio/RadioBridge` il percorso,
`radio/LinuxRadio` i comandi di sistema (`bluetoothctl`, `busctl`, `nmcli`);
`com.thot.android.ThotRadio` è il lato telefono e deve restare allineato.

Il computer controlla ogni 45 s i dispositivi già sincronizzati che non vede in
rete. Si collega via Bluetooth LE, chiede id del vault e impronta del contenuto
(richiesta HMAC con sfida, risposta AES-GCM, chiave derivata dal segreto di
collegamento) e si sposta solo se il vault è lo stesso e l'impronta è diversa. Il
telefono crea allora un LocalOnlyHotspot e manda nome e password cifrati; il computer
ci entra con un profilo temporaneo, sincronizza e torna alla sua rete. Dopo un
passaggio fallito aspetta 5 minuti. Il telefono si annuncia solo se ci sono
dispositivi collegati e chiede i permessi solo allora.

Prova sul campo (4 novembre 2026): Samsung SM-S938B con Wi-Fi spento e PC Linux su
`deco`, vault di prova. Vault uguali: nessuno spostamento in 70 s. Modifica sul PC:
arrivata in 49 s. Modifica sul telefono: 52 s, confermata a mano anche scrivendo
dentro Thot. Il PC è rimasto fuori da `deco` 5–12 s e non restano profili di rete.
Un solo giro per verso: non è ancora una misura di affidabilità.

## Con Thot chiuso sul telefono

Opzione in Impostazioni, spenta di norma (`sync.background`). `ThotSyncService` è un
servizio in primo piano (`connectedDevice`) nel processo `:sync`, che esegue lo stesso
codice nativo senza finestra: `MainActivity.thotStartHeadless` chiama `startGraalApp`
con `-Dthot.headless=true`, e `MobileLauncher` avvia `BackgroundSync` invece di JavaFX.
Niente porting su Dalvik, che non può eseguire `thot-core` (bytecode Java 21, AGP 7.3,
minSdk 24): un'unica implementazione della sincronizzazione.

Sincronizza uno solo alla volta, l'app se è visibile e il servizio se non lo è. Alla
pausa l'app salva la nota, chiude il proprio `SyncService` e spegne il proprio
Bluetooth (`thot_app_visible.txt`, `thot_sync_background`); il servizio parte 3 s dopo,
così un dialogo di permesso non lo avvia. Il codice nativo non si può scaricare, quindi
quando l'app torna visibile il processo `:sync` termina e l'app ricarica ciò che è
cambiato. Senza il servizio Android rifiuta la rete temporanea all'app nascosta
(`LocalOnlyHotspot`, errore 3), perciò l'app nascosta non è sufficiente.

Per Google Play: non chiede l'esenzione dall'ottimizzazione batteria, non ammessa per
chi sincronizza periodicamente con un dispositivo; il tipo `connectedDevice` richiede la
dichiarazione in Play Console con il video del collegamento nell'app.

## Prova sul campo (Thot chiuso, 4 novembre 2026)

Samsung e Flatpak sul PC, Wi-Fi del telefono spento, processo principale ucciso:
PC→telefono 13 s, telefono→PC 51 s. A schermo spento 43 s e 41 s. In Doze forzato con
`adb`, senza esenzione e con il cavo collegato, 137 s e 42 s. Un passaggio per verso.
L'utente ha poi confermato a mano: chiusura dalle recenti, cavo staccato, riavvio.

## Limiti attuali

- La prima sincronizzazione richiede una rete in comune; il Bluetooth vale dopo.
- Via Bluetooth solo telefono Android e computer Linux, con Thot aperto sul computer.
  Consumo di batteria non misurato, né con Thot aperto né chiuso.
- Con Thot chiuso sul telefono, se il PC non lo vede in rete a schermo spento può
  passare alla rete temporanea anche con una Wi-Fi in comune (non provato).

- Collegamento solo con il codice; il QR non c'è ancora.
- I segreti di collegamento sono in chiaro nella cartella dati dell'app
  (privata su Android, `~/.config/thot` su Linux).

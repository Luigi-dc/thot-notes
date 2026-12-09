# Thot

Thot is a local-first app for Markdown notes and personal finance, for
Windows, macOS, Linux and Android. A vault is an ordinary folder of `.md`
files with their attachments next to them: no account, no server, no
mandatory database and no proprietary format. The search index is a cache
that can always be rebuilt from the files.

Website and downloads: <https://thot-notes.app>

The interface is JavaFX, touch-first and adaptive across phone, tablet and
desktop. Every view shares the same domain logic; the breakpoint changes only
the container, never the state of the note.

## Features

- **Writing**: one editor that lays out Markdown as you type, with headings,
  lists, GFM task lists, quotes, callouts, code, math, tables, footnotes,
  links, wikilinks and embedded notes. Autosave, atomic writes and detection
  of changes made outside Thot.
- **Images and attachments**: `![[photo.jpg|320x200|Caption|center]]`, a
  full-screen viewer with zoom and pan, attachments copied into the vault,
  pasted images and drag and drop.
- **Linked notes**: backlinks, tags, front-matter properties, an outline and
  a graph of links.
- **Search**: incremental, on SQLite FTS5, with an in-memory fallback.
- **Vault tree**: folders, notes and other files; renaming updates the links.
- **Versions**: local snapshots of each note.
- **Export**: Markdown, HTML and PDF.
- **Finance**: accounts, categories, budgets, recurring transactions, monthly
  and yearly overviews and a `thot-finance` block inside notes. CSV/TSV import
  with preview, deduplication and saved rules; CSV export everywhere and PDF
  on desktop; ZIP backup and restore. The data are CSV files in the vault.
- **ThotSync**: phone and computer kept in step over the local network, paired
  once with a code on screen, with encrypted transfers and no server.
- **Privacy**: an optional PIN (with fingerprint or face unlock on Android),
  auto-lock, and a switch that hides the whole Finance section.
- **Interface**: light and dark themes, text size, English and Italian.

## Requirements

- JDK 17 or later (the project compiles with `--release 17`)
- Maven 3.8.x (3.10 is not supported by the GluonFX plugin)
- Linux, macOS or Windows to run the desktop app
- Android SDK/NDK and GraalVM for Gluon only to build the Android package

## Build and run

```bash
mvn -q -DskipTests install
mvn -q -pl thot-desktop javafx:run
```

Run the tests, JavaFX UI tests included, headless:

```bash
mvn test \
  -Dtestfx.headless=true \
  -Dtestfx.robot=glass \
  -Dglass.platform=Monocle \
  -Dmonocle.platform=Headless \
  -Dprism.order=sw \
  -Dprism.text=t2k \
  -Djava.awt.headless=true
```

Monocle may print `Too small int buffer size`: that is a limit of the headless
framebuffer, not a failing test.

## Packaging

Each package needs the toolchain of its platform. The scripts are in
`scripts/`, the Flatpak manifests in `flatpak/` and `flathub/`.

```bash
# AppImage
./scripts/package-appimage.sh

# Flatpak (needs flatpak-builder and org.freedesktop.Sdk//26.08)
./scripts/package-flatpak.sh            # or --stage-only without flatpak-builder

# Windows and macOS, from Linux (needs podman: the tools run in a container)
./scripts/package-cross.sh              # or: windows, mac

# Android (needs GraalVM for Gluon, JDK 17, Android SDK/NDK)
./scripts/package-android.sh            # debug
./scripts/package-android.sh --release  # release
```

A release build signs with your keystore when `thot-mobile/keystore.properties`
exists (see `keystore.properties.example`), otherwise with the debug key.

## Project layout

```text
thot-core/      domain: vault, files, Markdown parser, search, export, snapshots, finance, sync
thot-platform/  platform services (file chooser, capabilities)
thot-ui/        JavaFX: editor, renderer, screens, theme, translations
thot-desktop/   desktop launcher
thot-mobile/    GluonFX launcher and Android configuration
scripts/        fonts, icons and packaging
```

The base Java package is `app.thot`; the Android `applicationId` is
`thot.notes`. Vault metadata live in `.thot/`, never inside the notes.

```text
My vault/
├── .thot/
│   ├── vault.properties
│   ├── index/
│   └── snapshots/
├── Note.md
├── Folder/
│   └── Project.md
└── attachments/
    ├── photo.png
    └── document.pdf
```

Notes can be moved or edited with any other editor. On restart Thot rebuilds
its index from the files; no data live only in the database.

## Security notes

Thot creates no account, sends no telemetry and needs no server. The code
makes no HTTP requests; the Android app asks for network permissions only so
that ThotSync can reach your own devices on the local network. The PIN is stored only as a
PBKDF2-HMAC-SHA256 hash (random salt, 210,000 iterations, constant-time
comparison). It locks the interface; it does **not** encrypt the vault, so
anyone with access to the folder can read the Markdown, CSV and attachments
with another program.

## License

Thot is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version. See `LICENSE`. Thot comes with no warranty.

Copyright © 2026 the Thot authors.

The license covers the code. The name "Thot" and the logo identify the
official app: if you publish a modified version, give it another name.

The libraries, fonts and icons Thot uses, with their licenses and copyright
notices, are listed in `THIRD-PARTY-NOTICES.md`. Font and icon license texts
ship next to the files.

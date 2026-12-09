# Pages in the pill's style (mobile) — design

Approved by the user on 2026-12-05 from the mockup `.superpowers/brainstorm/9614-1796422574/content/pages-v1.html` ("mi piace procedi").

## Scope

Android app only (phone and tablet with the glass pill). The desktop keeps its current look: every new rule hangs under a stable root class `mobile-ui`, set by `AppShell` when `Platform.isMobile()`, never toggled (unlike `has-pill`, which goes away with the keyboard).

## Notes

The folder dot hangs in the row's left margin (14 dp before the title, centred on the title line). Titles and previews start on the same line whether the note has a colour or not. *(Done: commit 154b915.)*

## Surfaces

A card is `-fx-bg-surface`, radius 18, no border, no shadow (a shadow forces the glass snapshot to render the whole card: see "Cost"). Section captions sit above their card, uppercase, muted, 12 px. Rows inside a card are separated by a hairline (`-fx-border-subtle`), padding 13×15.

## Finance (month)

- Header row: page title "Finanze"/"Finance" (as Notes' title), then the Anno/Mese segmented switch and the ⋯ (management) on the right. No + in the header: the pill's + adds a transaction.
- Under it: the month in a rounded bar across the whole width (prev · month · next). *(Changed 2026-12-05: beside the switch the month was cut on a phone.)*
- Balance card: "Saldo del mese", the large figure, then Income and Expenses as two tiles side by side (caption above the amount), then the comparison line (savings rate, vs last month, vs last year).
- "Uscite giornaliere" card: the existing daily bar chart.
- "Uscite per categoria" card: a ring (96 dp, the category colours, same order as the legend) centred above the legend rows (swatch, name, %, amount). *(Changed 2026-12-05: beside the ring the names wrapped letter by letter.)*
- "Budget" card: the budgets, or "Nessun budget" with an "Imposta" link that opens the budget sheet.
- Transactions: day caption (weekday and day, day total on the right) above a card holding that day's rows; each row starts with a 34 dp tile in its category colour showing the description's initial.

## Finance (year)

The same header. Summary and details in a card, the monthly chart in a card, the per-month rows in a card.

## Settings

- Same sections, same order, same controls.
- Each section: caption above, a card holding its rows.
- On/off settings are switches (the existing CheckBoxes, drawn as a 42×24 track with a sliding knob, without their own text: the row's label names them, and it stays their accessible text). Drop-downs on a row are 150 wide.
- Compact controls (switch, drop-down, a short value) sit on the right of their label on a phone, instead of below it.
- Actions (Apri cartella, Nuovo vault, Apri vault esistente, Collega dispositivo, Sincronizza ora, Ricostruisci indice, Aggiungi la guida) are rows in the accent colour.
- Text fields keep a field under their label (deviation from the mockup's "value ›" rows: a sheet per field would change how every field saves; recorded, to revisit if the user asks).

## Search

Recent searches are rows in a card (clock icon, query, chevron) instead of chips. A tap runs the search, as the chip does now.

## Cost

The glass blur photographs the page under the pill. On the phone Settings cost 10–77 ms a picture (other pages 4–10). Measured after the restyle (Galaxy S25 Ultra): Notes 3–10 ms, Finance about 6, Settings 13–14. So the budget is kept **per screen**: a screen over 12 ms (median of 30) gets plain glass by itself for the session; only Notes can mark the phone slow for good. Turning "Effetto vetro" off and on clears the session's verdicts.

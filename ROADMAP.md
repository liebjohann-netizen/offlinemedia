# OfflineMedia – Erweiterungs-Roadmap (v1.3)

Gesammelte Anforderungen für den nächsten Umsetzungsschritt (Basis: `v1.2`, sauberer Stand im Repo `liebjohann-netizen/offlinemedia`).

---

## 1. Videoplayer – Gesten & Bedienung (`PlayerActivity.kt`)
- **Pinch-to-Zoom & Verschieben (Pan):** Mit zwei Fingern ins Video ranzoomen (z. B. 1x–4x), bei Zoom frei verschieben + schneller Reset (`1x`-Button / Doppel-Tipp).
- **Netflix-Style Swipe-Regler (Hoch- & Querformat):**
  - Links hoch/runter swipen → **Helligkeit**
  - Rechts hoch/runter swipen → **Lautstärke**
  - Wenn pausiert / Controls sichtbar: vertikale Balken links & rechts direkt sichtbar und ziehbar.
- **Aufgeräumte Controls (ohne große Prev/Next-Buttons):**
  - Riesige Skip-Next/Prev-Buttons entfernen.
  - Kompakte **Zurück-Skip**- & **Vor-Skip**-Buttons (Standard: **5s zurück / 15s vor**).
- **Doppel-Tipp links / rechts:** Spult um die eingestellten Skip-Zeiten zurück bzw. vor (Standard: 5s / 15s).
- **Rechts gedrückt halten = 2x Tempo:** Solange der Finger auf der rechten Seite gedrückt bleibt, läuft das Video mit 2x Geschwindigkeit (beim Loslassen zurück auf normales Tempo).

## 2. Video-Ende, Bewertung & „Als Nächstes“-Vorschläge (`PlayerActivity.kt` + `PlaybackService.kt`)
- **Kurz vor Ende (ab eingestellter Schwelle, z. B. 90 % / 95 %):**
  - Einblendbarer Netflix-Style-Button **„Als geschaut markieren“** / weiter zum Endscreen.
- **3-Stufen-Bewertung am Ende (und im Player):**
  - Links: **👎 Dislike**
  - Mitte: **😐 Neutral** *(nur geschaut, keine Wertung)*
  - Rechts: **👍 Like**
- **YouTube-Style Endscreen mit Vorschlägen:**
  - Zeigt 3–4 passende nächste Videos (bevorzugt aus demselben Ordner, inkl. Thumbnails & Dauer).
  - **Auto-Geschaut bei Wechsel:** Wird ein Video aus den Vorschlägen gestartet, wird das vorherige automatisch als geschaut markiert.
- **Mini-Player unten (YouTube-Style):**
  - Zeigt während laufender Wiedergabe unten einen kompakten Mini-Player (Thumbnail, Titel, Play/Pause, Schließen, 1 Tipp zurück zum Vollbild).
  - **Verschwindet automatisch**, sobald das Video fertig geschaut wurde.

## 3. YouTube-Algorithmus-Sync (`VideoStore.kt` + `metube-companion/extension/`)
- **Beim Download (YouTube Swipe in `metube-companion/extension/swipe.js` + `swipe-yt-bridge.js`):**
  - Rechts-Swipe lädt herunter und fügt das Video auf YouTube nur zu **„Später ansehen“ (WL)** hinzu — **noch NICHT liken**.
- **Rückkanal vom Handy (`Movies/YouTube/.offlinemedia-events.json` per Syncthing):**
  - OfflineMedia schreibt pro YouTube-Video-ID `{ watched: true, rating: "like" | "neutral" | "dislike", updatedAt }`.
- **Automatische Ausführung auf YouTube (`background.js` + `swipe.js` + `swipe-yt-bridge.js`):**
  - **Geschaut + Neutral:** auf YouTube **als geschaut markieren** + aus „Später ansehen“ entfernen.
  - **Geschaut + 👍 Like:** auf YouTube **als geschaut markieren** + aus „Später ansehen“ entfernen + **liken**.
  - **Geschaut + 👎 Dislike:** auf YouTube **als geschaut markieren** + aus „Später ansehen“ entfernen + **disliken**.
  - Lokale Datei wird nach Ablauf der eingestellten Frist (z. B. 2–3 Tage) automatisch auf Handy & Laptop gelöscht.

## 4. ✓-Haken, Geschaut-Ordner & Detailliertere Einstellungen (`MainActivity.kt` + `VideoStore.kt`)
- **Sicherheitsabfrage beim ✓-Haken:** Kurzer „Bist du sicher?“-Dialog, bevor ein Video aus dem Feed in „✓ Geschaut“ verschoben/gelöscht wird.
- **Geschaut-Ordner / Aufbewahrung:**
  - Geschaute Videos bleiben noch **2 oder 3 Tage** (einstellbar) im **„✓ Geschaut“**-Bereich voll abspielbar & wiederherstellbar, bevor sie automatisch gelöscht werden.
  - Direkt erreichbar über die Kategorie-Leiste **und** über die Einstellungen.
- **Erweiterte Einstellungen:**
  - **Skip-Zeiten individuell:** Zurück (`5s / 10s / 15s / 30s`, Standard 5s) & Vor (`5s / 10s / 15s / 30s`, Standard 15s).
  - **Lösch-Frist nach Geschaut:** `Sofort / 2 Tage / 3 Tage / 7 Tage / Nie`.
  - **Schwelle für „Geschaut“ / End-Button:** `90% / 95% / Ende`.
  - **Bestätigungsdialog beim ✓-Haken:** An / Aus.
  - **2x-Tempo bei Gedrückthalten:** An / Aus.
  - **Direktlink zum „✓ Geschaut“-Ordner** + Speicherstatistik.

## 5. Kategorien
- **South Park** klar als eigene Kategorie (Ordner `South Park` existiert bereits und wird automatisch durch `scripts/southpark-refill.py` auf 4 Folgen aufgefüllt; prüfen, dass er in der Übersicht prominent sichtbar ist).

## 6. GitHub Public Release (`liebjohann-netizen/offlinemedia`)
- `LICENSE` (MIT) hinzufügen.
- Privatsphäre-Check (keine persönlichen Daten, Tokens oder hardcodierten privaten Pfade).
- Ausführliche `README.md` (Installation aus Releases, Syncthing-Setup + `.stignore`-Vorlage für Falk & andere).
- Repo von **Private** auf **Public** umstellen + `v1.3` Release mit fertiger APK veröffentlichen.

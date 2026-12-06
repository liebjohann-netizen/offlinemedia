# OfflineMedia

Schlanker, 100 % werbefreier **Offline-Video-, Audio- & Bücher-Player für Android** (Kotlin + Jetpack Compose + Media3/ExoPlayer) — gebaut für den Einsatz zusammen mit **MeTube + Syncthing** (funktioniert aber auch komplett eigenständig mit beliebigen lokalen Ordnern).

---

## Features (v1.7)

### Videoplayer – Gesten & Bedienung
- **Pinch-to-Zoom & Verschieben:** Mit zwei Fingern stufenlos ins Video ranzoomen (`1x`–`4x`), Bild frei verschieben + 1-Tipp-Reset (`Reset`-Chip oder Doppel-Tipp in die Mitte).
- **Netflix-Style Swipe-Regler (Hoch- & Querformat):** Links hoch/runter swipen steuert die **Helligkeit**, rechts hoch/runter die **Lautstärke** — bei pausiertem Video / eingeblendeten Controls sind beide Balken auch direkt sichtbar und ziehbar.
- **Aufgeräumte Controls:** Keine überladenen Prev/Next-Buttons — stattdessen kompakte **Zurück-Skip**- (`5s`) & **Vor-Skip**-Buttons (`15s`, beides frei einstellbar).
- **Doppel-Tipp links & rechts:** Spult um die eingestellten Skip-Zeiten zurück bzw. vor (mehrfach tippen addiert sich).
- **Rechts gedrückt halten = 2x Tempo:** Solange der Finger rechts gedrückt bleibt, läuft das Video mit `2x` Geschwindigkeit (beim Loslassen sofort zurück auf das gewählte Tempo).
- **Geschwindigkeit, PiP & Sleep-Timer:** `1x / 1.25x / 1.5x / 1.75x / 2x`, Pop-up-Fenster (Picture-in-Picture) & Sleep-Timer (`15 / 30 / 45 / 60 Min` oder `Ende der Folge`).

### Video-Ende, Bewertung & „Als Nächstes“
- **Netflix-Style End-Button:** Ab der eingestellten Schwelle (`90 %` / `95 %`) erscheint unten rechts ein kompakter Button **„Als geschaut markieren“**.
- **YouTube-Style Endscreen & 3-Stufen-Bewertung:** Am Video-Ende kannst du mit einem Tipp bewerten (**👎 Dislike** · **😐 Neutral** · **👍 Like**) und direkt eines der **3–4 vorgeschlagenen nächsten Videos** (bevorzugt aus demselben Ordner) starten.
- **YouTube-Algorithmus-Rückkanal (optional):** Für YouTube-Videos mit `[VideoID]` im Dateinamen schreibt OfflineMedia Status + Bewertung in `Movies/YouTube/.offlinemedia-events.json`. Zusammen mit Syncthing und einer passenden Browser-Extension werden Videos so automatisch auf YouTube als geschaut markiert, aus „Später ansehen“ entfernt und gelikt/dislikt.
- **YouTube-Style Mini-Player:** Live-Mini-Player am unteren Rand mit Fortschrittsbalken, Play/Pause, Schließen und 1-Tipp zurück zum Vollbild — verschwindet automatisch, sobald das Video fertig geschaut wurde.

### Eingebauter E-Book-Reader
- **EPUB direkt in der App lesen:** Blättern per Tipp an den Rand, Wischen oder Lautstärketasten; Inhaltsverzeichnis, Buchfortschritt mit Schieberegler, Leseposition pro Buch. Komplett offline, ohne Netzwerkzugriff.
- **Lese-Einstellungen (Aa):** Farbschema (Dunkel, Schwarz, Sepia, Hell), Schriftgröße, Serif/Sans, Zeilenabstand, Ränder, Blocksatz, Helligkeit, Bildschirm anlassen.
- **PDF direkt in der App:** Seiten scharf gerendert, Zoomen per Doppeltipp/zwei Fingern, Nachtmodus, Leseposition pro Datei. Ab Android 15 zusätzlich **Textmodus**: der PDF-Text wird Seite für Seite als fließender Text angezeigt, gut lesbar auf dem Handy (nicht bei eingescannten PDFs ohne Text).
- **Bücherregal in Kacheln:** Genres als Kacheln mit Cover (wie bei Videos), mehrteilige Bücher in richtiger Reihenfolge (Teil 2 vor Teil 10).
- **Fertig gelesen → Behalten oder Löschen:** Behaltene Bücher bleiben dauerhaft im Regal „Gelesen“ (Lesezeichen-Symbol), auf Handy und Laptop. Löschen entfernt das Buch auf beiden Geräten (am Laptop 7 Tage im Syncthing-Papierkorb). Der Lesestatus liegt zusätzlich in `Documents/Buecher/.offlinemedia-books.json` und übersteht so ein Neuaufsetzen des Handys.
- **Wiedergabe-Einstellungen (Zahnrad im Player):** Geschwindigkeit, Sleep-Timer, Sprungzeiten.
- **Schlanker Fortschrittsbalken mit Vorschaubild:** Beim Drücken oder Ziehen zeigt ein kleines Fenster das Bild an dieser Stelle.

### 3-Tab-Mediathek & Sichere Aufbewahrung
- **Videos | Audio | Bücher:** Alle Offline-Medien sauber in einer App.
  - **Videos:** `.webm`, `.mp4`, `.mkv`, `.m4v`, `.mov` inkl. echter `<Dateiname>.jpg`-Thumbnails und Ordnern als Kategorie-Chips (z. B. `Dokus`, `Wissenschaft`).
  - **Serien:** Unterordner von `Movies/YouTube/Serien/` (z. B. `Serien/Babylon Berlin/S01E01 - Titel.mp4`) landen gemeinsam im Ordner „Serien“, dort nach Serie gruppiert und in Folgenreihenfolge sortiert, schlagen am Ende die nächste Folge vor und kommen nie beim Zufalls-Button dran.
  - **Audio:** `.mp3`, `.m4a`, `.m4b`, `.opus`, `.ogg`, `.flac`, `.wav`, `.aac` mit `cover.jpg` / `folder.jpg` und Hintergrund-Wiedergabe (`MediaSessionService` + Sperrbildschirm-Steuerung).
  - **Bücher:** `.epub`, `.pdf`, `.cbz`, `.cbr`, `.mobi` mit automatischer EPUB-Cover-Extraktion, Genre-Chips, DE/EN-Sprachfilter und EPUB/PDF-Lesen direkt in der App (CBZ/MOBI im installierten Reader).
- **Sicherheitsabfrage & „✓ Geschaut“-Ordner:** Optionaler Bestätigungsdialog beim ✓-Haken. Geschaute Inhalte bleiben je nach Einstellung (`Sofort / 2 Tage / 3 Tage / 7 Tage / Nie`) im Bereich **„✓ Geschaut“** voll abspielbar & wiederherstellbar, bevor sie automatisch (inkl. Thumbnail) gelöscht werden.

---

## Installation

1. Die neueste `OfflineMedia-v*.apk` aus den [**GitHub Releases**](../../releases) herunterladen und auf Android installieren (*„Installation aus unbekannten Quellen“* erlauben).
2. Beim ersten Start **„Zugriff auf alle Dateien“** erlauben, damit OfflineMedia die lokalen Medienordner lesen (und abgelaufene geschaute Videos aufräumen) kann.

---

## Syncthing-Setup (Laptop / Server ↔ Android)

OfflineMedia scannt diese Standardordner auf dem internen Speicher des Smartphones:

| Inhalt | Ordner auf Android | Beispiel auf Laptop / Server | Syncthing-Modus |
| :--- | :--- | :--- | :--- |
| **Videos** | `/storage/emulated/0/Movies/YouTube` | `~/Medien/YouTube` | **Senden & Empfangen** |
| **Podcasts** | `/storage/emulated/0/Music/Podcasts` | `~/Medien/Podcasts` | **Senden & Empfangen** |
| **Hörspiele / Hörbücher** | `/storage/emulated/0/Music/Hoerbuecher` | `~/Medien/Hoerbuecher` | **Senden & Empfangen** |
| **Bücher / Mangas** | `/storage/emulated/0/Documents/Buecher` | `~/Medien/Buecher` | **Senden & Empfangen** |

### Warum überall „Senden & Empfangen“?
1. **Bücher:** Löschen und der Lesestatus (`.offlinemedia-books.json`) gehen so auch zurück an den Laptop.
2. **Automatisches Aufräumen:** Wenn OfflineMedia ein geschautes Video nach der gewählten Frist (z. B. 2–3 Tage) auf dem Handy löscht, löscht Syncthing es automatisch auch auf dem Laptop/Server.
3. **YouTube-Rückkanal:** Die kleine Datei `.offlinemedia-events.json` wird automatisch vom Handy zurück auf den Laptop/Server synchronisiert.

### Empfohlene `.stignore`-Vorlage (für `~/Medien/YouTube/.stignore`)
Damit temporäre Downloader-Dateien, Jellyfin-Metadaten oder Cache-Ordner nicht unnötig aufs Handy kopiert werden, lege folgende `.stignore` in deinem Video-Ordner auf dem Server/Laptop an:

```gitignore
# Temporäre MeTube-/yt-dlp-Dateien & Server-Metadaten nicht aufs Handy syncen
.tmp
.metube
.trash
.downloaded-ids.txt
.watched-ids.json
.southpark-queue.json
*.part
*.ytdl
*.trickplay
*.nfo
```

> **Wichtig:** `.offlinemedia-events.json` gehört **nicht** in die `.stignore`, damit deine Bewertungen & Geschaut-Events zurück auf den Laptop synchronisiert werden können.

### Galerie sauber halten (`.nomedia`)
Lege eine leere Datei namens `.nomedia` in `Movies/YouTube` (und optional `Music/Podcasts` / `Music/Hoerbuecher`), damit die `.jpg`-Thumbnails nicht in deiner normalen Android-Fotogalerie auftauchen.

---

## Selbst bauen

Voraussetzungen: **JDK 17** und **Android SDK** (API 36).

```bash
git clone https://github.com/liebjohann-netizen/offlinemedia.git
cd offlinemedia
echo "sdk.dir=$HOME/android-sdk" > local.properties
# Optional für das Live-Sync-Symbol (zusammen mit medien-server/scripts/umwandlung-live.py):
# echo "sync.url=https://<dein-server>.ts.net:8086/sync" >> local.properties
./gradlew assembleDebug
```

Die fertige APK liegt anschließend unter `app/build/outputs/apk/debug/app-debug.apk` und lässt sich direkt per ADB installieren:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Lizenz

Veröffentlicht unter der [MIT License](LICENSE).

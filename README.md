# OfflineMedia

Schlanker, 100 % werbefreier **Offline-Video- & Audio-Player für Android** (Kotlin + Jetpack Compose + Media3/ExoPlayer) — gebaut für den Einsatz zusammen mit **MeTube + Syncthing**.

## Features

- **3-Tab-Zentrale (Videos | Audio | Bücher):** Alle Offline-Medien sauber an einem Ort umschaltbar.
- **Videos & Audio offline:** Spielt `.webm`, `.mp4`, `.mkv`, `.mov`, `.mp3`, `.m4a`, `.m4b`, `.opus`, `.ogg`, `.flac` direkt vom lokalen Speicher — kein laufender Server, kein Internet nötig.
- **Bücher-Regal:** Zeigt `.epub` / `.pdf` / `.cbz` aus `Documents/Buecher` inkl. EPUB-Cover, Titel/Autor, Suche & ✓-Gelesen-Haken; ein Tipp öffnet das Buch direkt im installierten E-Book-Reader.
- **Echte YouTube-Thumbnails & Cover:** Liest `<Dateiname>.jpg` (sowie `cover.jpg` / `folder.jpg` für Hörspiele & Podcasts) statt zufälliger Video-Standbilder und bereinigt Video-IDs aus dem Titel.
- **Ordner als Kategorien:** Unterordner (z. B. `Dokus`, `Wissenschaft`, `South Park`, `Podcasts`, `Hörspiele`) erscheinen direkt oben als Filter-Chips.
- **Position merken:** Speichert alle 2 Sekunden die genaue Abspielposition und sortiert angefangene Inhalte automatisch ganz nach oben (*Weiterschauen*).
- **Hintergrund-Wiedergabe:** Echter `MediaSessionService` — Display sperren und weiterhören inkl. Sperrbildschirm-Steuerung und Mini-Player-Leiste.
- **Pop-up-Fenster (PiP):** Eigener PiP-Button im Player + automatisches PiP beim Wischen zum Homescreen.
- **Sleep-Timer:** `15 / 30 / 45 / 60 Min` oder `Ende der Folge` direkt im Player.
- **Geschwindigkeit:** `1x / 1.25x / 1.5x / 1.75x / 2x`.
- **✓-Geschaut + sicheres 2-Tage-Aufräumen:** Abgehakte oder fertig geschaute Inhalte (≥ 95 %) wandern mit Rückgängig-Option in `✓ Geschaut` und werden nach 2 Tagen automatisch (inkl. Cover) gelöscht — über Syncthing auch auf dem Server/Laptop.

## Gescannte Ordner auf dem Handy

- `/storage/emulated/0/Movies/YouTube` (Videos + Unterordner)
- `/storage/emulated/0/Music/Podcasts` (Podcasts)
- `/storage/emulated/0/Music/Hoerbuecher` (Hörspiele & Hörbücher)

*(Tipp: Eine leere `.nomedia`-Datei im Ordner verhindert, dass die `.jpg`-Cover in der Handy-Galerie auftauchen.)*

## Installation

1. Fertige `.apk` aus den **GitHub Releases** herunterladen und auf Android installieren.
2. Beim ersten Start **„Zugriff auf alle Dateien“** erlauben.

## Selbst bauen

Voraussetzungen: JDK 17 + Android SDK (API 36).

```bash
echo "sdk.dir=$HOME/android-sdk" > local.properties
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

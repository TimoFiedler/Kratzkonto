# Kratzkonto

Ein Zeitkonto fürs Rückenkratzen, für zwei Personen auf zwei Android-Handys. Wer kratzt, bekommt die Zeit gutgeschrieben. Wer gekratzt wird, zahlt.

**[APK herunterladen](https://github.com/TimoFiedler/Kratzkonto/releases/latest)** (Android 8 oder neuer)

| Konto | Stoppuhr | Auszug | Farben |
|---|---|---|---|
| ![Konto](docs/bilder/konto.png) | ![Stoppuhr](docs/bilder/stoppuhr.png) | ![Auszug](docs/bilder/auszug.png) | ![Dunkel](docs/bilder/dunkel.png) |

## Beispiel

Timo hat 10 Minuten auf dem Konto, Hanna 5. Hanna kratzt Timo 5 Minuten. Danach hat Timo 5 und Hanna 10. Ins Minus rutschen ist erlaubt, das heißt dann Dispo.

## Einrichten

1. APK auf beiden Handys laden und öffnen. Android fragt beim ersten Mal, ob der Browser Apps installieren darf. Das muss man einmal erlauben.
2. Auf dem ersten Handy **Konto eröffnen**, Namen und Startguthaben eintragen.
3. **Einladung schicken**, zum Beispiel per WhatsApp.
4. Auf dem zweiten Handy **Ich habe einen Code** wählen und die Nachricht einfügen. Alternativ die Nachricht direkt mit Kratzkonto teilen oder den Code abtippen.
5. Benachrichtigungen erlauben, sonst bekommt man Änderungen nicht mit.

Manche Hersteller (Xiaomi, Samsung, Huawei) beenden Apps im Hintergrund. Falls Meldungen ausbleiben: in den Android-Einstellungen bei Kratzkonto den Akku auf „Nicht eingeschränkt“ stellen.

## Was die App kann

- **Stoppuhr** mit Pause und optionalem Ziel (5, 10 oder 15 Minuten). Sie läuft weiter, wenn die App zu ist. Nach 45 Minuten fragt sie nach, ob ihr noch kratzt.
- **Vor dem Buchen prüfen:** Dauer, Kratzer, Datum und Notiz lassen sich anpassen.
- **Nachtragen, ändern, löschen, zurückholen.** Die andere Person bekommt jedes Mal eine Benachrichtigung mit altem und neuem Wert.
- **Farben:** acht Paletten, dazu Haupt- und Zweitfarbe frei wählbar, Tönung vom Hintergrund, hell, dunkel oder schwarz. Die Schrift bleibt bei jeder Wahl lesbar.
- **Mein Rücken juckt:** schickt dem anderen Handy einen Hilferuf.
- **Live-Anzeige**, wenn beim anderen gerade die Stoppuhr läuft.
- Ränge, Stempelkarte und eine Strichliste für jede volle Minute. Die Karte auf der Startseite kann man zerkratzen.

## Neues Handy

Den Code findet man unter **Mehr → Verbindung**. Auf dem neuen Handy eingeben und auswählen, wer man ist. Das andere Handy muss die App dafür einmal öffnen, denn dort liegen die Daten. Gehen beide Handys gleichzeitig verloren, ist das Konto weg.

## Datenschutz

Es gibt keine Anmeldung und keinen eigenen Server. Die Handys schicken sich Nachrichten über [ntfy.sh](https://ntfy.sh), einen freien Nachrichtendienst.

- Alles wird auf dem Handy mit AES-256-GCM verschlüsselt. Schlüssel und Kanalname entstehen aus dem Einladungscode (80 Bit Zufall).
- ntfy.sh sieht IP-Adressen, Zeitpunkte und verschlüsselten Text, aber keine Namen, Zeiten oder Notizen.
- Nachrichten bleiben dort in der Regel zwölf Stunden liegen. War ein Handy länger offline, schickt das andere seinen Stand noch mal.
- Wer den Code hat, kann mitlesen und buchen. Er gehört also nur an die eine Person.

### Eigener Server

Beim Eröffnen lässt sich unter **Eigenen Server benutzen** ein selbst gehosteter ntfy-Server eintragen. Er muss per HTTPS erreichbar sein.

```yaml
services:
  ntfy:
    image: binwiederhier/ntfy
    command: serve
    environment:
      NTFY_BASE_URL: https://ntfy.example.de
      NTFY_CACHE_FILE: /var/cache/ntfy/cache.db
      NTFY_CACHE_DURATION: 72h
      NTFY_BEHIND_PROXY: "true"
    volumes:
      - ./cache:/var/cache/ntfy
    restart: unless-stopped
```

## Technik

| Ordner | Inhalt |
|---|---|
| `kern/` | Buchungen, Abgleich, Verschlüsselung, Farbrechnung. Reines Kotlin ohne Android. |
| `app/` | Oberfläche (Jetpack Compose), Benachrichtigungen, Hintergrunddienst |

Jede Änderung wird zuerst lokal gespeichert und dann verschickt. Jeder Datensatz hat eine Versionsnummer, die höhere gewinnt. Jede Nachricht trägt eine Prüfsumme über das ganze Konto. Stimmt sie nach dem Einspielen nicht überein, tauschen beide Handys ihren kompletten Stand aus.

### Selbst bauen

Android Studio öffnen und starten, oder mit JDK 17 und Gradle 8.14:

```sh
gradle :kern:test            # Tests ohne Emulator
gradle :app:assembleDebug
```

Mit `NTFY_URL=http://localhost:2586` laufen die Abgleich-Tests gegen einen echten ntfy-Server statt gegen den eingebauten Nachbau.

Bei jedem Push baut GitHub Actions die App, testet sie gegen einen echten ntfy-Server und klickt sie im Emulator einmal komplett durch. Bilder und Logs davon liegen im Branch `testlauf`.

### Neue Version veröffentlichen

Updates lassen sich nur installieren, wenn sie mit demselben Schlüssel signiert sind. Er liegt bewusst nicht im Repo.

```sh
export KRATZ_KEYSTORE=/pfad/zu/kratzkonto.jks
export KRATZ_PASSWORT=...
gradle :app:assembleRelease
```

Vorher `versionCode` und `versionName` in `app/build.gradle.kts` hochzählen.

## Schrift

[Bricolage Grotesque](https://github.com/ateliertriay/bricolage), SIL Open Font License, siehe `SCHRIFT-LIZENZ.txt`.

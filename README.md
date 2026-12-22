# Kratzkonto

Ein Zeitkonto fürs Rückenkratzen, für zwei Personen auf zwei Android-Handys. Wer kratzt, bekommt die Zeit gutgeschrieben. Wer gekratzt wird, zahlt.

**[APK herunterladen](https://github.com/TimoFiedler/Kratzkonto/releases/latest)** (Android 8 oder neuer)

| Konto | Stoppuhr | Auszug | Farben |
|---|---|---|---|
| ![Konto](docs/bilder/konto.png) | ![Stoppuhr](docs/bilder/stoppuhr.png) | ![Auszug](docs/bilder/auszug.png) | ![Dunkel](docs/bilder/dunkel.png) |

| Einladung | Rückenkarte | Überweisen | Auswertung |
|---|---|---|---|
| ![Einladung](docs/bilder/einladung.png) | ![Rückenkarte](docs/bilder/rueckenkarte.png) | ![Überweisen](docs/bilder/ueberweisen.png) | ![Auswertung](docs/bilder/auswertung.png) |

## Beispiel

Timo hat 10 Minuten auf dem Konto, Hanna 5. Hanna kratzt Timo 5 Minuten. Danach hat Timo 5 und Hanna 10. Ins Minus rutschen ist erlaubt, das heißt dann Dispo.

## Einrichten

1. APK auf beiden Handys laden und öffnen. Android fragt beim ersten Mal, ob der Browser Apps installieren darf. Das muss man einmal erlauben.
2. Auf dem ersten Handy **Konto eröffnen**, Namen und Startguthaben eintragen.
3. **Einladen** antippen. Dort gibt es drei Wege, einer reicht:
   - **QR-Code**, den das andere Handy in der App scannt.
   - **Sechs Ziffern** zum Abtippen. Sie gelten nur, solange die Einladung offen ist, wechseln alle zehn Minuten und funktionieren genau einmal.
   - **Link** per WhatsApp, Signal oder was ihr sonst nutzt. Er führt auf eine kleine Seite mit Download und „Einladung annehmen“. Ist die Seite nicht erreichbar, verschickt die App eine Nachricht mit Code, die man kopiert und einfügt.
4. Auf dem zweiten Handy **Einladung annehmen**, danach Namen und Gesicht aussuchen. Wer schon ein leeres Konto eröffnet hat, kann die Einladung trotzdem annehmen, das leere Konto wird ersetzt.
5. Benachrichtigungen erlauben, sonst bekommt man Änderungen nicht mit.

Manche Hersteller (Xiaomi, Samsung, Huawei) beenden Apps im Hintergrund. Falls Meldungen ausbleiben: in den Android-Einstellungen bei Kratzkonto den Akku auf „Nicht eingeschränkt“ stellen.

## Was die App kann

- **Stoppuhr** mit Pause und optionalem Ziel (5, 10 oder 15 Minuten). Sie läuft weiter, wenn die App zu ist. Nach 45 Minuten fragt sie nach, ob ihr noch kratzt.
- **Vor dem Buchen prüfen:** Dauer, Kratzer, Datum und Notiz lassen sich anpassen.
- **Nachtragen, ändern, löschen, zurückholen.** Die andere Person bekommt jedes Mal eine Benachrichtigung mit altem und neuem Wert.
- **Farben:** acht Paletten, dazu Haupt- und Zweitfarbe frei wählbar, Tönung vom Hintergrund, hell, dunkel oder schwarz. Die Schrift bleibt bei jeder Wahl lesbar.
- **Mein Rücken juckt:** auf den gezeichneten Rücken tippen, wo es juckt. Das andere Handy zeigt die Stelle und kann mit „Kratzen starten“, „Komme gleich“ oder „Später“ antworten. Die Stelle wird beim Buchen als Notiz vorgeschlagen.
- **Zeit überweisen:** Minuten verschenken, mit Verwendungszweck. Zählt nicht als gekratzt.
- **Krallen vergeben:** Wer gekratzt wurde, bewertet mit 1 bis 5 Krallen.
- **Auswertung** im Auszug: die letzten sieben Tage, längste Sitzung, Lieblingsstelle, Ränge und Stempelkarte.
- **Widget** mit beiden Kontoständen und Knopf zur Stoppuhr. Pause und Stopp gehen auch aus der Benachrichtigung.
- **Live-Anzeige**, wenn beim anderen gerade die Stoppuhr läuft.
- Eine Strichliste für jede volle Minute. Die Karte auf der Startseite kann man zerkratzen.
- Einmal am Tag schaut die App auf GitHub nach einer neuen Version. Gibt es eine, steht das unter **Mehr**.

## Neues Handy

Auf dem Handy, das noch läuft, **Mehr → Neues Handy verbinden** öffnen. Es muss nicht das alte sein, das von der anderen Person geht genauso. Auf dem neuen Handy scannen, Ziffern abtippen oder den Link öffnen und auswählen, wer man ist.

## Sicherung

Die Daten liegen nur auf den beiden Handys. Unter **Mehr → Sicherung speichern** landet das ganze Konto in einer Textdatei. Einspielen geht auf dem Startbildschirm mit **Sicherung wiederherstellen**, danach sucht man aus, wer man ist. Was seit der Sicherung passiert ist, holt sich die App vom anderen Handy. In der Datei steckt auch der Zugang zum Konto, also nicht herumliegen lassen.

## Von 1.0.0 umsteigen

1.1.0 ist mit einem neuen Schlüssel signiert. Android installiert sie deshalb nicht über 1.0.0, die alte App muss einmal runter. Das Konto bleibt erhalten, wenn ihr es **nacheinander** macht, nie beide gleichzeitig:

1. Auf Handy B (noch 1.0.0) unter **Mehr → Code schicken** die Einladung an Handy A schicken.
2. Auf Handy A die alte App löschen und 1.1.0 installieren. Die Nachricht kopieren, dann **Einladung annehmen → Aus Zwischenablage einfügen**. Den Namen eintippen und danach auswählen, wer man ist. Dafür muss die App auf Handy B offen sein.
3. Erst wenn auf Handy A alle Buchungen da sind: dort **Mehr → Neues Handy verbinden** öffnen. Auf Handy B die alte App löschen, 1.1.0 installieren, **Einladung annehmen** und den QR-Code scannen.

## Verschiedene Versionen

1.0.0 und 1.1.0 gleichen miteinander ab. Überweisen und Krallen gibt es erst, wenn beide Handys mindestens 1.1.0 haben.

## Datenschutz

Es gibt keine Anmeldung und keinen eigenen Server. Die Handys schicken sich Nachrichten über [ntfy.sh](https://ntfy.sh), einen freien Nachrichtendienst.

- Alles wird auf dem Handy mit AES-256-GCM verschlüsselt. Schlüssel und Kanalname entstehen aus dem Einladungscode (80 Bit Zufall).
- ntfy.sh sieht IP-Adressen, Zeitpunkte und verschlüsselten Text, aber keine Namen, Zeiten oder Notizen.
- Nachrichten bleiben dort in der Regel zwölf Stunden liegen. War ein Handy länger offline, schickt das andere seinen Stand noch mal.
- Wer die Einladung hat, kann mitlesen und buchen. Sie gehört also nur an die eine Person.
- Im Link steht alles Private hinter dem `#`. Diesen Teil schickt ein Browser nie an den Webserver.
- Die sechs Ziffern sind nicht der Schlüssel. Sie bestimmen nur einen Kanal, auf dem beide Handys per ECDH (P-256) einen Schlüssel aushandeln. Damit geht die echte Einladung verschlüsselt rüber, an genau ein Gerät. Wer nur mitliest, hat nichts davon. Wer die Ziffern kennt oder errät und schneller ist, bekommt die Einladung, und das richtige Handy bekommt eine Absage. Dann besser ein neues Konto eröffnen. Gegen einen Server, der sich aktiv dazwischenhängt, schützen sechs Ziffern nicht. Wer das ausschließen will, scannt den QR-Code.
- Für die Einladungsseite und die Suche nach Updates fragt die App GitHub. Dabei geht nichts über das Konto mit.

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
| `app/` | Oberfläche (Jetpack Compose), Benachrichtigungen, Hintergrunddienst, Widget |
| `docs/` | Einladungsseite für GitHub Pages |

Jede Änderung wird zuerst lokal gespeichert und dann verschickt. Jeder Datensatz hat eine Versionsnummer, die höhere gewinnt. Neue Felder kommen immer hinten dran, damit ältere Versionen sie überlesen können. Jede Nachricht trägt eine Prüfsumme über das ganze Konto. Stimmt sie nach dem Einspielen nicht überein, tauschen beide Handys ihren kompletten Stand aus.

### Selbst bauen

Android Studio öffnen und starten, oder mit JDK 17 und Gradle 8.14:

```sh
gradle :kern:test            # Tests ohne Emulator
gradle :app:assembleDebug
```

Die Tests bauen den Kern von 1.0.0 aus dem Git-Tag mit und lassen beide Versionen miteinander reden. Fehlt der Tag, hilft `git fetch origin tag v1.0.0`.

Mit `NTFY_URL=http://localhost:2586` laufen die Abgleich-Tests gegen einen echten ntfy-Server statt gegen den eingebauten Nachbau.

Bei jedem Push baut GitHub Actions die App, testet sie gegen einen echten ntfy-Server, spielt sie im Emulator über eine benutzte 1.0.0 und klickt sie einmal komplett durch. Bilder und Logs davon liegen im Branch `testlauf`.

### Neue Version veröffentlichen

1. `versionCode` und `versionName` in `app/build.gradle.kts` hochzählen.
2. Notizen in `release/x.y.z.md` schreiben. Fehlen sie, nimmt GitHub die Commits.
3. Auf `main` bringen. Sind alle Tests grün, signiert GitHub Actions die getestete APK und legt das Release `vx.y.z` an. Dort suchen die App und die Einladungsseite.

Dafür braucht das Repo einmalig zwei Secrets unter **Settings → Secrets and variables → Actions**:

- `KRATZ_KEYSTORE_B64`: die Schlüsseldatei als Base64
- `KRATZ_PASSWORT`: das Passwort dazu

Ohne Secrets nimmt der Workflow eine fertig signierte `release/Kratzkonto-x.y.z.apk`, falls eine da ist. Der Schlüssel selbst gehört nie ins Repo. Updates lassen sich nur installieren, wenn sie mit demselben Schlüssel signiert sind, darum prüft der Workflow den Fingerabdruck.

Von Hand signieren geht weiterhin:

```sh
export KRATZ_KEYSTORE=/pfad/zu/kratzkonto.jks
export KRATZ_PASSWORT=...
gradle :app:assembleRelease
```

### Einladungsseite

`docs/index.html` läuft über GitHub Pages: **Settings → Pages → Deploy from a branch**, Branch `main`, Ordner `/docs`.

## Schrift und Bibliotheken

[Bricolage Grotesque](https://github.com/ateliertriay/bricolage), SIL Open Font License, siehe `SCHRIFT-LIZENZ.txt`.

QR-Codes: [ZXing](https://github.com/zxing/zxing) und [zxing-android-embedded](https://github.com/journeyapps/zxing-android-embedded), Apache License 2.0.

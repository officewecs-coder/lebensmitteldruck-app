# Lebensmitteldruck – Android-App (Stufe 1)

App-Hülle um den mobilen Shop www.lebensmitteldruck.com (JTL-Shop 5.8.5).
Alle Shop-Funktionen bleiben erhalten: Kundengruppen-Preise, Zahlungsarten
(PayPal, Mollie, Vorkasse, Rechnung), Konfigurator und Login.

## Was die App kann

- Shop in der App mit unterer Navigation: Start, Suche, Merkzettel, Warenkorb, Konto
- Login bleibt gespeichert (Cookies werden dauerhaft gesichert)
- **Foto-Upload** im Konfigurator: Auswahl „Foto aufnehmen“, „Aus Galerie wählen“ oder „Datei auswählen“
  (ohne Kamera-Berechtigung, nutzt die Kamera-App und den Android-Fotoauswahl-Dialog)
- PayPal- und Mollie-Checkout bleiben in der App (inkl. PayPal-Popup)
- Downloads (z. B. GRATIS-Vorlagen) über den Android-Downloadmanager
- Externe Links (Facebook, Mail, Telefon, WhatsApp) öffnen in der passenden App
- Offline-Hinweis mit „Erneut versuchen“, Pull-to-refresh oben auf der Seite
- Shop-Links (www.lebensmitteldruck.com) öffnen direkt die App (App Links)
- Splash-Screen und App-Icon im Shop-Design (W-Signet, Farben #0C72A7 / #FB8004 / #266DD9)

## Erkennung der App im Shop

- User-Agent enthält `LebensmitteldruckApp/<version>` → serverseitig auswertbar (z. B. App-Bonuspunkte im Bonus-Plugin)
- Im Browser steht `window.LDApp` zur Verfügung (`isApp()`, `platform()`, `appVersion()`, `share(titel, url)`)
- Das `<html>`-Element bekommt die Klassen `ld-app ld-app-android`. Damit lassen sich im BERLIN-Template
  Elemente nur in der App ausblenden, z. B.:

```css
.ld-app .footer-app-badges,
.ld-app #consent-banner-ios-hint { display: none !important; }
```

## Bauen

Voraussetzung: Android Studio (Ladybug oder neuer) oder JDK 17 + Android SDK 36.

```bash
./gradlew assembleDebug      # Test-APK: app/build/outputs/apk/debug/
./gradlew bundleRelease      # Play-Store-Bundle (AAB), braucht Signatur, siehe unten
```

Auf GitHub baut `.github/workflows/android.yml` bei jedem Push automatisch die Test-APK
(Download unter Actions → Artifacts).

## Signatur für den Play Store

1. Einmalig Upload-Schlüssel erzeugen (gut aufbewahren, nicht ins Repo!):
   ```bash
   keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Lokal: `keystore.properties` im Projektordner anlegen:
   ```
   storeFile=/pfad/zu/upload.jks
   storePassword=...
   keyAlias=upload
   keyPassword=...
   ```
   Oder in GitHub als Secrets: `LD_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `LD_KEYSTORE_PASSWORD`,
   `LD_KEY_ALIAS`, `LD_KEY_PASSWORD`.
3. In der Play Console „Play App Signing“ aktivieren und das AAB hochladen.

## App Links aktivieren (Server)

Datei `https://www.lebensmitteldruck.com/.well-known/assetlinks.json` per SFTP anlegen.
Den SHA-256-Fingerprint gibt die Play Console unter *Einrichtung → App-Signatur* aus:

```json
[{
  "relation": ["delegate_permission/common.handle_all_urls"],
  "target": {
    "namespace": "android_app",
    "package_name": "com.lebensmitteldruck.app",
    "sha256_cert_fingerprints": ["AA:BB:...:ZZ"]
  }
}]
```

## Play-Store-Checkliste

- [ ] App in der Play Console anlegen, Paketname `com.lebensmitteldruck.app`
- [ ] Store-Eintrag: Icon `store/icon-512.png`, Feature-Grafik 1024×500, mind. 2 Screenshots
- [ ] Datenschutzerklärung-URL: https://www.lebensmitteldruck.com/Datenschutz
- [ ] Formular „Datensicherheit“: Kontodaten, Bestelldaten, vom Nutzer hochgeladene Fotos (zum Druck)
- [ ] Hinweis zur Kontolöschung (Link auf Shop-Konto bzw. Kontakt)
- [ ] Inhaltseinstufung und Zielgruppe ausfüllen
- [ ] Bei Privat-Entwicklerkonto: geschlossener Test mit 12 Testern über 14 Tage vor Produktion

## Projektstruktur

- `MainActivity.kt` – WebView, Navigation, Upload, Downloads, Popups
- `ShopConfig.kt` – Shop-Adressen, erlaubte Domains (Shop + Zahlungsanbieter)
- `AppBridge.kt` – JavaScript-Schnittstelle `window.LDApp`

## Nächste Stufe

Native Flutter-App mit eigener App-API (siehe Konzept), Push-Nachrichten und native Bonuspunkte-Anzeige.

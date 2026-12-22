# Rasoi

Our Personal Rasoi.

A small Android app for planning breakfast, lunch and dinner for the week, keeping a recipe book
and pantry, and building the grocery list. Java, with two libraries (ML Kit to read pictures, PdfBox to read invoices). Sync between phones is optional and
goes through your own Google Sheet (`sync/Code.gs`, see `SETUP.md`).

Add what you bought by typing or speaking one line, sharing an order screenshot or invoice PDF, or
photographing a bill. A shop invoice PDF (Amazon, Blinkit, Zepto) is read from its own text, on the
phone, with every row listed and fees and non-food unticked. Pictures are read on the phone (Google
ML Kit) or, if you choose and add your own key, by Gemini.

Dishes and groceries show as picture cards with "ADD +" and "− +". Photos are free-licence ones
fetched from Wikimedia the first time and kept on the phone (hand-picked for the starting dishes, credits under Sync), or your own.

A recipe can hold a YouTube link and an Instagram reel link: paste them, or share the video to Rasoi
and pick the recipe. They sync to the other phone. Without a YouTube link, a button searches YouTube
for the dish. YouTube videos show their thumbnail before opening; Instagram gives apps no picture
without a Meta token (and no thumbnail through it since late 2025), so a reel shows your own
screenshot of it (add it in the popup, or share the screenshot to Rasoi), or the dish photo until then.
The screenshot is shrunk and synced to the other phone through your sheet.

## Install
Open this repository's **Releases** page on the phone and tap `rasoi.apk`. After that the app
shows **Update available** when there is a newer version.

## How an update reaches the phone
1. A push to `main` runs `.github/workflows/release.yml`: tests, build, sign, publish.
2. The release holds `rasoi.apk` and `version.json` (version number and SHA-256).
3. When opened, and every 5 minutes while open, the app reads `version.json` and compares version
   numbers. A newer one is offered in a popup: it downloads, checks the hash and hands the APK to
   Android, which also checks the signing key and asks you to confirm.

## Publishing from your own copy
Add a repository secret `KEYSTORE_BASE64` with your signing key, base64 encoded, and change the
certificate fingerprint in the workflow to match it.

See `DESIGN.md` for how the app is put together.

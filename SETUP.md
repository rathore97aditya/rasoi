# Rasoi: install and sync

## Install (both phones)
1. On the phone, open the repository's Releases page and tap `rasoi.apk`.
2. Allow installs from the browser when Android asks.
3. If Samsung blocks it: Settings > Security and privacy > Auto Blocker > off.

Later versions: an "Update available" popup appears. Tap Update. The first time, allow Rasoi to install
apps. Auto Blocker has to be off while you update.

The app works fully without sync.

## Sync (once, about 5 minutes, on a computer)
1. Create a blank Google Sheet in your Drive and name it `Rasoi sync`.
2. In the sheet: Extensions > Apps Script. Replace everything with `Code.gs`.
3. Change `'change-me'` to your own phrase of 12+ characters. Save.
4. Deploy > New deployment > type "Web app". Execute as: **Me**. Who has access: **Anyone**. Deploy.
5. Google asks you to authorise your own script. It warns that the app is unverified, because
   you wrote it and never submitted it to Google: Advanced > Go to project.
6. Copy the web app link (it ends in `/exec`).
7. On your phone: Sync tab, paste the link and your phrase, "Save and sync now".
8. Tap "Send setup code to the other phone". On the other phone, paste the code into the link box
   and tap "Save and sync now".

Anyone who has both the link and the phrase can read and change the grocery data, so keep them
between the two of you. Do not share the sheet itself: keep General access on **Restricted**.

If you edit the script later: Deploy > Manage deployments > edit > Version: New version.

## Reading bills with Gemini (optional)
1. On the phone: Sync tab > Add Gemini key > Get a free key. Create a key in Google AI Studio.
2. Copy it, come back to Rasoi, paste and save.
Each phone that uses Gemini needs a key typed in. It is not synced or backed up.

## When does it sync?
When you open the app, every 5 minutes while it is open, a few seconds after a change, and when
you tap the button.
There is no background sync, so open the app to pick up the other person's changes.

## Rasoi on a Wear OS watch
The watch app (`wear/`) is a window onto the phone app: it shows the meals and the shopping list
the phone sends it, and passes ticks back. It needs the updated phone app on the paired phone.
Get `rasoi-watch.apk` from the latest release on the phone, turn on wireless debugging on the
watch, and install the file with an app such as Wear Installer 2. After that it updates itself:
its first page offers a newer version when the watch app has changed, and the first time the watch
asks you to allow Rasoi under "Install unknown apps".

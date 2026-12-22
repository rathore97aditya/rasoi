# Rasoi 0.5: design note

## What is in it
- **Week:** breakfast, lunch, dinner for 7 days; several dishes per meal; eating out; fill from last week.
- **Recipes:** 15 vegetarian, egg-free starters (amounts are my estimates for 2; edit them).
- **Grocery:** built from the week's plan, scaled by servings, minus the pantry; tick, add by hand, share.
- **Pantry:** what is at home.
- **Cooked it (0.2):** one tap on a meal takes its ingredients out of stock; Undo puts them back.
- **Sync:** optional, through your own Google Sheet.

## Choices, and the Spring version of each
| Choice | Why | In Spring terms |
|---|---|---|
| Native Java, one library | Your language; only ML Kit, for reading pictures | Plain Java before starters |
| `core/` has no Android code | Tested on a normal JVM | Service layer without the web layer |
| One JSON file of records | Easy to sync and test; move to Room when it grows | A repository over one table |
| Id, `updatedAt`, delete flag | Two phones can edit offline and still agree | Versioned rows, soft delete |
| Last write wins, per record | Simple; two edits to one recipe keep the later one | No optimistic-lock error, just overwrite |

Learning thread for this version: follow one tick from `GroceryScreen` to `Store.setBought`,
`changed()`, `SyncClient.request` and `doPost` in `Code.gs`. It is a controller, service and
repository round trip with no framework doing it for you.

## How "Cooked it" works
It is a ledger, like a payment ledger and a balance. Cooking never overwrites a pantry amount.
It adds one record (`Cooking.cook`) listing what the meal used, and stock is computed on read:
the amount you last typed minus those entries (`Store.pantry`).

- Two phones cooking different meals offline both count. Overwriting amounts would lose one.
- Undo deletes the entry. The record id is `cooked:<meal>`, an idempotency key, so a meal is
  never taken off twice.
- Typing a new amount starts a fresh balance.
- A cooked meal leaves the grocery list, and ticks on what you bought for it still add up.
- If stock is in grams and the recipe says "1 onion" or "1 cup rice", it uses rough weights
  (`Estimates.java`) and says "about". Packets and bunches are left for you to check.
- The sheet's Pantry tab still shows the amounts as typed, so the script did not need to change.
  The cooked entries are in its `data` tab.

## How meal suggestions work (0.4)
`Suggester` is a scoring service over your own data. No AI, and nothing leaves the phone.

1. Candidates: your recipes marked for that meal, never sides, never egg or meat.
2. Score: how much is at home, plus how often you have it, minus how recently you had it, plus a
   little seeded randomness so **Shuffle** works.
3. Each pick is reserved: its ingredients come off a working copy of the pantry, so two meals do
   not count the same paneer.
4. A lunch or dinner with no grain of its own gets a side (rice with dal and beans, else roti).

Think of a rules engine that ranks candidates, then a preview before anything is saved. Better
suggestions come from more recipes: with 15, lunch and dinner repeat within a week.

## Adding what you bought (0.5)
Ways in: type, speak, share or pick screenshots and PDF invoices, photograph a bill. Each gives a
list you check before `Shopping.addToPantry` changes anything.

- **Invoice PDFs:** a shop's PDF holds its own text, so nothing is guessed from a picture.
  `PdfText` (PdfBox) gives each word with its position, and `Invoice` follows the item table: the
  Description and Qty headings give the columns, the serial numbers give the rows. The HSN tax code
  says whether a row is food. A PDF without such a table (a scan) is drawn as pictures with
  Android's own renderer and goes to a reader below.

- **Ports and adapters:** `PhoneReader` (ML Kit) and `GeminiClient` are two adapters that both
  produce a list of `Ingredient`. Everything after that is shared.
- **Names:** `Names` maps "aloo", "pyaz" or "Amul Toned Milk" to the names your recipes use.
- **Stock:** a purchase is a `bought` entry in the same ledger as `cooked`, so two phones adding
  shopping offline both count.
- **This phone:** pictures stay on the phone. It only finds groceries Rasoi knows by name. ML Kit
  sends Google usage and diagnostic figures, not the pictures.
- **Gemini:** needs your own free key, typed into the app (never committed or synced). The pictures
  go to Google, and on the free tier it may use them to improve its products. Requests are sent with
  `store: false`.

## Pictures (0.5.11, hand-picked dishes later)
`Photos` (plain Java, tested) decides what to ask for and reads the answer; `Images` caches.
The starting dishes each have one Wikimedia Commons file, chosen by looking at it. Other names use
the free-licence picture of their Wikipedia article. The phone fetches a 500 pixel wide copy and each
picture is credited. None are stored in this repository, so the download stays the same size and
new dishes get pictures too. Offline, or with fetching switched off, an emoji stands in (or the
picture the phone already had). Your own photo replaces the web one on that phone only.

## Week screen
Today is open, each meal split into main course and sides; the other days are one line each and open
on a tap. Curd, salad and fruit are side recipes, so they reach the grocery list like any dish.
A push to a `claude/screens-` branch runs the app on an emulator and takes pictures of it.

## Sync options
1. **Google Sheet + Apps Script (picked).** Free, no server, no Google Cloud project, and Claude can
   read the sheet with your Drive connection. Weak points: a shared phrase instead of sign-in, a few
   seconds per sync, no live updates.
2. **Sheets API with Google sign-in.** Proper accounts, but needs a Cloud project, consent screen
   and signing setup.
3. **Firebase.** Live sync and free for this size, but Claude cannot read it directly.

Claude reads the sheet's tabs (Week plan, Grocery, Pantry, Recipes). They are rebuilt on every
sync, so edits typed into them are lost. Having Claude suggest a week back into the app is a later step.

## Good next steps
1. Ticked groceries go into the pantry.
2. Reminders to soak rajma and chickpeas, a widget, nutrition.
3. Calories or protein per meal, reminders to soak rajma and chickpeas, a home-screen widget.

## Updates
GitHub Actions is the build server: push to `main`, and it tests, builds, signs and publishes a
release. The app is the consumer that polls `version.json` when opened and every 5 minutes while open,
the same timer that syncs with the sheet (like a `@Scheduled(fixedDelay)` that stops in the background). Think of
a CI pipeline publishing an artifact with a checksum, and a client that only moves forward.

## Building it yourself
- GitHub builds releases with Gradle. Android Studio can open the folder too.
- Linux: `./build.sh` (no update check in a hand build). Tests: compile `core/` and `test/` with
  `org.json` on the classpath, run `CoreTest`; start `node test/mock-server.js`, run `SyncTest`.
- Keep your signing key. An update signed with another key will not install over the app.
- Google plans to check developer identity for apps installed outside app stores, expanding
  worldwide in 2027. Revisit before then.

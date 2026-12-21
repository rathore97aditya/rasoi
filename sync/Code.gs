/**
 * Rasoi sync: a tiny REST endpoint on top of a Google Sheet.
 * In Spring terms: doPost is the controller, the "data" tab is the table.
 *
 * Setup: see SETUP.md. Change SECRET before you deploy.
 *
 * @OnlyCurrentDoc  (asks for access to this one sheet, not your whole Drive)
 */
const SECRET = 'change-me';

function doPost(e) {
  let body;
  try {
    body = JSON.parse(e.postData.contents);
  } catch (err) {
    return reply_({ ok: false, error: 'Bad request' });
  }
  if (SECRET === 'change-me' || SECRET.length < 12) {
    return reply_({ ok: false, error: 'Set SECRET (12+ characters) in the script, then deploy a new version' });
  }
  if (body.key !== SECRET) return reply_({ ok: false, error: 'Wrong key' });

  // Both phones may sync at once; take turns.
  const lock = LockService.getScriptLock();
  lock.waitLock(30000);
  try {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    const stored = readRecords_(ss);
    (body.records || []).forEach(function (r) {
      const mine = stored.get(r.id);
      // Last write wins; on a tie a delete beats an edit.
      if (!mine || r.updatedAt > mine.updatedAt
          || (r.updatedAt === mine.updatedAt && r.deleted && !mine.deleted)) {
        stored.set(r.id, r);
      }
    });
    const all = Array.from(stored.values());
    writeData_(ss, all);
    writeViews_(ss, all, body.grocery || []);
    return reply_({ ok: true, records: all });
  } finally {
    lock.releaseLock();
  }
}

function reply_(value) {
  return ContentService.createTextOutput(JSON.stringify(value))
    .setMimeType(ContentService.MimeType.JSON);
}

function readRecords_(ss) {
  const out = new Map();
  const sheet = ss.getSheetByName('data');
  if (!sheet || sheet.getLastRow() < 2) return out;
  sheet.getRange(2, 1, sheet.getLastRow() - 1, 1).getValues().forEach(function (row) {
    if (!row[0]) return;
    const r = JSON.parse(row[0]);
    out.set(r.id, r);
  });
  return out;
}

function writeData_(ss, all) {
  table_(ss, 'data', ['record (do not edit by hand)'], all.map(function (r) { return [JSON.stringify(r)]; }));
}

/** Human-readable tabs. These are rebuilt on every sync, so edits here are overwritten. */
function writeViews_(ss, all, grocery) {
  const live = function (type) { return all.filter(function (r) { return r.type === type && !r.deleted; }); };
  const recipes = new Map(live('recipe').map(function (r) { return [r.id, r.data]; }));
  const order = { B: 0, L: 1, D: 2 };
  const mealName = { B: 'Breakfast', L: 'Lunch', D: 'Dinner' };
  const amount = function (i) { return (i.qty > 0 ? i.qty + ' ' + (i.unit ? i.unit + ' ' : '') : '') + i.name; };

  const plan = live('plan').map(function (r) { return r.data; }).sort(function (a, b) {
    return a.date.localeCompare(b.date) || order[a.meal] - order[b.meal];
  }).map(function (p) {
    const recipe = recipes.get(p.recipeId);
    return [p.date, mealName[p.meal], recipe ? recipe.name : p.title, p.servings];
  }).filter(function (row) { return row[2]; });

  table_(ss, 'Week plan', ['Date', 'Meal', 'Dish', 'Servings'], plan);
  table_(ss, 'Grocery', ['Week of', 'Category', 'Item', 'Amount', 'Bought'], grocery);
  table_(ss, 'Pantry', ['Item'], live('pantry').map(function (r) { return [amount(r.data)]; }));
  table_(ss, 'Recipes', ['Name', 'Meals', 'Serves', 'Ingredients', 'Method'],
    Array.from(recipes.values()).map(function (d) {
      return [d.name, d.meals, d.servings, d.ingredients.map(amount).join('; '), d.method];
    }));
}

function table_(ss, name, header, rows) {
  const sheet = ss.getSheetByName(name) || ss.insertSheet(name);
  sheet.clearContents();
  const values = [header].concat(rows.map(function (row) { return row.map(safe_); }));
  sheet.getRange(1, 1, values.length, header.length).setNumberFormat('@').setValues(values);
}

/** Stops typed text such as "=HYPERLINK(...)" from running as a formula. */
function safe_(v) {
  if (v === undefined || v === null) return '';
  const s = String(v);
  return /^[=+\-@]/.test(s) ? "'" + s : s;
}

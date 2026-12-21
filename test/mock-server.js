// Runs the real sync/Code.gs against an in-memory spreadsheet, behind the same
// POST -> 302 -> GET shape that Apps Script web apps use.
const fs = require('fs'), http = require('http'), vm = require('vm'), path = require('path');
const sheets = {};
function sheet(name) {
  let rows = [];
  return {
    getLastRow: () => rows.length,
    clearContents: () => { rows = []; },
    getRange: (r, c, n, w) => {
      const range = {
        setNumberFormat: () => range,
        setValues: (v) => {
          if (v.length !== n || v.some(x => x.length !== w)) throw new Error('range size mismatch in ' + name);
          v.forEach(x => x.forEach(cell => { if (String(cell).length > 50000) throw new Error('cell too big'); }));
          rows = v.map(x => x.slice()); return range;
        },
        getValues: () => rows.slice(r - 1, r - 1 + n).map(x => x.slice(c - 1, c - 1 + w)),
      };
      return range;
    },
    dump: () => rows,
  };
}
const ss = { getSheetByName: n => sheets[n] || null, insertSheet: n => (sheets[n] = sheet(n)) };
const ctx = {
  SpreadsheetApp: { getActiveSpreadsheet: () => ss },
  LockService: { getScriptLock: () => ({ waitLock() {}, releaseLock() {} }) },
  ContentService: { MimeType: { JSON: 'json' }, createTextOutput: t => ({ setMimeType() { return this; }, text: t }) },
};
const code = fs.readFileSync(path.join(__dirname, '../sync/Code.gs'), 'utf8')
  .replace("const SECRET = 'change-me';", "const SECRET = '" + (process.env.SECRET || 'test-secret-123456') + "';");
vm.createContext(ctx);
vm.runInContext(code, ctx);
const results = [];
http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  if (url.pathname === '/dump') { res.end(JSON.stringify(Object.fromEntries(Object.entries(sheets).map(([k, v]) => [k, v.dump()])))); return; }
  if (req.method === 'POST') {
    const chunks = [];
    req.on('data', c => chunks.push(c));
    req.on('end', () => {
      try {
        const out = ctx.doPost({ postData: { contents: Buffer.concat(chunks).toString('utf8') } });
        results.push(out.text);
        res.writeHead(302, { Location: '/echo?i=' + (results.length - 1) }); res.end();
      } catch (e) { res.writeHead(500); res.end(String(e.stack)); }
    });
  } else {
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(results[Number(url.searchParams.get('i'))]);
  }
}).listen(Number(process.env.PORT || 8765), '127.0.0.1');

// Runs sheet-sync.gs against an in-memory fake of the Apps Script spreadsheet API.
// Usage: node app/src/test/js/sheet-sync.test.js
const fs = require('fs');
const vm = require('vm');
const assert = require('assert');
const path = require('path');

function makeSheet(rows, formulas) {
  // rows: 2D values; formulas: map "r,c" -> formula string (1-based)
  const cell = (r, c) => ({
    getFormula: () => formulas[r + ',' + c] || '',
    setValue: (v) => { while (rows.length < r) rows.push([]); rows[r - 1][c - 1] = v; delete formulas[r + ',' + c]; },
  });
  const sheet = {
    getLastColumn: () => rows[0].length,
    getLastRow: () => rows.length,
    getRange: (r, c, nr, nc) => {
      if (nr === undefined) return cell(r, c);
      return {
        getValues: () => rows.slice(r - 1, r - 1 + nr).map((row) => row.slice(c - 1, c - 1 + nc)),
        copyTo: (dest) => {
          // copy row r to dest row; formulas move along (relative refs not modelled)
          const target = dest._row;
          while (rows.length < target) rows.push([]);
          rows[target - 1] = rows[r - 1].slice();
          for (let k = c; k < c + nc; k++) if (formulas[r + ',' + k]) formulas[target + ',' + k] = formulas[r + ',' + k];
        },
        _row: r,
      };
    },
  };
  return sheet;
}

const header = ['date', 'degiro', 'stocks principal', 'profit %', 'coinbase'];
const rows = [header, [new Date(2026, 10, 21), 1, 10, 0.1, 100], ['23.11.2026', 2, 20, 0.2, 13000]];
// coinbase typed as a sum in the sheet: a formula in an input column.
const formulas = { '3,3': '=X3', '3,4': '=Y3', '3,5': '=11000+2000' };
const sheet = makeSheet(rows, formulas);
let locked = 0;
const ctx = {
  SpreadsheetApp: { getActive: () => ({ getSheetByName: (n) => (n === 'investingData' ? sheet : null), getSpreadsheetTimeZone: () => 'Europe/Prague' }) },
  LockService: { getScriptLock: () => ({ waitLock: () => locked++, releaseLock: () => locked-- }) },
  Utilities: { formatDate: (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}` },
  ContentService: { MimeType: { JSON: 'json' }, createTextOutput: (t) => ({ setMimeType: () => t }) },
};
vm.createContext(ctx);
const src = fs.readFileSync(path.join(__dirname, '../../main/assets/sheet-sync.gs'), 'utf8').replace('__SECRET__', 's3');
vm.runInContext(src, ctx);
const post = (body) => JSON.parse(ctx.doPost({ postData: { contents: JSON.stringify(body) } }));

assert.deepStrictEqual(post({ secret: 'nope', action: 'ping' }).ok, false);
assert.strictEqual(post({ secret: 's3', action: 'ping' }).rows, 2);

// Update existing text-dated row 23.11.2026: plain cells written, formula cells kept.
let r = post({ secret: 's3', action: 'upsert', rows: [{ date: '2026-11-23', values: { date: '2026-11-23', degiro: 5, 'stocks principal': 99, 'profit %': 0.5 } }] });
assert.ok(r.ok, JSON.stringify(r));
assert.deepStrictEqual(r.results[0], { date: '2026-11-23', row: 3, updated: true });
assert.strictEqual(rows[2][1], 5);
assert.strictEqual(formulas['3,3'], '=X3');

// Update the real-Date row too.
r = post({ secret: 's3', action: 'upsert', rows: [{ date: '2026-11-21', values: { date: '2026-11-21', degiro: 7 } }] });
assert.deepStrictEqual(r.results[0].row, 2);
assert.strictEqual(rows[1][1], 7);

// Append a new day: previous row copied (formulas continue), inputs written.
r = post({ secret: 's3', action: 'upsert', rows: [{ date: '2026-11-24', values: { date: '2026-11-24', degiro: 9, 'stocks principal': 1, 'profit %': 0.3, coinbase: 14500 } }] });
assert.deepStrictEqual(r.results[0], { date: '2026-11-24', row: 4, updated: false });
assert.strictEqual(rows[3][1], 9);
// The copied coinbase formula from the row above is replaced by the app's value.
assert.strictEqual(rows[3][4], 14500);
assert.strictEqual(formulas['4,5'], undefined);
assert.ok(rows[3][0] instanceof Date || Object.prototype.toString.call(rows[3][0]) === '[object Date]');
assert.strictEqual(formulas['4,3'], '=X3');
assert.strictEqual(locked, 0);

// Wrong tab name is reported.
assert.match(post({ secret: 's3', action: 'ping', sheet: 'nope' }).error, /No tab/);
console.log('sheet-sync.gs: all checks passed');

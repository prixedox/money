/**
 * Money app -> Google Sheet writer.
 * Paste into the sheet via Extensions > Apps Script, then Deploy > New deployment > Web app,
 * "Execute as: Me", "Who has access: Anyone". Copy the web app URL into the Money app.
 * The secret below is checked on every request; keep the URL and secret private.
 */
const SECRET = '__SECRET__';
const DEFAULT_SHEET = 'investingData';
// Values typed in the app. Written even over a formula: a copied "=11000+2000" must not freeze last time's value.
const INPUTS = ['degiro', 'coinbase', 't212 czk', 'exchange rate', 't212 principal', 'degiro principal', 'crypto principal'];

function doPost(e) {
  try {
    return json(handle(JSON.parse(e.postData.contents)));
  } catch (err) {
    return json({ ok: false, error: String(err) });
  }
}

function handle(body) {
  if (body.secret !== SECRET) return { ok: false, error: 'Wrong secret - copy the setup script from the app again.' };
  const sheetName = body.sheet || DEFAULT_SHEET;
  const sh = SpreadsheetApp.getActive().getSheetByName(sheetName);
  if (!sh) return { ok: false, error: 'No tab named "' + sheetName + '" in this spreadsheet.' };
  const width = sh.getLastColumn();
  const header = sh.getRange(1, 1, 1, width).getValues()[0].map(function (h) { return String(h).trim().toLowerCase(); });
  if (header[0] !== 'date') return { ok: false, error: 'First column of "' + sheetName + '" must be "date".' };
  if (body.action === 'ping') return { ok: true, rows: sh.getLastRow() - 1, headers: header };

  const tz = SpreadsheetApp.getActive().getSpreadsheetTimeZone();
  const lock = LockService.getScriptLock();
  lock.waitLock(20000);
  try {
    const last = sh.getLastRow();
    const keys = last >= 2 ? sh.getRange(2, 1, last - 1, 1).getValues().map(function (r) { return dateKey(r[0], tz); }) : [];
    const results = [];
    body.rows.forEach(function (row) {
      const idx = keys.indexOf(row.date);
      var r;
      if (idx >= 0) {
        r = idx + 2;
      } else {
        r = sh.getLastRow() + 1;
        // Copy the previous row so formulas and number formats continue down the sheet.
        if (r > 2) sh.getRange(r - 1, 1, 1, width).copyTo(sh.getRange(r, 1, 1, width));
        keys.push(row.date);
      }
      header.forEach(function (h, c) {
        if (!(h in row.values)) return;
        const cell = sh.getRange(r, c + 1);
        if (h === 'date') cell.setValue(isoToDate(row.date));
        else if (INPUTS.indexOf(h) >= 0 || !cell.getFormula()) cell.setValue(row.values[h]);
      });
      results.push({ date: row.date, row: r, updated: idx >= 0 });
    });
    return { ok: true, results: results };
  } finally {
    lock.releaseLock();
  }
}

/** Sheet dates may be real dates or "dd.MM.yyyy" text; both become "yyyy-MM-dd". */
function dateKey(v, tz) {
  if (Object.prototype.toString.call(v) === '[object Date]') return Utilities.formatDate(v, tz, 'yyyy-MM-dd');
  const m = String(v).trim().match(/^(\d{1,2})\.(\d{1,2})\.(\d{4})$/);
  if (!m) return String(v);
  return m[3] + '-' + ('0' + m[2]).slice(-2) + '-' + ('0' + m[1]).slice(-2);
}

function isoToDate(iso) {
  const p = iso.split('-');
  return new Date(Number(p[0]), Number(p[1]) - 1, Number(p[2]));
}

function json(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

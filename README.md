# Money

Personal Android expense + investing tracker, replacing Realbyte Money Manager and the "investing"
Google Sheet. Kotlin + Jetpack Compose + Room, no backend.

## Build

```sh
export JAVA_HOME=~/opt/jdk-17.0.21.1+2 ANDROID_HOME=~/Android/Sdk
./gradlew testDebugUnitTest assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

Signed with `~/.android/debug.keystore`, same as the workout app. Losing it means uninstall + reinstall,
which wipes the data - export a backup first.

## Data and imports

- Amounts are stored in hellers (`Long`); investing snapshots in `Double`, as the sheet had them.
- Money Manager: its "Export to Excel" `.xlsx` (or CSV) is read by header names - see `MoneyManagerImport.kt`.
  Import replaces accounts, categories and transactions; starting balances of accounts are not in the export.
- Investing: `parseInvestingCsv` reads the sheet's `investingData` tab (first tab) via the CSV export link.
  Derived columns are recomputed by `Snapshot.stats()`, which matches the sheet's formulas (see tests).
- Room schema history in `app/schemas/` - bump the version and add a migration on any entity change.

## Connectors

- ČNB daily EUR/CZK rate: public text file, no key.
- Trading 212: `GET /api/v0/equity/account/summary`, HTTP Basic with API key + secret; uses `totalValue`.
- Coinbase: Advanced Trade `GET /api/v3/brokerage/accounts` with a CDP ES256 JWT; balances valued with the
  public `v2/exchange-rates?currency=EUR` table.
- Degiro: no official API; stays manual.

## Google Sheet sync

Snapshots are written back to the investing sheet through a Google Apps Script web app
(`app/src/main/assets/sheet-sync.gs`). The app copies the script with a per-install secret embedded; the user
pastes it into the sheet (Extensions → Apps Script) and deploys it as a web app (execute as me, access anyone).
Rows are matched by date: existing days are updated, new days are appended with the previous row's formulas copied
down; cells that hold formulas are never overwritten. `Snapshot.synced` tracks what still needs pushing.

Test the script against a fake sheet: `node app/src/test/js/sheet-sync.test.js`.

Keys are AES-GCM encrypted with a key held in the Android Keystore (`SecretStore`) and are not in backups.

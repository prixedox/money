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

Keys are AES-GCM encrypted with a key held in the Android Keystore (`SecretStore`) and are not in backups.

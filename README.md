# TM Stock Manager — Android app

Offline-first Android stock manager for a general shop or supermarket.

## Features
- Product inventory with SKU, quantity, buying/selling prices and low-stock threshold
- Add, edit and delete products (products with transaction history are protected from deletion)
- Case-insensitive duplicate-SKU validation
- Opening stock quantities
- Sales recording with insufficient-stock protection
- Purchase recording and weighted-average buying cost
- Dashboard with stock value, sales and estimated gross profit
- Low-stock alerts and recent activity
- All-time summary report
- Database backup and restore using Android's document picker
- Local SQLite storage; no account or internet connection required
- Edge-to-edge system-bar inset handling for modern Android versions

## Requirements
- Android Studio (current stable version)
- JDK 17
- Android SDK Platform 35

## Open and run
1. Extract this ZIP.
2. In Android Studio choose **Open** and select the `TMStockManager` folder.
3. Allow Gradle sync to complete (internet is needed for the first dependency download).
4. Connect an Android phone with USB debugging enabled, or create an emulator.
5. Press **Run**.

## Build an installable APK with GitHub Actions
1. Create a GitHub repository and upload the contents of this project to its `main` branch.
2. Open the repository's **Actions** tab and select **Build Android APK**.
3. Choose **Run workflow** or push a commit to `main`.
4. When the workflow finishes successfully, download the `TM-Stock-Manager-debug-APK` artifact.
5. Extract the artifact ZIP; it contains `app-debug.apk`.
6. Transfer the APK to your Android phone and install it. Android may ask you to allow installation from that source.

The workflow installs Gradle 8.9 and builds the debug APK. This source archive does not bundle the binary Gradle Wrapper JAR; Android Studio can still import the project, and the CI workflow uses the pinned Gradle version directly.

## Important data notes
- Product and transaction data is stored locally on the phone. It is not synchronized between devices.
- Use **Reports → Back Up Database** regularly and store the backup somewhere safe.
- Restoring a backup replaces the current local database. Export a fresh backup first if you may need the current data.
- Gross profit is an estimate based on the weighted-average recorded cost at the time of sale. It excludes operating expenses, taxes and other overheads.
- Test with sample products and transactions before relying on the app for business accounts.
- A signed release APK suitable for wider distribution should be configured separately with a private signing key.

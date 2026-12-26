# SellReady

SellReady is a free, ad-free, offline-first Android catalog and listing-preparation app from Your Nerds, LLC (IslandLinks Peer). Catalog products once, capture photos and barcodes, track stock and sale history, estimate net proceeds and profit, and prepare editable listings to share manually. Import and export portable JSON, CSV and ZIP records. No account, network permission or automatic marketplace posting is required.

Supported languages: English, Spanish, French, Haitian Creole, Brazilian Portuguese, Simplified Chinese and Arabic. The in-app language selector is independent of the listing language.

## Build

Android Studio with AGP 8.13 support, JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Build from a reviewed clone with the pinned Gradle wrapper and strict dependency verification:

```sh
./gradlew --no-daemon --dependency-verification strict :app:assembleRelease :app:lintDebug :app:testDebugUnitTest :core-domain:test :core-database:testDebugUnitTest
```

The release APK is unsigned. See [build and device verification](docs/release.md), [data portability](docs/catalog-portability.md) and [privacy policy](docs/privacy.md). Back up your catalog before changing signing keys or uninstalling.

## Status and security

This source-only publication is a release candidate, not a signed production release or an approved F-Droid listing. The reviewed build passed 45 tests, byte-for-byte independent rebuild and F-Droid preflight. The raw dependency scan remains open: 18 build/test/metadata advisory-coordinate matches, including two critical in a detached Android Gradle annotation tool; no affected implementations were identified in the APK inspection. See the [advisory inventory](docs/audit/toolchain-advisories.md). The remaining build-tool risk must be assessed before production distribution and the upstream fixes will be tracked. Do not use live inventory on disposable debug builds.

## License and support

Apache-2.0: [LICENSE](LICENSE), [NOTICE](NOTICE) and third-party notices in `app/src/main/assets/`. Contact: kenyahhtah@gmail.com. [Privacy policy](docs/privacy.md).

# Gradle modules and dependency flow

| Module | Boundary | Direct project dependencies |
| --- | --- | --- |
| app | Compose UI, navigation, persistence and platform integration at the composition root | core-domain, core-database, core-i18n, adapter-export |
| core-domain | Kotlin/JVM values and rules for catalog, money, estimates, ledgers and approval | none |
| core-database | Room/SQLite entities, constraints, migrations and repository implementations | core-domain |
| core-i18n | Android string resources, locale selection and display formatting | none |
| adapter-export | Portable JSON, ZIP, CSV, media validation and draft template mapping | core-domain |
| adapter-ebay (reserved) | M3 remote adapter behind an app-owned integration boundary | core-domain, only after separate approval |

Dependencies point inward toward core-domain. Neither the domain nor export adapter references Room or the UI. The app maps Android document URIs and staged files to export interfaces. Keep adapter-ebay out of settings.gradle and the F-Droid dependency graph until M3. Future provider DTOs stay in the adapter. Exclude network permission from the offline MVP.

Proposed M0 baseline: OpenJDK 17 (CI image pinned by digest and JDK patch recorded), Gradle 8.11.1 with distribution SHA-256, AGP 8.9.2, Kotlin 2.1.21 with Compose Compiler plugin 2.1.21, Compose BOM 2025.05.01, Room 2.7.2, KSP 2.1.21-2.0.1, compile/target SDK 35, minimum SDK 26. Verify resolution and compatibility at M0 before freezing the lockfiles and Android build-tools revision. Recheck target SDK policy at M2.

M0 records the Android SDK, Gradle wrapper provenance and checksum, exact CI tool versions and immutable Actions references. Pin plugin and transitive versions, commit verification metadata and lockfiles, constrain repositories to declared sources, and reject dynamic versions and unexplained binary files. Export Room schema snapshots and test migrations. Gradle builds from an approved checkout on a clean runner. F-Droid builds from a reviewed public tag using its build recipe and policy-compliant inputs.

Use app-private file storage for original local photos, explicit user actions for file export/import, and the Android Storage Access Framework for selected destinations. M1 evaluates the system camera and photo picker paths with privacy and permission checks. Do not require a proprietary picker or camera SDK.

## MVP listing templates

Kotlin, Jetpack Compose and Room/SQLite run on native Android. Include versioned offline text templates for `en`, `es`, `fr`, `ht` and `pt-BR`. Apply a selected locale template to saved fields such as name, condition and notes. Label untranslated source fields and omitted values. Sellers can edit the resulting title and description before saving a listing draft. Preserve edits on regeneration unless the seller explicitly chooses to replace them. Generating a draft does not mutate catalog text or the stock ledger.

The app works without a hosted backend, account, proprietary SDK or network permission. Keep future provider boundaries behind adapter interfaces. The MVP includes eBay draft files for manual publishing in Seller Hub. Network publishing and merchant authentication remain M3 decisions.

## M0 implementation

The five approved modules are in Settings. `core-database` resolves Room runtime for dependency review and contains no entities, migrations or compiled schema. KSP is reserved in the version catalog. `core-i18n` contains the five starter resource sets. `core-domain` and `adapter-export` are Kotlin/JVM module boundaries. The prototype app ID is `com.yournerds.sellready` and is subject to owner confirmation before first public release. M0 does not alter the approved catalog contract.

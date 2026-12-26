# SellReady 1.0.0 · release candidate

Version code 4, existing ID `com.yournerds.sellready`, Android 8.0 or newer. Free, offline and ad-free. Source publication does not authorize production signing or binary distribution. The repository contains no production signing configuration.

## Pixel verification and screenshot checklist

1. Use a debug APK built from a reviewed source revision. Verify the APK hash and signature, then install it on a disposable test device.

   ```sh
   sha256sum -c SHA256SUMS
   apksigner verify --print-certs SellReady-1.0.0-debug.apk
   adb devices
   adb install -r SellReady-1.0.0-debug.apk
   ```

   Compare the certificate with debug-signature.txt. A disposable CI certificate can differ from a previous install. If Android rejects the update, preserve the existing installation and use a spare device or emulator. Never uninstall a live inventory to run this test. Use synthetic data in airplane mode.
2. Inspect launcher masks and themed icons. Open Settings, select العربية, force stop and relaunch. Verify RTL start alignment, dialogs, scroll order and the persisted language. Repeat in English, Spanish, French, Haitian Creole, Brazilian Portuguese, Simplified Chinese and system default. Currency must stay unchanged.
3. Add SKU AB-12, quantity 3, USD cost 8.00 and price 25.00. Try Arabic digits ٢٥٫٠٠ and a mixed Arabic and Latin name. Check decimal and minus signs, barcode, date and reference order. Record one sale for 25 with fees 2 and shipping 5. Expect stock 2, net 18 and profit 10. Check a refund and separate return.
4. Photograph a synthetic object and import a rotated test image with synthetic GPS. Check orientation, resolution and order. Generate an Arabic draft while the UI is English and the reverse. Check unchanged seller text. Save an edit, reopen, cancel regeneration and confirm it remains. Inspect copied text and shared JPEGs with a local metadata viewer. Check for absent EXIF/GPS and private data.
5. Restore a legacy v1 sample and a seven-language full ZIP into an empty profile. Compare stock, sales, prices, photos and edits. Preview a repeat import and a corrupt file. Verify no duplicate movement or partial write. Confirm only the explicit private backup contains originals.
6. Capture clean portrait PNGs in each supported language for catalog, item pricing, draft preview, sales history and backup choices. Include RTL, light/dark and enlarged text checks. Keep consistent device dimensions, hide notifications, inspect status bar and backgrounds, and exclude real data, faces, account identifiers and third-party branding. Review line wrapping and contrast before selecting screenshots. Store reviewed images under each locale’s images/phoneScreenshots directory.

## Distribution gates

* Owner approval is required for the copyright holder and artwork rights, permanence of the application ID, version sequence, identity, support and privacy contacts. Review [policy](privacy.md), localized copy in fastlane/metadata/android and actual data practices with native speakers. Verify each store’s accepted locale identifiers, target SDK, 16 KB page support, content rating, disclosures, screenshot and testing requirements at submission time. Record actual Pixel and upgrade tests.
* The [F-Droid recipe](../fdroid/com.yournerds.sellready.yml) is intentionally disabled. Its YAML was parsed locally. Supply accessible corresponding source under an approved license and pin the reviewed commit. Check the [inclusion policy](https://f-droid.org/en/docs/Inclusion_Policy/) and [metadata reference](https://f-droid.org/en/docs/Build_Metadata_Reference/). In an isolated fdroiddata checkout remove both disable flags only for review, run fdroid lint, fdroid scanner and fdroid build with JDK 17 and SDK 35. Resolve scanner findings, wrapper differences and license questions before any submission. F-Droid preflight and independent candidate rebuild passed; repeat on the exact public revision and submission environment.
* Review the [dependency and security findings](audit/README.md). Keep raw OSV findings visible and review them separately from passing functional checks. Preserve reports, hashes, tag, source, build environment, SBOM, notices and approvals outside expiring CI storage.

## Owner-controlled signing and future distribution

Choose a signing and update policy before first distribution. Different certificates for the same package can prevent cross-store updates. Decide between F-Droid signing, verified reproducible developer signatures and separate application IDs. For Play, review Play App Signing custody and distinguish the upload credential from the app signing certificate. Verify the owner’s existing certificate fingerprint and protected recovery arrangements. Keep private credentials, passwords and backups out of source, CI and chat.

After a separate release authorization, the owner verifies the exact tag and unsigned SHA-256 on an isolated signing workstation. Check zipalign before signing. Use the owner’s protected signer with apksigner for APKs, verify with apksigner verify --verbose --print-certs and compare the fingerprint with the trusted record. Never modify the signed file. For a bundle, independently build and validate the release AAB and use the approved upload signer and bundle verification flow. APK reproducibility evidence covers APKs only.

Record final digests and public certificate fingerprints. Test upgrades, backup restoration and rollback recovery with the correct signing lineage. Prepare a private test track only after owner authorization, complete platform review, and require a separate go-ahead before rollout. Keep a higher-version corrective build plan. This source publication performs none of the signing or submission steps.

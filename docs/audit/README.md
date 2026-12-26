# Release evidence and limits

## Unsigned APK


The release build disables checkout-specific VCS embedding and [encrypted dependency metadata](https://developer.android.com/build/dependencies#dependency-info). Commit identity and dependencies travel separately with the verification report. This forgoes Play’s embedded dependency reporting. CI uses explicit Bash pipefail, strict Gradle verification, no build cache, separate clean directories and an offline repeat using the same dependency cache. The comparison requires identical whole APK bytes without repacking or removing entries after assembly.

Reproduce with `./gradlew --no-daemon --no-build-cache --dependency-verification strict :app:assembleRelease` on independent clean checkouts. The reviewed unsigned build hash was b9e5ae396e311d3cc8c474990c7444dcff6c6f7311b030bd2f3b82d839c92c1a; the F-Droid production builder and signed output still require verification.

## Dependencies

[Inventory](dependencies.tsv) covers the locked and verified coordinates across module locks and Gradle verification metadata. The [CycloneDX 1.5 SBOM](sbom.cdx.json) covers 92 release coordinates plus six debug-only ones, including platforms, and a separate Unicode CLDR data component. Local schema validation passed using the CycloneDX 1.5 and matching SPDX schemas. This is a flat component inventory. CI compares resolved runtime coordinates with locks and checks the packaged notices.

All 98 runtime declarations resolve to Apache 2.0. The review compared SHA-256 for 92 runtime archives against Gradle verification metadata and inspected license and notice filenames including nested JARs. Six coordinates have no corresponding runtime archive in that evidence set. The one distinct embedded license text and its origins ship in assets/THIRD_PARTY_NOTICES.txt. Recreate with `python3 ci/licenses.py /path/to/empty-cache --fetch` using public Maven repositories and review the diff. Omit --fetch for a cached review. POM hashes record observations where Gradle has no pin.

Five build/test components in com.google.testing.platform declare Android SDK terms. Five metadata-only parents lack declarations (net.java jvnet-parent 1 and 3, org.sonatype.oss oss-parent 4, 7 and 9). The remaining build declarations include copyleft, dual and permissive licenses. Review these, SDK and wrapper terms, bundled code, transitive attribution and currency data rights with the owner before distribution. Filename inspection and publisher declarations cannot establish legal clearance or absence of vulnerabilities.

## Security and privacy

* CI audits both APK permission lists against the application’s own signature receiver permission. The launcher is public. The unexported grant provider covers only camera and listing cache folders. No database, originals or private export directory is exposed. Check library manifest changes on upgrades.
* Run `python3 ci/check-release.py --history` on a full clone for common key paths, private key headers, token and password patterns. Current tracked files are checked in CI. No matches during local review. This cannot exclude unrecognized formats, secrets in compressed binaries, inaccessible refs or server-side settings.
* ZIP import accepts a bounded single-disk archive, 3–1000 allowlisted regular entries, 100 MiB input, 250 MiB expanded, per-role limits and maximum 100-fold expansion. Local and central headers, CRCs, streamed sizes, manifest hashes and relationships are checked. Random staging filenames avoid sender paths. Review conflicts before committing. Checksums cannot authenticate the sender. Prefer trusted backups. Malformed-image fuzzing and an independent penetration test remain open.
* Spreadsheet guards now account for invisible directional characters. Direct image shares, listing ZIPs and backup listing copies require the same digest and JPEG marker checks. EXIF/XMP, comments and trailing bytes fail closed. ICC color profiles are permitted. This is no defense against hidden content within pixels or arbitrary profile data. Review seller notes, visible content and destinations. See the [privacy policy](../privacy.md) for original files, private records and retention.

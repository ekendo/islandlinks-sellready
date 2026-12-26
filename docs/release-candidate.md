# SellReady source release candidate 1.0.0

Version code 4; application ID `com.yournerds.sellready`. Copyright and original artwork: Your Nerds, LLC; Apache-2.0. See [NOTICE](../NOTICE), [currency data](currency-data.md), [dependency inventory](audit/README.md) and [privacy policy](privacy.md).

The candidate is free, ad-free and offline-first. Public source availability is not approval of a signed production binary or store listing. 45 tests, strict dependency verification, independent reproducible builds and F-Droid lint/scanner/test build passed on the reviewed application code. The unsigned APK digest was `b9e5ae396e311d3cc8c474990c7444dcff6c6f7311b030bd2f3b82d839c92c1a`. Verify the published revision independently before distributing an APK.

The build-tool vulnerability report remains open (18 advisory-coordinate matches, including two critical in Bouncy Castle 1.79 on AGP's detached annotation configuration). No matches in APK Maven runtime classpaths; DEX and native inspection found no affected implementations, although this cannot exclude all relocated or statically incorporated code. See [advisory review](audit/toolchain-advisories.md). Use reviewed, checksum-verified inputs on isolated build runners with no signing credentials. Track compatible stable upstream fixes and repeat the checks. Do not interpret a source publication as risk acceptance for all external environments.

Production distribution requires final device tests, signing decision, and store review. Keep F-Droid review recipe disabled until the exact public source commit has been validated. Full exports are unencrypted; use a protected destination and verify restore before switching signing lineage. See [release checklist](release.md).

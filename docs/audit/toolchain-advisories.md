# OSV release review

The pre-remediation scan matched 66 advisory-coordinate pairs, including
five critical. The isolated Bouncy Castle 1.85 upgrade for Robolectric
removed six matches, including two critical. The stable toolchain is
Gradle 8.13, AGP 8.13.2, Kotlin and Compose compiler 2.4.20, and KSP 2.3.15.
The first stable toolchain trial introduced another vulnerable Netty
version. Aligning Netty 4.1.137.Final for the Gradle plugin and AGP
device tooling removed those affected versions from the resolved graphs.
The plugin classpath uses Bouncy Castle 1.85. AGP's detached annotation
configuration still uses version 1.79 and requires its existing verification
pins. No app runtime configurations are forced to use these tooling libraries.

The previous AGP retention configuration was absent from the upgraded
dependency reports. Its obsolete lock records and superseded Netty
verification records were removed. CI asserts that the retired configuration
has not returned and resolves the current tool graphs under strict verification.
APK runtime remains separate and includes no affected coordinate in the staged
scan. No findings are suppressed.

## Remaining findings

This inventory is a snapshot. Review the current OSV artifact for newly
published or reclassified findings. A resolved classpath shows presence,
while runtime execution depends on the owning build task and its input.
The fixed versions below are OSV's upstream candidates. None of the
remaining coordinates has a compatible replacement verified for this
candidate.

| Advisory | Coordinate | Severity | Upstream fix | Exposure and residual disposition |
|---|---|---|---|---|
| [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) | `com.google.guava:guava:32.0.1-jre` | HIGH | 33.7.2-android | Build, annotation processing or local tests only. Pinned upstream Guava fixes use a different version/variant and were not validated with this toolchain. |
| [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) | `com.google.guava:guava:33.2.1-jre` | HIGH | 33.7.2-android | Build, annotation processing or local tests only. Pinned upstream Guava fixes use a different version/variant and were not validated with this toolchain. |
| [GHSA-xxph-c9ww-hj94](https://osv.dev/vulnerability/GHSA-xxph-c9ww-hj94) | `com.google.guava:guava:33.3.1-jre` | HIGH | 33.7.2-android | Build, annotation processing or local tests only. Pinned upstream Guava fixes use a different version/variant and were not validated with this toolchain. |
| [GHSA-735f-pc8j-v9w8](https://osv.dev/vulnerability/GHSA-735f-pc8j-v9w8) | `com.google.protobuf:protobuf-java:3.22.3` | HIGH | 3.25.5, 4.27.5, 4.28.2 | Verification inventory only in the reviewed graphs. A complete owner graph for every detached tool configuration was not established. |
| [GHSA-735f-pc8j-v9w8](https://osv.dev/vulnerability/GHSA-735f-pc8j-v9w8) | `com.google.protobuf:protobuf-java:3.24.4` | HIGH | 3.25.5, 4.27.5, 4.28.2 | AGP and local device-test tooling use this version. Confirm compatibility with generated schemas and the AGP protocol stack before overriding. |
| [GHSA-735f-pc8j-v9w8](https://osv.dev/vulnerability/GHSA-735f-pc8j-v9w8) | `com.google.protobuf:protobuf-kotlin:3.24.4` | HIGH | 3.25.5, 4.27.5, 4.28.2 | AGP and local device-test tooling use this version. Confirm compatibility with generated schemas and the AGP protocol stack before overriding. |
| [GHSA-4265-ccf5-phj5](https://osv.dev/vulnerability/GHSA-4265-ccf5-phj5) | `org.apache.commons:commons-compress:1.21` | MODERATE | 1.26.0 | Gradle plugin archive handling only. Builds use trusted checkouts and verified artifacts. The app uses separate ZIP import code. |
| [GHSA-4g9r-vxhx-9pgx](https://osv.dev/vulnerability/GHSA-4g9r-vxhx-9pgx) | `org.apache.commons:commons-compress:1.21` | MODERATE | 1.26.0 | Gradle plugin archive handling only. Builds use trusted checkouts and verified artifacts. The app uses separate ZIP import code. |
| [GHSA-7r82-7xv7-xcpj](https://osv.dev/vulnerability/GHSA-7r82-7xv7-xcpj) | `org.apache.httpcomponents:httpclient:4.5.6` | MODERATE | 4.5.13, 5.0.3 | Verification inventory only in the reviewed graphs. A complete owner graph for every detached tool configuration was not established. |
| [GHSA-3677-xxcr-wjqv](https://osv.dev/vulnerability/GHSA-3677-xxcr-wjqv) | `org.bitbucket.b_c:jose4j:0.9.5` | HIGH | 0.9.6 | Gradle plugin token tooling only. CI uses no production signing credentials and the app has no token input. |
| [GHSA-wg6q-6289-32hp](https://osv.dev/vulnerability/GHSA-wg6q-6289-32hp) | `org.bouncycastle:bcpkix-jdk18on:1.79` | MODERATE | 1.84 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-574f-3g2m-x479](https://osv.dev/vulnerability/GHSA-574f-3g2m-x479) | `org.bouncycastle:bcprov-jdk18on:1.79` | CRITICAL | 1.80.2, 1.81.1, 1.84 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-9pwp-9qqc-pr26](https://osv.dev/vulnerability/GHSA-9pwp-9qqc-pr26) | `org.bouncycastle:bcprov-jdk18on:1.79` | CRITICAL | 1.85 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-c3fc-8qff-9hwx](https://osv.dev/vulnerability/GHSA-c3fc-8qff-9hwx) | `org.bouncycastle:bcprov-jdk18on:1.79` | MODERATE | 1.80.2, 1.81.1, 1.84 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-cggx-vw4r-j93f](https://osv.dev/vulnerability/GHSA-cggx-vw4r-j93f) | `org.bouncycastle:bcprov-jdk18on:1.79` | HIGH | 1.85 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-p93r-85wp-75v3](https://osv.dev/vulnerability/GHSA-p93r-85wp-75v3) | `org.bouncycastle:bcprov-jdk18on:1.79` | HIGH | 1.80.2, 1.84 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-qp49-qgx5-5m26](https://osv.dev/vulnerability/GHSA-qp49-qgx5-5m26) | `org.bouncycastle:bcprov-jdk18on:1.79` | HIGH | 1.85 | AGP resolves the old provider in its detached annotation-tool configuration despite the patched plugin classpath. Retain strict verification. A supported upstream tooling upgrade or an annotation-tool fix is still needed. |
| [GHSA-2363-cqg2-863c](https://osv.dev/vulnerability/GHSA-2363-cqg2-863c) | `org.jdom:jdom2:2.0.6` | HIGH | 2.0.6.1 | Gradle plugin XML tooling only. CI builds reviewed source with verified Maven inputs. A compatible plugin-side patch still needs testing. |

## Redistribution review

The sanitized source contains the verified Apache-licensed Gradle wrapper
JAR and original artwork. It does not bundle Maven artifacts or Android SDK
packages. Runtime license inventory, third-party notices and the CycloneDX
SBOM were regenerated. Apache-2.0 and the Unicode CLDR 48 license remain
packaged. Build-tool metadata and Android SDK terms still require separate
consideration for public distribution and F-Droid review.

## Supported annotation-tool upgrade gate

Consider newer stable Android tooling only after its official SDK Common POM
selects a Bouncy Castle release that covers both remaining critical findings.
Google documents a newer lint version setting for lint analysis. That alone
does not prove which dependencies the library annotation extraction task uses.
The release gate records the current Google Maven dependency edges and the
artifact metadata hashes. Review the resolved annotation extraction configuration
and rerun assembly, lint, tests, F-Droid and independent reproduction before
accepting a tool change. An experimental or preview toolchain is not accepted
as a fix for this release candidate. Do not remove provider verification pins
while the annotation extraction task resolves those coordinates.

# Currency data

The offline currency table includes 165 ISO identifiers and minor-unit counts
that SellReady has previously supported. The identifiers and numeric scales are
compatibility values for existing database records and portable catalog v1
files. No currency conversion, data migration or scale change is performed.

English fallback labels come from [Unicode CLDR 48 en.xml](https://github.com/unicode-org/cldr/blob/acd6d88ae493633240e19a87a721076a8a75c310/common/main/en.xml).
CLDR is distributed under the [Unicode License v3](https://github.com/unicode-org/cldr/blob/acd6d88ae493633240e19a87a721076a8a75c310/LICENSE).
A verbatim license copy is packaged in [UNICODE-LICENSE.txt](../app/src/main/assets/UNICODE-LICENSE.txt).
The application still uses Android's localized name when recognized. XAD uses
its code as a fallback because there is no English CLDR 48 label.

CLDR's display formatting defaults are separate from the stored scale.
For example, CLDR defaults IQD to zero fractional digits, while historical
SellReady records use three. These codes intentionally retain their previous
scale despite differing CLDR defaults: AFN, ALL, COP, HUF, IDR, IQD, IRR, KPW, LAK, LBP, MGA, MMK, PKR, RSD, SOS, SYP, YER.
Before updating this table, compare persisted codes and scales against the
compatibility fixture. Keep legacy codes readable and derive new fallback
labels from a pinned openly licensed upstream revision.

Regenerate labels with `python3 ci/generate-currency-table.py /path/to/CLDR/common/main/en.xml`.
The generator verifies the upstream Git blob and uses the compatibility fixture for scales.

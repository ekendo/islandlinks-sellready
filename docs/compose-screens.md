# Compose screen map

| Screen | Actions | Offline, empty and error states |
| --- | --- | --- |
| Catalog | Search, filter, view counts, open an item, add item | Offline is normal. Empty state offers Add item. Load error shows local retry without erasing drafts. |
| Item editor and photos | Edit SKU and fields, add system-camera capture or local media, order and preview photos, view ledger | Show missing camera or unavailable file picker and permit typed records. Report decode, duplicate and storage failures and retain the editor. |
| Pricing | Enter currency, fee assumptions, shipping and cost; show estimated net and separate actual settlement | No automatic fee lookup. Empty assumptions are explicit. Unsupported currency or overflow prevents a misleading calculation. |
| Multilingual preview | Choose locale and site, review title, description and media, save new draft from saved content | Flag missing translation and unsupported locale/site combination. Preview works offline with saved content. |
| Export and import | Select scope and files, review manifest and conflicts, explicitly confirm | Show no exportable records, storage cancellation, limits, conflicts and a safe retry. Invalid import leaves the catalog unchanged. |
| Settings | App language selector, units and currency defaults, export/privacy explanation | English fallback for missing UI string and visible translation state. Locale change does not alter saved content. |
| Merchant status reserved for M3 | Future status and reconciliation screen | Hidden in offline MVP. Future empty/disconnected/unknown states must never imply a listing was posted. |

Preserve unsaved edits on navigation and locale change or explicitly confirm discard. Use accessible labels and text for state changes. Support French and Haitian Creole as distinct locales and Brazilian Portuguese as pt-BR. Simplified Chinese uses zh-Hans-CN. Arabic uses ar with RTL layout. Review all seven translations.

The preview provides a Generate draft action that uses a selected offline template and saved item fields. Keep both output fields editable and show which language the draft uses. Pricing labels estimated net proceeds, estimated net profit and actual net separately. Export and import let the seller pick standalone JSON, catalog CSV, or full ZIP with photos and drafts.

## Future commercial edition

If a separately approved commercial edition adds a banner, reserve the catalog bottom below the scrolling list and above system insets. A banner would leave add, scroll and editor actions accessible. The current offline and future F-Droid builds have no banner space, advertising UI, SDK or network permission. Commercial distribution is a separate decision.

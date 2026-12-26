# Catalog portability and Pixel checks

Open **Backup and import** from the catalog. Save locally with Android’s document picker. The chosen provider can be a cloud service even though SellReady has no network permission. Backups are unencrypted. Choose a private destination.

- **Backup ZIP** includes the authoritative JSON, readable CSV, manifest and sanitized listing photos, including archived items. It contains costs, seller notes, localized drafts and stock history. The optional private-original checkbox is off by default and resets after use. It adds available originals, potentially including GPS and camera metadata.
- **JSON** omits all media and removes photo references from snapshot drafts. Import a complete ZIP when a JSON file refers to unavailable image bytes.
- **Catalog CSV** is partial. Only SKU, name, timestamp, archive state and optional asking price transfer. Rows without a currency or price initially use USD for new items. Existing price currencies are never converted. There are no stock movements from CSV.
- **Listing exports** appear on a saved, unchanged draft. Markdown and the shareable listing ZIP contain the reviewed text and optional asking price. The ZIP includes sanitized JPEGs only. Review visible details and seller notes yourself. Neither format restores a catalog.

## Manual eBay drafts

Save an eBay draft. Select a fresh official Seller Hub **Create Drafts** CSV for the target site. The adapter supports UTF-8 comma-delimited English headers, preserves the template preamble and header, removes sample rows, and emits one Draft row. It shows the selected template’s SHA-256 separately for version tracking. Use a template with a title and description column. Unknown required columns, currency conflicts, long titles and unsafe formula prefixes stop export. Optional category, condition, format and image URL fields are left blank when no safe mapping exists. Review the site, category, quantity, currency, photos and condition in Seller Hub. There is no live submission.

## Restore policy

Preview uses private staging and never executes embedded instructions. Hashes establish integrity, not authorship. Import trusted files only. Identical records are skipped. Conflicts require explicit review. Keep local records or cancel. Matching item IDs and normalized SKUs can also receive field replacements if all related records agree, or for compatible partial CSV updates. Conflicting inventory histories and differing drafts are never overwritten. Resolve those at source and preview again. All additions and approved field changes commit together after a fresh local snapshot check. No account, publishing permission, token or sync job transfers.

## Pixel smoke test

Use synthetic records on a test device. CI signing keys may change. Never uninstall an app containing valuable data to bypass a signature mismatch.

1. In airplane mode create a priced item with a fractional currency, stock, notes, barcode, six saved languages, an eBay draft and a camera photo.
2. Save both ZIP variants. Confirm the default omits originals. Inspect the private warning and manifest. Share a listing ZIP locally and verify it has only Markdown and JPEGs without GPS.
3. Restore to an empty test catalog. Compare prices, IDs, ledger, images and drafts. Repeat the import to verify no additional stock.
4. Change an item and preview an older file. Check that cancellation keeps local data and that differing stock is never replaced.
5. Try a corrupt ZIP and a formula-leading CSV. Confirm no records change. Choose the site's official Create Drafts CSV and inspect the generated row without submitting it.

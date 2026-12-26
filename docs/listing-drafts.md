# Offline listing drafts

Save the catalog item before opening **Listing drafts** on its card. Choose the listing language explicitly. This choice does not change the interface language, currency, location or marketplace. Labels use the selected language. The name, condition, specifications and seller notes remain in the seller’s own words. Remove private notes and review visible details in photos before sharing.

Save the common text for a language before opening the eBay or classifieds variant. A new variant starts with that saved text. Subsequent saves are independent. Editing catalog fields does not overwrite any saved draft. **Regenerate** replaces both editor fields from the saved catalog after confirmation. Back and discard leaves the saved version intact. Preview shows current target price and photos separately from the text. Copy places only the chosen field on the system clipboard.

Room v4 adds nullable specifications, one localized record per item and language, and at most one override per localized record and channel. Existing inventory, ledger, pricing and media remain canonical. Revisions protect against stale writes. There are no publication, account, approval or payment actions.

Share opens the Android chooser with read-only access to the verified listing JPEGs. A missing or damaged copy aborts the whole batch. The app never substitutes a private original. Temporary share copies are in app cache and batches older than a day are removed on the next share. Recipient apps can keep their own copies.

## Pixel smoke test

Use a test device with synthetic records. CI debug signing keys may differ between runs. Do not uninstall a build holding valuable data to work around a signature mismatch.

1. Turn on airplane mode. Enter a mug with quantity 3, a barcode with leading zeros, a price, a condition, specifications, notes and a rotated photo.
2. Generate each of the seven language versions. Check that labels change, seller text stays intact and blank fields add no claims.
3. Edit and save a common version and a different eBay version. Restart, reopen both and confirm their independence. Change the catalog condition. Cancel regeneration, then confirm it and discard. Verify saved text survives. Repeat and save.
4. Paste each copied field into a local editor. Share photos to a local viewer and check orientation and absence of GPS. Cancel the chooser and confirm stock, currency, barcode, photos and settings are unchanged.

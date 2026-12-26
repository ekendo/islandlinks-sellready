# Offline item photos and barcodes

**Take photo** asks the system camera for a still. **Import photo** opens the Android document picker. Choose a local file when offline. SellReady opens that source read-only and deletes the temporary input after processing. For a new camera photo, the private capture can be the only original, so SellReady keeps it until the photo is removed and saved. Existing v2 originals are also preserved because their origin is unknown. Originals can contain location data. The camera or document provider may independently keep its own copy.

## Listing images and storage

Each item accepts 12 photos of up to 25 MiB each. Identical source files are detected by SHA-256. The app samples large inputs before decoding, applies EXIF rotation and reflection, limits the long edge to 2048 pixels without upscaling, flattens transparency onto white and encodes a fresh quality-90 JPEG. This avoids copying source EXIF, GPS and embedded thumbnails. Only the JPEG returned by PhotoStore.exportable is eligible for export. The method verifies byte length and SHA-256. No export is triggered by saving an item.

Room v3 replaces the v2 list with ordered MediaAsset records. Each record has its own UUID, an item foreign key, a unique position within the item, a source digest and the listing file metadata. Identical JPEGs share a digest-named file. Removing an association deletes its listing file only after commit and a fresh reference check. Archiving retains media. Discard clears pending changes. An interrupted process can leave unreferenced private files.

Upgrades apply the existing v1 to v2 migration first. The v2 to v3 transaction rebuilds the item table and checks foreign keys without rewriting ledger entries. Migration verifies each legacy source before preparing a listing. Missing or mismatched files keep their position and source reference with no exportable hash. Remove and reimport those photos to repair them. Allow additional space for JPEGs and time for conversion on first open.

## CameraX decision for review

The system camera contract plus a narrow FileProvider grant avoids a direct camera permission and additional CameraX dependencies. The tradeoff is no live scan overlay, continuous autofocus control or in-app viewfinder. Camera behavior depends on the installed handler. CameraX would provide those controls and require a runtime permission flow and review of its transitive dependencies and licenses. This build retains single-shot capture pending review.

**Scan barcode** uses ZXing Core 3.5.3 (Apache-2.0) locally, then deletes the capture. Fill the frame with a horizontal code and leave a clear margin. Check the result before saving. The optional barcode field accepts manual edits up to 128 characters. SKU remains separate. ZXing reports EAN-13 symbols beginning with zero as their equivalent 12-digit UPC-A value.

## Device checks

1. In airplane mode, switch to 简体中文, restart, check catalog, settings and editor, and switch back to the system language.
2. Upgrade a catalog containing stock history and photos. Check stock, ordering, currency and prices. Capture a portrait photo and import a rotated image.
3. Try a duplicate, cancel the camera and select a damaged file. Check that other fields remain intact.
4. Scan a known code and retry with a blank scene. Verify that a typed code works without a camera handler.
5. Remove and reorder photos, then discard and reopen. Repeat and save. Verify stock history is unchanged.

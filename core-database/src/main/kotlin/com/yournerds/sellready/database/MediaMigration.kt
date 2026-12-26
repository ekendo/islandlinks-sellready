package com.yournerds.sellready.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class MediaMigration(private val store: PhotoStore) : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Recreate the parent under the same name before validating ledger references.
        db.execSQL("PRAGMA defer_foreign_keys = ON")
        db.execSQL("CREATE TEMP TABLE old_items AS SELECT * FROM catalog_items")
        db.execSQL("DROP TABLE catalog_items")
        db.execSQL("""CREATE TABLE IF NOT EXISTS `catalog_items` (`id` TEXT NOT NULL, `sku` TEXT NOT NULL, `normalizedSku` TEXT NOT NULL, `name` TEXT NOT NULL, `condition` TEXT NOT NULL, `notes` TEXT NOT NULL, `currency` TEXT NOT NULL, `acquisitionMinor` INTEGER, `targetMinor` INTEGER, `rateBasisPoints` INTEGER NOT NULL, `fixedFeeMinor` INTEGER NOT NULL, `buyerShippingMinor` INTEGER NOT NULL, `shippingCostMinor` INTEGER NOT NULL, `otherCostMinor` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `barcode` TEXT, PRIMARY KEY(`id`))""")
        db.execSQL("INSERT INTO catalog_items SELECT id, sku, normalizedSku, name, condition, notes, currency, acquisitionMinor, targetMinor, rateBasisPoints, fixedFeeMinor, buyerShippingMinor, shippingCostMinor, otherCostMinor, updatedAt, archived, barcode FROM old_items")
        db.execSQL("CREATE UNIQUE INDEX index_catalog_items_normalizedSku ON catalog_items(normalizedSku)")
        db.execSQL("""
            CREATE TABLE media_assets (
                id TEXT NOT NULL PRIMARY KEY, itemId TEXT NOT NULL, position INTEGER NOT NULL,
                sourceSha256 TEXT NOT NULL, sha256 TEXT, mimeType TEXT, byteLength INTEGER NOT NULL,
                width INTEGER NOT NULL, height INTEGER NOT NULL, hasOriginal INTEGER NOT NULL,
                FOREIGN KEY(itemId) REFERENCES catalog_items(id)
            )
        """)
        db.execSQL("CREATE UNIQUE INDEX index_media_assets_itemId_position ON media_assets(itemId, position)")
        db.execSQL("CREATE INDEX index_media_assets_sha256 ON media_assets(sha256)")
        db.query("SELECT id, photoKeys FROM old_items WHERE photoKeys IS NOT NULL AND photoKeys != ''").use { rows ->
            while (rows.moveToNext()) {
                val itemId = rows.getString(0)
                rows.getString(1).split(',').forEachIndexed { position, key ->
                    val asset = store.migrate(key).asset(itemId, position)
                    db.execSQL(
                        "INSERT INTO media_assets VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        arrayOf<Any?>(asset.id, itemId, position, asset.sourceSha256, asset.sha256, asset.mimeType,
                            asset.byteLength, asset.width, asset.height, 1),
                    )
                }
            }
        }
        db.execSQL("DROP TABLE old_items")
        db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
    }
}

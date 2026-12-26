# Manual sales and reconciliation

Open **Sales and actual profit** on a saved item, then choose **Record sale**. Enter the marketplace, a unique order or receipt reference, the sale date in YYYY-MM-DD format, the number sold and totals in the selected settlement currency. Use a distinct line reference for separate sales of the same SKU on one order. The catalog’s **Sales history** includes archived items and earlier revisions. All actions record local facts. No payment, refund or merchant instruction is sent.

## Money and stock

- Gross is the amount collected for the entire line, including shipping charged to the buyer. Enter the actual marketplace fee and seller-paid shipping as positive expenses. Use zero if there was no charge.
- Actual net proceeds equal gross minus cumulative refunds, fees and shipping. Actual profit subtracts the sale-time acquisition cost per unit multiplied by the units still sold. The app keeps negative results. Per-unit pricing estimates and estimated fees do not enter this calculation.
- The cost snapshot is unknown when acquisition cost is absent or in another currency. A known zero cost is valid. No currency conversion occurs. Each item summary groups by settlement currency and uses only the latest state of each sale. If any contributing cost is unknown, the group’s profit is unknown.
- **Refund** records an additional amount without moving stock. **Return to stock** restores only physically received units without changing proceeds. Use both for a refunded return. If a fee was credited or shipping changed, use **Correct totals** to record the revised expense.
- Corrections use replacement totals, including cumulative refunds and returns. A reason is required. Marketplace, reference, item, currency and cost snapshot remain fixed. For the wrong item or currency, reverse the financial and stock effects with explicit events and record a new sale under a distinct reference.
- Sales, refunds, returns and corrections are append-only. Stock movements and financial events commit together. An outdated edit, a duplicate normalized marketplace/reference pair for the item, a refund above gross, a return beyond quantity sold or an oversell aborts the operation.

## Private backups

ZIP and standalone catalog JSON include private references, fees, cost basis and event history. Store them privately. Listing exports and flat CSV exclude sales details. Existing v1 files without settlement events remain readable. Legacy stock movements are preserved without inventing financial records. Identical imports do nothing. Different histories require review and keep local records or cancellation. Room v6 adds an empty sales table during upgrade.

## Pixel smoke test

Extract the debug APK from the private CI artifact. Compare its SHA-256 with the recorded checksum. Use a separate test device or test profile and synthetic data. CI debug keys may change. Do not uninstall an app containing valuable records to work around a signing mismatch.

1. In airplane mode, add a mug with stock 3, acquisition cost USD 8.00 and an estimated price. Open its sales screen.
2. Record two units under marketplace Local and receipt SYN-01. Enter gross USD 50.00, fee 5.00 and shipping 6.00. Confirm stock 1, net 39.00 and profit 23.00. Check that the pricing estimate did not change.
3. Try the same reference with different casing and try selling two more under another reference. Both attempts should leave stock and history unchanged.
4. Refund 25.00. Expect stock 1, net 14.00 and profit −2.00. Return one unit. Expect stock 2, net 14.00 and profit 6.00. Correct total fees to 4.00. Expect stock 2, net 15.00 and profit 7.00. Check that all four entries remain visible.
5. Restart and check both histories. Create a second item without a cost and verify that proceeds are shown and profit remains unknown. Switch languages and verify the recorded data remains the same.
6. Back up to a private ZIP and restore to an empty test catalog. Compare history, stock and amounts. Import the same ZIP again and confirm no extra stock or sale is created.

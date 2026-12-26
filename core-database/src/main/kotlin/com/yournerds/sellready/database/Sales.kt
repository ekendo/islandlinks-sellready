package com.yournerds.sellready.database

import androidx.room.withTransaction
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.PricingInputs
import com.yournerds.sellready.domain.normalizedSku
import java.math.BigInteger
import java.time.LocalDate
import java.util.UUID

enum class SaleKind { SALE, REFUND, RETURN, CORRECTION }
enum class SaleFailure { DUPLICATE, STOCK, STALE }
class SaleRejected(val failure: SaleFailure) : IllegalArgumentException(failure.name)

data class Settlement(
    val saleDate: String,
    val quantity: Int,
    val grossMinor: Long,
    val feeMinor: Long,
    val shippingMinor: Long,
    val returned: Int = 0,
    val refundedMinor: Long = 0,
) {
    val sold get() = quantity - returned
    val net get() = grossMinor - feeMinor - shippingMinor - refundedMinor

    fun profit(unitCostMinor: Long?): BigInteger? = unitCostMinor?.let {
        net.toBigInteger() - it.toBigInteger() * sold.toBigInteger()
    }

    fun validate() {
        require(saleDate.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")))
        LocalDate.parse(saleDate)
        require(quantity > 0 && returned in 0..quantity)
        require(listOf(grossMinor, feeMinor, shippingMinor).all { it in 0L..PricingInputs.MAX_MINOR })
        require(refundedMinor in 0L..grossMinor && net in -PricingInputs.MAX_MINOR..PricingInputs.MAX_MINOR)
    }
}

val SaleEvent.settlement get() = Settlement(saleDate, quantity, grossMinor, feeMinor, shippingMinor, returned, refundedMinor)

internal fun saleKey(marketplace: String, reference: String): String {
    val market = normalizedSku(marketplace)
    return "${market.length}:$market:${normalizedSku(reference)}"
}

data class SaleSummary(val currency: String, val units: Long, val net: BigInteger, val profit: BigInteger?)

fun summarizeSales(events: List<SaleEvent>): List<SaleSummary> =
    events.groupBy { it.saleId }.values.map { chain -> chain.maxBy { it.recordedAt } }
        .groupBy { it.currency }.map { (currency, current) ->
            val profits = current.map { it.settlement.profit(it.unitCostMinor) }
            SaleSummary(currency, current.sumOf { it.settlement.sold.toLong() },
                current.sumOf { it.settlement.net.toBigInteger() },
                if (profits.any { it == null }) null else profits.filterNotNull().sumOf { it })
        }.sortedBy { it.currency }

// Shared validation for new events and untrusted portable records.
internal fun SaleEvent.validateAfter(previous: SaleEvent?) {
    val terms = settlement
    terms.validate()
    CurrencyUnit.valueOf(currency)
    require(unitCostMinor == null || unitCostMinor in 0L..PricingInputs.MAX_MINOR)
    marketplace.field(80)
    reference.field(128)
    require(marketplace.none(Char::isISOControl) && reference.none(Char::isISOControl))
    require(previousId == previous?.id)
    if (previous == null) {
        require(kind == SaleKind.SALE.name && id == saleId && saleKey == saleKey(marketplace, reference))
        require(returned == 0 && refundedMinor == 0L && reason.isEmpty())
    } else {
        reason.field(500)
        require(saleKey == null && itemId == previous.itemId && saleId == previous.saleId)
        require(recordedAt > previous.recordedAt && currency == previous.currency && unitCostMinor == previous.unitCostMinor)
        require(reference == previous.reference && marketplace == previous.marketplace)
        val old = previous.settlement
        when (SaleKind.valueOf(kind)) {
            SaleKind.REFUND -> require(refundedMinor > old.refundedMinor && terms == old.copy(refundedMinor = refundedMinor))
            SaleKind.RETURN -> require(returned > old.returned && terms == old.copy(returned = returned))
            SaleKind.CORRECTION -> require(terms != old)
            SaleKind.SALE -> error("Duplicate sale")
        }
    }
    require((movementId != null) == ((previous?.settlement?.sold ?: 0) != terms.sold))
}

internal fun SaleEvent.movement(previous: SaleEvent?, lastMovement: String?): InventoryLedgerEntryEntity? =
    movementId?.let {
        val first = previous == null
        InventoryLedgerEntryEntity(it, itemId, recordedAt, kind, (previous?.settlement?.sold ?: 0) - settlement.sold,
            if (first) "manual_sale" else reason,
            if (kind == SaleKind.CORRECTION.name) requireNotNull(lastMovement) else null,
            if (first) settlement.net else null, if (first) currency else null)
    }

class Sales internal constructor(private val database: SellReadyDatabase, private val clock: () -> Long) {
    private val events = database.sales()
    private val catalog = database.catalog()
    val history = events.history()

    suspend fun record(itemId: String, marketplace: String, reference: String, currency: String, terms: Settlement): SaleEvent =
        append(itemId, marketplace.trim(), reference.trim(), currency, terms, SaleKind.SALE, "", null)

    suspend fun revise(previous: SaleEvent, kind: SaleKind, terms: Settlement, reason: String): SaleEvent {
        require(kind != SaleKind.SALE)
        return append(previous.itemId, previous.marketplace, previous.reference, previous.currency, terms, kind,
            reason.trim(), previous)
    }

    private suspend fun append(itemId: String, market: String, reference: String, currency: String,
                               terms: Settlement, kind: SaleKind, reason: String, previous: SaleEvent?) =
        database.withTransaction {
            val row = catalog.find(itemId) ?: throw SaleRejected(SaleFailure.STALE)
            val item = row.item
            val chain = previous?.let { events.chain(it.saleId) }.orEmpty()
            if (chain.lastOrNull() != previous || (item.archived && previous == null)) throw SaleRejected(SaleFailure.STALE)
            val key = if (previous == null) saleKey(market, reference) else null
            if (key != null && events.contains(itemId, key)) throw SaleRejected(SaleFailure.DUPLICATE)
            terms.validate()
            val delta = (previous?.settlement?.sold ?: 0) - terms.sold
            if (row.quantity + delta !in 0L..Int.MAX_VALUE.toLong()) throw SaleRejected(SaleFailure.STOCK)
            val time = maxOf(clock(), Math.addExact(item.updatedAt, 1L), Math.addExact(catalog.latestMovement(itemId) ?: 0L, 1L),
                Math.addExact(previous?.recordedAt ?: 0L, 1L))
            val id = UUID.randomUUID().toString()
            val cost = if (previous != null) previous.unitCostMinor else item.acquisitionMinor?.takeIf { currency == item.currency }
            val event = SaleEvent(id, previous?.saleId ?: id, itemId, previous?.id,
                if (delta != 0) UUID.randomUUID().toString() else null, key, kind.name, time, market, reference,
                terms.saleDate, currency, terms.quantity, terms.returned, terms.grossMinor, terms.feeMinor,
                terms.shippingMinor, terms.refundedMinor, cost, reason)
            event.validateAfter(previous)
            event.movement(previous, chain.lastOrNull { it.movementId != null }?.movementId)?.let { catalog.append(it) }
            events.append(event)
            catalog.update(item.copy(updatedAt = time))
            event
        }
}

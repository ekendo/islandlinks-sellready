package com.yournerds.sellready

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.yournerds.sellready.domain.*
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yournerds.sellready.domain.CatalogFailure
import com.yournerds.sellready.domain.CatalogRecord
import com.yournerds.sellready.domain.CatalogRejected
import com.yournerds.sellready.domain.CatalogRepository
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.ItemDraft
import com.yournerds.sellready.domain.ItemRevision
import com.yournerds.sellready.domain.PricingInputs
import com.yournerds.sellready.database.PhotoStore
import com.yournerds.sellready.domain.Photo
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.yournerds.sellready.i18n.R
import java.math.BigDecimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

enum class EditorField {
    SKU, BARCODE, NAME, CONDITION, SPECIFICATIONS, NOTES, QUANTITY, ACQUISITION, TARGET, FEE_RATE,
    FIXED_FEE, BUYER_SHIPPING, SHIPPING_COST, OTHER_COST
}

enum class EditorError { REQUIRED, NUMBER, DUPLICATE, STALE, INVALID, STORAGE }

data class EditorState(
    val revision: ItemRevision? = null,
    val photos: List<Photo> = emptyList(),
    val values: Map<EditorField, String> = mapOf(EditorField.QUANTITY to "0"),
    val currency: CurrencyUnit = CurrencyUnit.USD,
    val dirty: Boolean = false,
    val error: EditorError? = null,
    val invalid: EditorField? = null,
) {
    operator fun get(field: EditorField): String = values[field].orEmpty()
}

class CatalogViewModel(private val repository: CatalogRepository) : ViewModel() {
    val portability get() = (repository as com.yournerds.sellready.database.RoomCatalogRepository).portability
    val sales get() = (repository as com.yournerds.sellready.database.RoomCatalogRepository).sales
    var items by mutableStateOf<List<CatalogRecord>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var loadError by mutableStateOf(false)
        private set
    var editor by mutableStateOf<EditorState?>(null)
        private set
    var working by mutableStateOf(false)
        private set

    private var observation: Job? = null
    var listing by mutableStateOf<CatalogRecord?>(null)
        private set
    var draft by mutableStateOf<DraftEditor?>(null)
        private set
    var draftMessage by mutableStateOf<Int?>(null)
        private set

    fun startListing(record: CatalogRecord?) {
        if (working) return
        listing = record
        draft = null
        draftMessage = null
    }

    private fun draftOperation(operation: suspend () -> Unit) {
        if (working) return
        working = true
        draftMessage = null
        viewModelScope.launch {
            try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (_: CatalogRejected) {
                draftMessage = R.string.error_stale
            } catch (_: Exception) {
                draftMessage = R.string.error_storage
            } finally {
                working = false
            }
        }
    }

    fun selectDraft(locale: String, channel: Channel) = draftOperation {
        val item = requireNotNull(listing).item
        val key = DraftKey(item.id, locale, channel)
        val saved = repository.loadDraft(key)
        val initial = saved?.text ?: if (channel == Channel.COMMON) {
            generateListing(item, locale)
        } else {
            requireNotNull(repository.loadDraft(key.copy(channel = Channel.COMMON))).text
        }
        draft = DraftEditor(key, saved, initial)
    }

    fun changeListing(text: ListingText) {
        if (!working) {
            draft = draft?.copy(text = text)
            draftMessage = null
        }
    }

    fun regenerateListing() {
        if (!working) {
            draft = draft?.regenerate(requireNotNull(listing).item, confirmed = true)
            draftMessage = null
        }
    }

    fun saveListing() = draftOperation {
        val saved = repository.saveDraft(requireNotNull(draft), requireNotNull(listing).item.updatedAt)
        draft = DraftEditor(saved.key, saved, saved.text)
        draftMessage = R.string.draft_saved
    }

    private val staged = mutableMapOf<Photo, PhotoStore>()
    var mediaError by mutableStateOf<Int?>(null)
    var capture: File? = null
    var scanning = false

    fun photos(keys: List<Photo>) {
        if (working) return
        staged.keys.minus(keys.toSet()).forEach { staged.remove(it)?.discard(it) }
        editor = editor?.copy(photos = keys, dirty = true)
        mediaError = null
    }

    fun readMedia(dir: File, scan: Boolean, source: File? = null, open: () -> InputStream) {
        val state = editor ?: return
        if (working) return
        working = true
        mediaError = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    try {
                        processMedia(dir, scan, state.photos, source != null, open)
                    } finally {
                        source?.delete()
                    }
                }
                when (result) {
                    is MediaResult.Code -> editor = state.copy(
                        values = state.values + (EditorField.BARCODE to result.text), dirty = true,
                    )
                    is MediaResult.Image -> {
                        staged[result.photo] = PhotoStore(dir)
                        editor = state.copy(photos = state.photos + result.photo, dirty = true)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: DuplicatePhoto) {
                mediaError = R.string.duplicate_photo
            } catch (_: Exception) {
                mediaError = if (scan) R.string.scan_failed
                    else R.string.photo_failed
            } finally {
                working = false
            }
        }
    }


    init { retry() }

    fun retry() {
        observation?.cancel()
        loading = true
        loadError = false
        observation = viewModelScope.launch {
            repository.observeActive().catch {
                loading = false
                loadError = true
            }.collect {
                items = it
                loading = false
            }
        }
    }

    fun add(defaultCurrency: CurrencyUnit) { if (!working) editor = EditorState(currency = defaultCurrency) }

    fun edit(record: CatalogRecord) {
        if (working) return
        val item = record.item
        val price = item.pricing
        fun money(amount: Long?) = amount?.let { decimalText(it, price.currency.decimals) }.orEmpty()
        editor = EditorState(
            revision = ItemRevision(item.id, item.updatedAt),
            photos = item.photos,
            currency = price.currency,
            values = mapOf(
                EditorField.SKU to item.sku,
                EditorField.BARCODE to item.barcode,
                EditorField.NAME to item.name,
                EditorField.CONDITION to item.condition,
                EditorField.SPECIFICATIONS to item.specifications,
                EditorField.NOTES to item.notes,
                EditorField.QUANTITY to record.quantity.toString(),
                EditorField.ACQUISITION to money(price.acquisitionMinor),
                EditorField.TARGET to money(price.targetMinor),
                EditorField.FEE_RATE to decimalText(price.rateBasisPoints.toLong(), 2),
                EditorField.FIXED_FEE to money(price.fixedFeeMinor),
                EditorField.BUYER_SHIPPING to money(price.buyerShippingMinor),
                EditorField.SHIPPING_COST to money(price.shippingCostMinor),
                EditorField.OTHER_COST to money(price.otherCostMinor),
            ),
        )
    }

    fun change(field: EditorField, value: String) {
        if (!working) editor = editor?.let {
            it.copy(values = it.values + (field to value), dirty = true, error = null, invalid = null)
        }
    }

    fun currency(unit: CurrencyUnit) {
        if (!working) editor = editor?.changeCurrency(unit)
    }

    fun close() {
        if (working) return
        staged.forEach { (photo, store) -> store.discard(photo) }
        staged.clear()
        mediaError = null
        editor = null
    }

    override fun onCleared() { close() }

    fun save(separator: Char) {
        val state = editor ?: return
        if (working) return
        val draft = try {
            state.draft(separator)
        } catch (error: InvalidInput) {
            editor = state.copy(error = error.error, invalid = error.field)
            return
        }
        perform(state) {
            repository.save(draft, state.revision)
            staged.clear()
        }
    }

    fun archive() {
        val state = editor ?: return
        val revision = state.revision ?: return
        if (working) return
        perform(state) {
            repository.archive(revision)
            staged.forEach { (photo, store) -> store.discard(photo) }
            staged.clear()
        }
    }

    private fun perform(state: EditorState, operation: suspend () -> Unit) {
        working = true
        viewModelScope.launch {
            try {
                operation()
                mediaError = null
                editor = null
            } catch (error: CancellationException) {
                throw error
            } catch (error: CatalogRejected) {
                editor = when (error.reason) {
                    CatalogFailure.DUPLICATE_SKU -> state.copy(error = EditorError.DUPLICATE, invalid = EditorField.SKU)
                    CatalogFailure.STALE_ITEM -> state.copy(error = EditorError.STALE)
                    else -> state.copy(error = EditorError.INVALID)
                }
            } catch (_: Exception) {
                editor = state.copy(error = EditorError.STORAGE)
            } finally {
                working = false
            }
        }
    }

    companion object {
        fun factory(repository: () -> CatalogRepository) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass == CatalogViewModel::class.java)
                return CatalogViewModel(repository()) as T
            }
        }
    }
}

private class InvalidInput(val field: EditorField, val error: EditorError) : IllegalArgumentException()

private fun EditorState.draft(separator: Char): ItemDraft {
    if (this[EditorField.SKU].isBlank()) throw InvalidInput(EditorField.SKU, EditorError.REQUIRED)
    if (this[EditorField.NAME].isBlank()) throw InvalidInput(EditorField.NAME, EditorError.REQUIRED)
    val quantity = this[EditorField.QUANTITY].trim().toIntOrNull()?.takeIf { it >= 0 }
        ?: throw InvalidInput(EditorField.QUANTITY, EditorError.NUMBER)
    return ItemDraft(
        this[EditorField.SKU], this[EditorField.NAME], this[EditorField.CONDITION],
        this[EditorField.NOTES], quantity, pricing(separator),
        this[EditorField.BARCODE], photos, this[EditorField.SPECIFICATIONS],
    )
}

internal fun EditorState.pricingPreview(separator: Char): PricingInputs? =
    try { pricing(separator) } catch (_: InvalidInput) { null }

private fun EditorState.pricing(separator: Char): PricingInputs {
    fun money(field: EditorField) = amount(field, currency.decimals, separator, PricingInputs.MAX_MINOR)
    val basis = amount(EditorField.FEE_RATE, 2, separator, 10_000)?.toInt() ?: 0
    return PricingInputs(
        currency, money(EditorField.ACQUISITION), money(EditorField.TARGET), basis,
        money(EditorField.FIXED_FEE) ?: 0, money(EditorField.BUYER_SHIPPING) ?: 0,
        money(EditorField.SHIPPING_COST) ?: 0, money(EditorField.OTHER_COST) ?: 0,
    )
}

private fun EditorState.amount(field: EditorField, decimals: Int, separator: Char, max: Long): Long? {
    val input = this[field].trim()
    if (input.isEmpty()) return null
    val normalized = input.asciiDigits().replace(separator, '.')
    if (normalized.length > 24 || !normalized.matches(Regex("[0-9]+([.][0-9]+)?")) ||
        normalized.substringAfter('.', "").length > decimals) {
        throw InvalidInput(field, EditorError.NUMBER)
    }
    val minor = try {
        BigDecimal(normalized).movePointRight(decimals).longValueExact()
    } catch (_: ArithmeticException) {
        throw InvalidInput(field, EditorError.NUMBER)
    }
    if (minor > max) throw InvalidInput(field, EditorError.NUMBER)
    return minor
}

private fun decimalText(minor: Long, decimals: Int): String = BigDecimal.valueOf(minor, decimals).toPlainString()

internal val monetaryFields = setOf(
    EditorField.ACQUISITION, EditorField.TARGET, EditorField.FIXED_FEE,
    EditorField.BUYER_SHIPPING, EditorField.SHIPPING_COST, EditorField.OTHER_COST,
)

internal fun EditorState.changeCurrency(unit: CurrencyUnit): EditorState =
    if (currency == unit) this else copy(
        currency = unit,
        values = values - monetaryFields,
        dirty = true,
        error = null,
        invalid = null,
    )

package com.yournerds.sellready

import androidx.compose.ui.text.style.TextDirection

// Isolate identifiers only when rendering. Never persist controls in catalog data.
internal fun isolate(value: String) =
    "\u2066" + value.replace(Regex("[\u061C\u200E\u200F\u202A-\u202E\u2066-\u2069]"), "") + "\u2069"

internal fun String.asciiDigits() = buildString {
    for (ch in this@asciiDigits) append(ch.digitToIntOrNull()?.digitToChar() ?: ch)
}

internal fun draftDirection(tag: String) =
    if (tag == "ar") TextDirection.Rtl else TextDirection.Ltr

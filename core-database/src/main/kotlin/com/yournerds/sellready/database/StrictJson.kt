package com.yournerds.sellready.database

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

// Only the contract's primitive types are accepted. Android JSONObject(String)
// otherwise accepts comments, duplicate keys and unquoted values.
internal class StrictJson(file: File, max: Int) {
    private val text = file.also { require(it.length() in 1L..max.toLong()) }
        .readBytes().decodeToString(throwOnInvalidSequence = true)
    private var i = 0
    private fun space() { while (i < text.length && text[i] in " \r\n\t") i++ }
    private fun take(char: Char): Boolean {
        space()
        if (text.getOrNull(i) != char) return false
        i++
        return true
    }

    private fun string(): String {
        require(take('"'))
        val result = StringBuilder()
        while (true) {
            val c = text[i++]
            require(c >= ' ' && result.length <= 10000)
            if (c == '"') break
            if (c != '\\') result.append(c) else {
                val escape = text[i++]
                if (escape == 'u') {
                    val hex = text.substring(i, i + 4)
                    require(hex.all { it in "0123456789ABCDEFabcdef" })
                    result.append(hex.toInt(16).toChar())
                    i += 4
                } else result.append("\"\\/\b\u000c\n\r\t"["\"\\/bfnrt".indexOf(escape)])
            }
        }
        return result.toString().also { it.encodeToByteArray(throwOnInvalidSequence = true) }
    }

    private fun members(consume: (String) -> Unit) {
        require(take('{'))
        val names = HashSet<String>()
        if (take('}')) return
        do {
            val key = string()
            require(key.length <= 64 && names.size < 48 && names.add(key) && take(':'))
            consume(key)
        } while (take(','))
        require(take('}'))
    }

    private fun value(depth: Int): Any {
        require(depth <= 4)
        space()
        return when (text[i]) {
            '{' -> JSONObject().apply { members { put(it, value(depth + 1)) } }
            '[' -> JSONArray().apply {
                i++
                if (!take(']')) {
                    do {
                        require(length() < 100)
                        put(string())
                    } while (take(','))
                    require(take(']'))
                }
            }
            '"' -> string()
            else -> {
                val start = i
                while (i < text.length && text[i] !in " \r\t\n,]}") i++
                when (val token = text.substring(start, i)) {
                    "true" -> true
                    "false" -> false
                    else -> {
                        require(token.length <= 19 && integer.matches(token))
                        token.toLong()
                    }
                }
            }
        }
    }

    fun read(limits: Map<String, Int>, optional: Set<String> = emptySet(), receive: (String, JSONObject) -> Unit): JSONObject {
        val head = JSONObject()
        val found = mutableSetOf<String>()
        members { name ->
            val limit = limits[name]
            if (limit == null) head.put(name, value(0)) else {
                found.add(name)
                require(take('['))
                var count = 0
                if (!take(']')) {
                    do {
                        require(++count <= limit)
                        receive(name, value(0) as JSONObject)
                    } while (take(','))
                    require(take(']'))
                }
            }
        }
        space()
        require(i == text.length && found.containsAll(limits.keys - optional))
        return head
    }

    companion object { private val integer = Regex("-?(0|[1-9][0-9]*)") }
}

internal fun JSONObject.only(names: String) {
    val allowed = names.split(' ')
    require(keys().asSequence().all { it in allowed })
}
internal fun JSONObject.str(key: String) = get(key) as String
internal fun JSONObject.maybe(key: String) = if (has(key)) str(key) else null
internal fun JSONObject.num(key: String) = get(key) as Long
internal fun JSONObject.int(key: String) = Math.toIntExact(num(key))
internal fun JSONObject.defaultLong(key: String, fallback: Long = 0) = if (has(key)) num(key) else fallback

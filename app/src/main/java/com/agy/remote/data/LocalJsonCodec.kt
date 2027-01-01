package com.agy.remote.data

import com.agy.remote.model.Bookmark
import com.agy.remote.model.Snippet

/**
 * Strict, reflection-free, pure-Kotlin RFC 8259 JSON codec for Snippets and Bookmarks.
 *
 * Zero Android or `org.json` dependencies: runs identically on Android API 21-35,
 * R8-minified release builds, and plain JVM JUnit tests without `android.jar` stubs (ADR-005 §2).
 */
object LocalJsonCodec {

    private const val MAX_NESTING_DEPTH = 32

    data class DecodeResult<T>(
        val items: List<T>,
        val corrupted: Boolean,
        val skippedInvalidCount: Int
    )

    fun encodeSnippets(snippets: List<Snippet>): String {
        val sb = StringBuilder()
        sb.append('[')
        snippets.forEachIndexed { index, snippet ->
            if (index > 0) sb.append(',')
            sb.append('{')
            appendJsonField(sb, "id", snippet.id)
            sb.append(',')
            appendJsonField(sb, "title", snippet.title)
            sb.append(',')
            appendJsonField(sb, "text", snippet.text)
            sb.append(',')
            appendJsonLongField(sb, "updatedAtEpochMs", snippet.updatedAtEpochMs)
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    fun decodeSnippets(rawJson: String?): DecodeResult<Snippet> {
        if (rawJson.isNullOrBlank()) {
            return DecodeResult(emptyList(), corrupted = false, skippedInvalidCount = 0)
        }
        val parsed = try {
            JsonParser(rawJson).parseRoot()
        } catch (_: JsonParseException) {
            return DecodeResult(emptyList(), corrupted = true, skippedInvalidCount = 0)
        }

        val array = parsed as? List<*>
            ?: return DecodeResult(emptyList(), corrupted = true, skippedInvalidCount = 0)

        val validItems = mutableListOf<Snippet>()
        val seenIds = hashSetOf<String>()
        var skipped = 0

        for (element in array) {
            val obj = element as? Map<*, *>
            if (obj == null) {
                skipped++
                continue
            }
            val id = (obj["id"] as? String)?.trim()
            val title = (obj["title"] as? String)?.trim()
            val text = (obj["text"] as? String)?.trim()
            val updatedAt = (obj["updatedAtEpochMs"] as? Number)?.toLong()

            if (id.isNullOrEmpty() ||
                id.startsWith(Snippet.PRESET_ID_PREFIX) ||
                !seenIds.add(id) ||
                title.isNullOrEmpty() ||
                title.length > Snippet.MAX_TITLE_LENGTH ||
                text.isNullOrEmpty() ||
                text.length > Snippet.MAX_TEXT_LENGTH ||
                updatedAt == null ||
                updatedAt < 0L
            ) {
                skipped++
                continue
            }

            if (validItems.size >= Snippet.MAX_CUSTOM_SNIPPETS) {
                skipped++
                continue
            }

            validItems.add(
                Snippet(
                    id = id,
                    title = title,
                    text = text,
                    updatedAtEpochMs = updatedAt,
                    isPreset = false
                )
            )
        }

        return DecodeResult(
            items = validItems,
            corrupted = false,
            skippedInvalidCount = skipped
        )
    }

    fun encodeBookmarks(bookmarks: List<Bookmark>): String {
        val sb = StringBuilder()
        sb.append('[')
        bookmarks.forEachIndexed { index, bookmark ->
            if (index > 0) sb.append(',')
            sb.append('{')
            appendJsonField(sb, "id", bookmark.id)
            sb.append(',')
            appendJsonField(sb, "title", bookmark.title)
            sb.append(',')
            appendJsonField(sb, "url", bookmark.url)
            sb.append(',')
            appendJsonLongField(sb, "createdAtEpochMs", bookmark.createdAtEpochMs)
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    fun decodeBookmarks(rawJson: String?): DecodeResult<Bookmark> {
        if (rawJson.isNullOrBlank()) {
            return DecodeResult(emptyList(), corrupted = false, skippedInvalidCount = 0)
        }
        val parsed = try {
            JsonParser(rawJson).parseRoot()
        } catch (_: JsonParseException) {
            return DecodeResult(emptyList(), corrupted = true, skippedInvalidCount = 0)
        }

        val array = parsed as? List<*>
            ?: return DecodeResult(emptyList(), corrupted = true, skippedInvalidCount = 0)

        val validItems = mutableListOf<Bookmark>()
        val seenIds = hashSetOf<String>()
        val seenUrls = hashSetOf<String>()
        var skipped = 0

        for (element in array) {
            val obj = element as? Map<*, *>
            if (obj == null) {
                skipped++
                continue
            }
            val id = (obj["id"] as? String)?.trim()
            val title = (obj["title"] as? String)?.trim()
            val rawUrl = obj["url"] as? String
            val createdAt = (obj["createdAtEpochMs"] as? Number)?.toLong()

            val urlResult = BookmarkUrlValidator.validate(rawUrl)
            if (id.isNullOrEmpty() ||
                !seenIds.add(id) ||
                title.isNullOrEmpty() ||
                title.length > Bookmark.MAX_TITLE_LENGTH ||
                urlResult !is BookmarkUrlValidator.Result.Valid ||
                !seenUrls.add(urlResult.canonicalUrl) ||
                createdAt == null ||
                createdAt < 0L
            ) {
                skipped++
                continue
            }

            if (validItems.size >= Bookmark.MAX_BOOKMARKS) {
                skipped++
                continue
            }

            validItems.add(
                Bookmark(
                    id = id,
                    title = title,
                    url = urlResult.canonicalUrl,
                    createdAtEpochMs = createdAt
                )
            )
        }

        return DecodeResult(
            items = validItems,
            corrupted = false,
            skippedInvalidCount = skipped
        )
    }

    private fun appendJsonField(sb: StringBuilder, key: String, value: String) {
        appendEscapedString(sb, key)
        sb.append(':')
        appendEscapedString(sb, value)
    }

    private fun appendJsonLongField(sb: StringBuilder, key: String, value: Long) {
        appendEscapedString(sb, key)
        sb.append(':')
        sb.append(value)
    }

    private fun appendEscapedString(sb: StringBuilder, input: String) {
        sb.append('"')
        for (ch in input) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u")
                        sb.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class JsonParseException(message: String) : Exception(message)

    private class JsonParser(private val source: String) {
        private var pos = 0

        fun parseRoot(): Any? {
            skipWhitespace()
            val value = parseValue(0)
            skipWhitespace()
            if (pos != source.length) {
                throw JsonParseException("Trailing content at index $pos")
            }
            return value
        }

        private fun parseValue(depth: Int): Any? {
            if (depth > MAX_NESTING_DEPTH) {
                throw JsonParseException("Maximum JSON nesting depth exceeded")
            }
            skipWhitespace()
            if (pos >= source.length) {
                throw JsonParseException("Unexpected end of JSON")
            }
            return when (source[pos]) {
                '{' -> parseObject(depth + 1)
                '[' -> parseArray(depth + 1)
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw JsonParseException("Unexpected character at index $pos")
            }
        }

        private fun parseObject(depth: Int): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= source.length || source[pos] != '"') {
                    throw JsonParseException("Expected object key string at $pos")
                }
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue(depth)
                map[key] = value
                skipWhitespace()
                if (peek(',')) {
                    pos++
                } else if (peek('}')) {
                    pos++
                    return map
                } else {
                    throw JsonParseException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(depth: Int): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue(depth))
                skipWhitespace()
                if (peek(',')) {
                    pos++
                } else if (peek(']')) {
                    pos++
                    return list
                } else {
                    throw JsonParseException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < source.length) {
                val ch = source[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (pos >= source.length) throw JsonParseException("Incomplete escape")
                        when (val esc = source[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > source.length) {
                                    throw JsonParseException("Incomplete unicode escape")
                                }
                                val hex = source.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw JsonParseException("Invalid unicode escape")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonParseException("Invalid escape character: $esc")
                        }
                    }
                    ch.code < 0x20 -> throw JsonParseException("Unescaped control character in string")
                    else -> sb.append(ch)
                }
            }
            throw JsonParseException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            if (pos >= source.length) throw JsonParseException("Invalid number")
            if (source[pos] == '0') {
                pos++
            } else if (source[pos] in '1'..'9') {
                while (pos < source.length && source[pos] in '0'..'9') pos++
            } else {
                throw JsonParseException("Invalid number at $pos")
            }

            var isFloat = false
            if (peek('.')) {
                isFloat = true
                pos++
                if (pos >= source.length || source[pos] !in '0'..'9') {
                    throw JsonParseException("Invalid decimal fraction")
                }
                while (pos < source.length && source[pos] in '0'..'9') pos++
            }
            if (peek('e') || peek('E')) {
                isFloat = true
                pos++
                if (peek('+') || peek('-')) pos++
                if (pos >= source.length || source[pos] !in '0'..'9') {
                    throw JsonParseException("Invalid exponent")
                }
                while (pos < source.length && source[pos] in '0'..'9') pos++
            }

            val raw = source.substring(start, pos)
            return if (isFloat) {
                raw.toDoubleOrNull() ?: throw JsonParseException("Double overflow")
            } else {
                raw.toLongOrNull() ?: throw JsonParseException("Long overflow")
            }
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!source.startsWith(expected, pos)) {
                throw JsonParseException("Expected $expected at $pos")
            }
            pos += expected.length
            return result
        }

        private fun skipWhitespace() {
            while (pos < source.length) {
                when (source[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        private fun peek(expected: Char): Boolean = pos < source.length && source[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= source.length || source[pos] != expected) {
                throw JsonParseException("Expected '$expected' at $pos")
            }
            pos++
        }
    }
}

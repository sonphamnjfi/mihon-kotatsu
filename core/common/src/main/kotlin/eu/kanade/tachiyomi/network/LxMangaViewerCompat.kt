package eu.kanade.tachiyomi.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import java.io.File
import java.util.zip.ZipFile

internal object LxMangaViewerCompat {

    private const val MIN_HEX_LENGTH = 66
    private const val MAX_DECOY_ELEMENT_LENGTH = 512
    private const val MAX_DECODE_DEPTH = 4
    private const val MAX_PRELUDE_LENGTH = 8_192

    private const val DEFAULT_A = 3
    private const val DEFAULT_B = 7
    private const val DEFAULT_C = 31
    private const val DEFAULT_D = 13

    private val HOST_REGEX = Regex("""^(?:[^.]+\.)*lxmanga\.[a-z0-9-]+$""", RegexOption.IGNORE_CASE)
    private val ARRAY_START_REGEX = Regex("""var\s+_\w+\s*=\s*\[""")
    private val FROM_CHAR_CODE_REGEX = Regex(
        """(?:var|let|const)\s+(_\w+)\s*=\s*String\.fromCharCode\(([0-9,\s]+)\)\s*;""",
    )
    private val SIMPLE_STRING_VAR_REGEX = Regex("""(?:var|let|const)\s+(_\w+)\s*=\s*(['"])([^'"]*)\2\s*;""")
    private val ASSIGNMENT_REGEX = Regex("""(__lx[VP]\.[a-z])\s*=\s*([^;]+);""")
    private val PARSE_INT_REGEX = Regex("""^parseInt\((.+),\s*10\)$""")
    private val JOIN_ARRAY_REGEX = Regex("""^\[(.+)]\.join\(['"]{2}\)$""")
    private val REVERSE_JOIN_REGEX = Regex("""^(_\w+)\.split\(['"]{2}\)\.reverse\(\)\.join\(['"]{2}\)$""")
    private val MF_KID_REGEX = Regex("""__lxMfkid\s*=\s*['"]([A-Za-z0-9_-]+)['"]""")
    private val HTML_MANIFEST_KID_REGEX = Regex(
        """(?:&quot;|")manifestKid(?:&quot;|")\s*:\s*(?:&quot;|")([A-Za-z0-9_-]+)(?:&quot;|")""",
    )
    private val BODY_CLOSE_REGEX = Regex("""</body>""", RegexOption.IGNORE_CASE)
    private val NATIVE_V262_MARKER = "__lxP".encodeToByteArray()

    data class ViewerParams(
        val mfKey: String,
        val tsAction: String?,
        val tsNonce: String?,
        val a: Int,
        val b: Int,
        val c: Int,
        val d: Int,
        val mfKid: String?,
    )

    data class ChapterRewriteResult(
        val html: String,
        val params: ViewerParams,
        val extraKids: Set<String>,
    )

    fun isLxMangaHost(host: String): Boolean = HOST_REGEX.matches(host)

    fun normalizeChapterUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return url
            .substringBefore('#')
            .substringBefore('?')
            .trimEnd('/')
            .takeIf { it.isNotEmpty() }
    }

    fun extractV262ViewerParams(html: String): ViewerParams? {
        if (html.contains("__lxMfkey")) return null

        var candidates = listOf(html)
        repeat(MAX_DECODE_DEPTH) {
            val next = mutableListOf<String>()
            for (text in candidates) {
                parsePreludeParams(text)?.let { return it }
                next.addAll(decodeHexPayloads(text))
            }
            if (next.isEmpty()) return null
            candidates = next
        }
        return null
    }

    fun extractManifestKidsFromHtml(html: String): Set<String> {
        return HTML_MANIFEST_KID_REGEX.findAll(html)
            .map { it.groupValues[1] }
            .toSet()
    }

    fun rewriteChapterHtml(html: String): ChapterRewriteResult? {
        val params = extractV262ViewerParams(html) ?: return null
        val script = buildString {
            append("<script>var __lxMfkey=\"")
            append(escapeJsString(params.mfKey))
            append("\";")
            if (params.tsAction != null) {
                append("var __lxTsAction=\"")
                append(escapeJsString(params.tsAction))
                append("\";")
            }
            if (params.tsNonce != null) {
                append("var __lxTsNonce=\"")
                append(escapeJsString(params.tsNonce))
                append("\";")
            }
            append("</script>")
        }

        val lastBodyClose = BODY_CLOSE_REGEX.findAll(html).lastOrNull()
        val rewritten = if (lastBodyClose != null) {
            buildString(html.length + script.length) {
                append(html, 0, lastBodyClose.range.first)
                append(script)
                append(html, lastBodyClose.range.first, html.length)
            }
        } else {
            html + script
        }

        return ChapterRewriteResult(
            html = rewritten,
            params = params,
            extraKids = extractManifestKidsFromHtml(html),
        )
    }

    fun decodePlainV26(b64: String, key: String): String? {
        if (b64.isBlank() || key.isEmpty()) return null
        val raw = b64.decodeBase64()?.toByteArray() ?: return null
        val keyBytes = key.encodeToByteArray()
        val out = ByteArray(raw.size) { i ->
            (raw[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        }
        return out.decodeToString()
    }

    fun encodePlainV26(plainUtf8: String, key: String): String {
        val plainBytes = plainUtf8.encodeToByteArray()
        val keyBytes = key.encodeToByteArray()
        require(keyBytes.isNotEmpty()) { "Key must not be empty" }
        val out = ByteArray(plainBytes.size) { i ->
            (plainBytes[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        }
        return ByteString.of(*out).base64()
    }

    fun decodeV262(b64: String, params: ViewerParams): String? {
        if (b64.isBlank() || params.mfKey.isEmpty()) return null
        val raw = b64.decodeBase64()?.toByteArray() ?: return null
        val keyBytes = params.mfKey.encodeToByteArray()
        val keyLen = keyBytes.size
        val a = if (params.a > 0) params.a else DEFAULT_A
        val b = if (params.b >= 0) params.b else DEFAULT_B
        val c = if (params.c > 0) params.c else DEFAULT_C
        val d = if (params.d >= 0) params.d else DEFAULT_D
        val out = ByteArray(raw.size) { i ->
            val keyByte = keyBytes[(i * a + b) % keyLen].toInt() and 0xFF
            val mask = (i * c + d) and 0xFF
            ((raw[i].toInt() and 0xFF) xor keyByte xor mask).toByte()
        }
        return out.decodeToString()
    }

    fun rewriteTokenResponse(body: String, params: ViewerParams): String {
        val root = try {
            Json.parseToJsonElement(body).jsonObject
        } catch (_: Exception) {
            return body
        }

        val isBot = (root["is_bot"] as? JsonPrimitive)?.booleanOrNull ?: false
        if (isBot) return body

        val existingActionToken = (root["action_token"] as? JsonPrimitive)?.contentOrNull
        if (!existingActionToken.isNullOrEmpty()) return body

        val encrypted = (root["e"] as? JsonPrimitive)?.contentOrNull ?: return body
        if (encrypted.isBlank()) return body

        // Leave response untouched if server already sent plain v26 payload.
        if (extractNonEmptyTokenField(decodePlainV26(encrypted, params.mfKey)) != null) {
            return body
        }

        val decrypted = decodeV262(encrypted, params) ?: return body
        val actionToken = extractNonEmptyTokenField(decrypted) ?: return body
        val reEncoded = encodePlainV26(decrypted, params.mfKey)

        val updated = LinkedHashMap(root)
        updated["action_token"] = JsonPrimitive(actionToken)
        updated["e"] = JsonPrimitive(reEncoded)
        return JsonObject(updated).toString()
    }

    fun rewriteLivewireResponse(body: String, params: ViewerParams): String {
        val root = try {
            Json.parseToJsonElement(body).jsonObject
        } catch (_: Exception) {
            return body
        }

        val effects = root["effects"] as? JsonObject ?: return body
        val dispatches = effects["dispatches"] as? JsonArray ?: return body

        var changed = false
        val updatedDispatches = dispatches.map { item ->
            val dispatch = item as? JsonObject ?: return@map item
            val event = (dispatch["event"] as? JsonPrimitive)?.contentOrNull
            if (event != "lx:srcs") return@map item

            val dataObj = dispatch["data"] as? JsonObject ?: return@map item
            val encrypted = (dataObj["data"] as? JsonPrimitive)?.contentOrNull ?: return@map item
            if (encrypted.isBlank()) return@map item

            // Leave untouched if already valid plain v26 manifest.
            if (isValidManifestJson(decodePlainV26(encrypted, params.mfKey))) {
                return@map item
            }

            val decrypted = decodeV262(encrypted, params) ?: return@map item
            if (!isValidManifestJson(decrypted)) return@map item

            changed = true
            val newData = LinkedHashMap(dataObj)
            newData["data"] = JsonPrimitive(encodePlainV26(decrypted, params.mfKey))
            val newDispatch = LinkedHashMap(dispatch)
            newDispatch["data"] = JsonObject(newData)
            JsonObject(newDispatch)
        }

        if (!changed) return body

        val newEffects = LinkedHashMap(effects)
        newEffects["dispatches"] = JsonArray(updatedDispatches)
        val newRoot = LinkedHashMap(root)
        newRoot["effects"] = JsonObject(newEffects)
        return JsonObject(newRoot).toString()
    }

    fun hasNativeV262Support(apkFile: File): Boolean {
        return try {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    val isDex = name == "classes.dex" || (name.startsWith("classes") && name.endsWith(".dex"))
                    if (!isDex) continue
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    if (containsBytes(bytes, NATIVE_V262_MARKER)) {
                        return true
                    }
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun parsePreludeParams(text: String): ViewerParams? {
        if (!text.contains("__lxV.m") && !text.contains("var __lxV")) return null

        val iifeIndex = text.indexOf("(function(){")
        val prelude = if (iifeIndex > 0) {
            text.substring(0, minOf(iifeIndex, MAX_PRELUDE_LENGTH))
        } else {
            text.take(MAX_PRELUDE_LENGTH)
        }

        val env = LinkedHashMap<String, String>()
        FROM_CHAR_CODE_REGEX.findAll(prelude).forEach { match ->
            val varName = match.groupValues[1]
            val decoded = buildString {
                for (token in match.groupValues[2].split(',')) {
                    val code = token.trim().toIntOrNull() ?: continue
                    append(code.toChar())
                }
            }
            env[varName] = decoded
        }
        SIMPLE_STRING_VAR_REGEX.findAll(prelude).forEach { match ->
            env.putIfAbsent(match.groupValues[1], match.groupValues[3])
        }

        val assignments = LinkedHashMap<String, String>()
        ASSIGNMENT_REGEX.findAll(prelude).forEach { match ->
            val key = match.groupValues[1]
            val value = evalJsExpr(match.groupValues[2], env) ?: return@forEach
            assignments[key] = value
        }

        val mfKey = assignments["__lxV.m"]?.takeIf { it.isNotBlank() } ?: return null
        val tsAction = assignments["__lxV.t"]?.takeIf { it.isNotBlank() }
        val tsNonce = assignments["__lxV.u"]?.takeIf { it.isNotBlank() }
        val a = assignments["__lxP.a"]?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_A
        val b = assignments["__lxP.b"]?.toIntOrNull()?.takeIf { it >= 0 } ?: DEFAULT_B
        val c = assignments["__lxP.c"]?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_C
        val d = assignments["__lxP.d"]?.toIntOrNull()?.takeIf { it >= 0 } ?: DEFAULT_D
        val mfKid = MF_KID_REGEX.find(prelude)?.groupValues?.get(1)

        return ViewerParams(
            mfKey = mfKey,
            tsAction = tsAction,
            tsNonce = tsNonce,
            a = a,
            b = b,
            c = c,
            d = d,
            mfKid = mfKid,
        )
    }

    private fun evalJsExpr(rawExpr: String, env: Map<String, String>): String? {
        val expr = rawExpr.trim()
        PARSE_INT_REGEX.matchEntire(expr)?.let { match ->
            return evalJsExpr(match.groupValues[1], env)?.trim()?.toIntOrNull()?.toString()
        }
        JOIN_ARRAY_REGEX.matchEntire(expr)?.let { match ->
            return buildString {
                for (part in match.groupValues[1].split(',')) {
                    append(evalJsExpr(part, env) ?: return null)
                }
            }
        }
        if ('+' in expr && !isQuotedString(expr)) {
            return buildString {
                for (part in expr.split('+')) {
                    append(evalJsExpr(part, env) ?: return null)
                }
            }
        }
        REVERSE_JOIN_REGEX.matchEntire(expr)?.let { match ->
            return env[match.groupValues[1]]?.reversed()
        }
        env[expr]?.let { return it }
        if (isQuotedString(expr)) {
            return expr.substring(1, expr.length - 1)
        }
        return expr.toIntOrNull()?.toString()
    }

    private fun isQuotedString(expr: String): Boolean {
        return expr.length >= 2 &&
            ((expr.startsWith('"') && expr.endsWith('"')) || (expr.startsWith('\'') && expr.endsWith('\'')))
    }

    private fun decodeHexPayloads(text: String): List<String> {
        val layers = mutableListOf<String>()
        var offset = 0
        while (true) {
            val match = ARRAY_START_REGEX.find(text, offset) ?: break
            val start = match.range.last + 1
            val end = text.indexOf(']', start)
            if (end < 0) break
            offset = end + 1
            val hex = extractHex(text, start, end) ?: continue
            decodeHexPayload(hex)?.let(layers::add)
        }
        return layers
    }

    private fun extractHex(text: String, start: Int, end: Int): String? {
        val firstQuote = text.indexOf('"', start)
        if (firstQuote < 0 || firstQuote >= end) return null
        val secondQuote = text.indexOf('"', firstQuote + 1)
        if (secondQuote < 0 || secondQuote >= end) return null
        if (secondQuote - firstQuote - 1 > MAX_DECOY_ELEMENT_LENGTH) return null

        val hex = buildString(end - start) {
            for (i in start until end) {
                when (val ch = text[i]) {
                    in '0'..'9', in 'a'..'f', in 'A'..'F' -> append(ch)
                    '"', ',', ' ', '\t', '\n', '\r' -> Unit
                    else -> return null
                }
            }
        }
        return hex.takeIf { it.length >= MIN_HEX_LENGTH }
    }

    private fun decodeHexPayload(hex: String): String? {
        if (hex.length < MIN_HEX_LENGTH || hex.length % 2 != 0) return null
        val bytes = ByteArray(hex.length / 2)
        for (i in bytes.indices) {
            val hi = hex[i * 2].digitToIntOrNull(16) ?: return null
            val lo = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            bytes[i] = ((hi shl 4) or lo).toByte()
        }
        val out = ByteArray(bytes.size - 32) { i ->
            (bytes[i + 32].toInt() xor bytes[i % 32].toInt()).toByte()
        }
        return out.decodeToString().takeIf { it.isNotBlank() }
    }

    private fun extractNonEmptyTokenField(jsonText: String?): String? {
        if (jsonText.isNullOrBlank()) return null
        return try {
            val obj = Json.parseToJsonElement(jsonText).jsonObject
            obj["at"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun isValidManifestJson(jsonText: String?): Boolean {
        if (jsonText.isNullOrBlank()) return false
        return try {
            Json.parseToJsonElement(jsonText).jsonObject["u"] is JsonArray
        } catch (_: Exception) {
            false
        }
    }

    private fun escapeJsString(value: String): String {
        return buildString(value.length) {
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    else -> append(ch)
                }
            }
        }
    }

    private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        val limit = haystack.size - needle.size
        var i = 0
        while (i <= limit) {
            if (haystack[i] == needle[0]) {
                var matched = true
                for (j in 1 until needle.size) {
                    if (haystack[i + j] != needle[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) return true
            }
            i++
        }
        return false
    }
}

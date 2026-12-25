package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.network.interceptor.LxMangaViewerInterceptor
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LxMangaViewerInterceptorTest {

    @TempDir
    lateinit var tempDir: File

    // Exact regexes used by Keiyoushi LxHentai v1.6.48
    private val lxMfKeyRegex = Regex("""__lxMfkey\s*=\s*"([^"]+)"""")
    private val lxTsActionRegex = Regex("""__lxTsAction\s*=\s*"([^"]+)"""")
    private val lxTsNonceRegex = Regex("""__lxTsNonce\s*=\s*"([^"]+)"""")

    @Test
    fun `decodes single-layer and double-layer hex preludes with all js expression variants`() {
        val mfKey = "vZpJUwzLSNC6IES1sF91zm6WXWdFw03bZ/POZgNQ/ts="
        val tsAction = "viewer_unlock"
        val tsNonce = "5d2c94c545d7ddf0a8f71e1db3c9520b"
        val mfKid = "c14bfa0899ebd9ff"
        val prelude = buildV262Prelude(mfKey, tsAction, tsNonce, 25, 54, 105, 6, mfKid)

        val singleLayerHtml = wrapHtmlWithHexLayers(prelude, layers = 1)
        val p1 = LxMangaViewerCompat.extractV262ViewerParams(singleLayerHtml)
        p1 shouldBe LxMangaViewerCompat.ViewerParams(mfKey, tsAction, tsNonce, 25, 54, 105, 6, mfKid)

        val doubleLayerHtml = wrapHtmlWithHexLayers(prelude, layers = 2)
        val p2 = LxMangaViewerCompat.extractV262ViewerParams(doubleLayerHtml)
        p2 shouldBe LxMangaViewerCompat.ViewerParams(mfKey, tsAction, tsNonce, 25, 54, 105, 6, mfKid)
    }

    @Test
    fun `full interceptor round-trip unlocks v26_2 chapter token and manifest for LxHentai v1_6_48`() {
        val interceptor = LxMangaViewerInterceptor()
        val mfKey = "h75qWuXluRu5Yl/EI6WA/gq3+8lgA0cXtcBXDRSxMhk="
        val tsAction = "viewer_unlock"
        val tsNonce = "011db7d3d5d0d10f48e12c1dc8ad0be6"
        val mfKid = "60e6448943650368"
        val a = 35
        val b = 1
        val c = 115
        val d = 38
        val chapterUrl = "https://lxmanga.top/truyen/sample-manga/chap-1"
        val prelude = buildV262Prelude(mfKey, tsAction, tsNonce, a, b, c, d, mfKid)
        val chapterHtml = wrapHtmlWithHexLayers(prelude, layers = 2, manifestKid = mfKid)

        // 1. Chapter HTML
        val chapterResp = interceptor.intercept(
            chainFor(
                Request.Builder().url(chapterUrl).get().build(),
                responseBody = chapterHtml,
                contentType = "text/html; charset=utf-8",
            ),
        )
        val rewrittenHtml = chapterResp.body.string()
        lxMfKeyRegex.find(rewrittenHtml)?.groupValues?.get(1) shouldBe mfKey
        lxTsActionRegex.find(rewrittenHtml)?.groupValues?.get(1) shouldBe tsAction
        lxTsNonceRegex.find(rewrittenHtml)?.groupValues?.get(1) shouldBe tsNonce

        // 2. /get_token
        val plainTokenJson = """{"at":"tok_secret_123","x":false}"""
        val encToken = encodeV262(plainTokenJson, mfKey, a, b, c, d)
        val tokenRespBody = """{"is_bot":false,"e":"$encToken"}"""
        val tokenResp = interceptor.intercept(
            chainFor(
                Request.Builder()
                    .url("https://lxmanga.top/get_token?kid=$mfKid")
                    .header("Referer", chapterUrl)
                    .get()
                    .build(),
                responseBody = tokenRespBody,
                contentType = "application/json",
            ),
        )
        val rewrittenToken = Json.parseToJsonElement(tokenResp.body.string()).jsonObject
        rewrittenToken["action_token"]?.jsonPrimitive?.content shouldBe "tok_secret_123"
        val decodedTokenByLegacy = decodePlainV26(rewrittenToken["e"]!!.jsonPrimitive.content, mfKey)
        Json.parseToJsonElement(decodedTokenByLegacy!!).jsonObject["at"]?.jsonPrimitive?.content shouldBe
            "tok_secret_123"

        // 3. /livewire/message/chapter-viewer-images
        val plainManifestJson =
            """{"u":["https://cdn.example/1.jpg","https://cdn.example/2.jpg"],"f":[0,1],"k":2,"n":"next","m":1}"""
        val encManifest = encodeV262(plainManifestJson, mfKey, a, b, c, d)
        val livewireRespBody =
            """{"effects":{"dispatches":[{"event":"lx:srcs","data":{"data":"$encManifest"}}]}}"""
        val livewireReqBody =
            """{"serverMemo":{"data":{"manifestKid":"$mfKid"}},"updates":[]}"""
                .toRequestBody("application/json".toMediaType())
        val livewireResp = interceptor.intercept(
            chainFor(
                Request.Builder()
                    .url("https://lxmanga.top/livewire/message/chapter-viewer-images")
                    .header("Referer", chapterUrl)
                    .post(livewireReqBody)
                    .build(),
                responseBody = livewireRespBody,
                contentType = "application/json",
            ),
        )
        val rewrittenLivewire = Json.parseToJsonElement(livewireResp.body.string()).jsonObject
        val legacyData = rewrittenLivewire["effects"]!!.jsonObject["dispatches"]!!
            .jsonArray[0].jsonObject["data"]!!.jsonObject["data"]!!.jsonPrimitive.content
        val decodedManifest = Json.parseToJsonElement(decodePlainV26(legacyData, mfKey)!!).jsonObject
        decodedManifest["u"]!!.jsonArray.map { it.jsonPrimitive.content } shouldBe
            listOf("https://cdn.example/1.jpg", "https://cdn.example/2.jpg")
        decodedManifest["f"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() } shouldBe listOf(0, 1)
        decodedManifest["k"]!!.jsonPrimitive.content.toInt() shouldBe 2
        decodedManifest["n"]!!.jsonPrimitive.content shouldBe "next"
        decodedManifest["m"]!!.jsonPrimitive.content.toInt() shouldBe 1
    }

    @Test
    fun `passes through when shouldShim is false, payload is already plain v26, or host is unrelated`() {
        val mfKey = "p2f7eG1ofIw5cigz0yWJU5y4L/SVum0ZqGMwseEikxk="
        val prelude = buildV262Prelude(mfKey, "viewer_unlock", "abc123", 37, 8, 85, 229, "kid1")
        val chapterHtml = wrapHtmlWithHexLayers(prelude, layers = 1)

        // shouldShim = false
        val disabledInterceptor = LxMangaViewerInterceptor(shouldShim = { false })
        val untouched = disabledInterceptor.intercept(
            chainFor(
                Request.Builder().url("https://lxmanga.top/truyen/foo/chap-1").get().build(),
                responseBody = chapterHtml,
                contentType = "text/html",
            ),
        ).body.string()
        untouched shouldBe chapterHtml

        // Already plain v26 token payload
        val enabledInterceptor = LxMangaViewerInterceptor()
        enabledInterceptor.intercept(
            chainFor(
                Request.Builder().url("https://lxmanga.top/truyen/foo/chap-1").get().build(),
                responseBody = chapterHtml,
                contentType = "text/html",
            ),
        )
        val alreadyPlainEnc = encodePlainV26("""{"at":"plain_tok"}""", mfKey)
        val plainBody = """{"is_bot":false,"e":"$alreadyPlainEnc"}"""
        enabledInterceptor.intercept(
            chainFor(
                Request.Builder().url("https://lxmanga.top/get_token?kid=kid1").get().build(),
                responseBody = plainBody,
                contentType = "application/json",
            ),
        ).body.string() shouldBe plainBody

        // Unrelated host
        val otherBody = """{"hello":"world"}"""
        enabledInterceptor.intercept(
            chainFor(
                Request.Builder().url("https://hitomi.la/truyen/foo/chap-1").get().build(),
                responseBody = otherBody,
                contentType = "text/html",
            ),
        ).body.string() shouldBe otherBody

        // Already contains __lxMfkey -> returns null
        LxMangaViewerCompat.extractV262ViewerParams("""<script>var __lxMfkey="old";</script>""") shouldBe null
        LxMangaViewerCompat.extractV262ViewerParams(chapterHtml) shouldNotBe null
    }

    @Test
    fun `hasNativeV262Support detects __lxP marker in apk dex entries`() {
        val legacyApk = File(tempDir, "legacy.apk")
        writeZipWithDex(legacyApk, "classes.dex", "str __lxMfkey __lxTsAction __lxTsNonce".encodeToByteArray())
        LxMangaViewerCompat.hasNativeV262Support(legacyApk) shouldBe false

        val modernApk = File(tempDir, "modern.apk")
        writeZipWithDex(modernApk, "classes2.dex", "str __lxV __lxP __lxMfkid".encodeToByteArray())
        LxMangaViewerCompat.hasNativeV262Support(modernApk) shouldBe true
    }

    private fun buildV262Prelude(
        mfKey: String,
        tsAction: String,
        tsNonce: String,
        a: Int,
        b: Int,
        c: Int,
        d: Int,
        mfKid: String,
    ): String {
        val m1 = mfKey.substring(0, 12)
        val m2 = mfKey.substring(12, 24).reversed()
        val m3 = mfKey.substring(24)
        val t1 = tsAction.substring(0, 5)
        val t2 = tsAction.substring(5)
        val u1 = tsNonce.substring(0, tsNonce.length / 2).reversed()
        val u2 = tsNonce.substring(tsNonce.length / 2)
        return buildString {
            appendLine("var __lxV={};")
            // Decoy variable ignored by parser
            appendLine("var _jdecoy=${fromCharCodeExpr("noise_ignored_decoy")};")
            appendLine("var _jm1=${fromCharCodeExpr(m1)};")
            appendLine("var _jm2=${fromCharCodeExpr(m2)};")
            appendLine("var _jm3=${fromCharCodeExpr(m3)};")
            appendLine("__lxV.m=[_jm1,_jm2.split('').reverse().join(''),_jm3].join('');")
            appendLine("var _jt1=${fromCharCodeExpr(t1)};")
            appendLine("var _jt2=${fromCharCodeExpr(t2)};")
            appendLine("__lxV.t=_jt1+_jt2;")
            appendLine("var _ju1=${fromCharCodeExpr(u1)};")
            appendLine("var _ju2=${fromCharCodeExpr(u2)};")
            appendLine("__lxV.u=[_ju1.split('').reverse().join(''),_ju2].join('');")
            appendLine("var __lxP={};")
            appendLine("var _ja=${fromCharCodeExpr(a.toString())};")
            appendLine("__lxP.a=parseInt([_ja].join(''),10);")
            appendLine("var _jb=${fromCharCodeExpr(b.toString())};")
            appendLine("__lxP.b=parseInt(_jb,10);")
            appendLine("var _jc=${fromCharCodeExpr(c.toString())};")
            appendLine("__lxP.c=parseInt(_jc,10);")
            appendLine("var _jd=${fromCharCodeExpr(d.toString())};")
            appendLine("__lxP.d=parseInt([_jd].join(''),10);")
            appendLine("""var __lxMfkid="$mfKid";""")
            appendLine("(function(){'use strict';})();")
        }
    }

    private fun fromCharCodeExpr(value: String): String {
        val codes = value.map { it.code }.joinToString(",")
        return "String.fromCharCode($codes)"
    }

    private fun wrapHtmlWithHexLayers(payload: String, layers: Int, manifestKid: String? = null): String {
        var scriptContent = payload
        repeat(layers) { layerIdx ->
            val hex = encodeHexXorLayer(scriptContent)
            val chunks = hex.chunked(50).joinToString(",") { "\"$it\"" }
            scriptContent = "var _l$layerIdx=[$chunks];"
        }
        val kidHtml = if (manifestKid != null) {
            """<div wire:initial-data="{&quot;fingerprint&quot;:""" +
                """{&quot;name&quot;:&quot;chapter-viewer-images&quot;},""" +
                """&quot;serverMemo&quot;:{&quot;data&quot;:""" +
                """{&quot;manifestKid&quot;:&quot;$manifestKid&quot;}}}"></div>"""
        } else {
            ""
        }
        return "<!DOCTYPE html><html><body>$kidHtml<script>$scriptContent</script></body></html>"
    }

    private fun encodeHexXorLayer(plain: String): String {
        val plainBytes = plain.encodeToByteArray()
        val key = ByteArray(32) { (it * 7 + 13).toByte() }
        val enc = ByteArray(32 + plainBytes.size)
        key.copyInto(enc)
        for (i in plainBytes.indices) {
            enc[32 + i] = (plainBytes[i].toInt() xor key[i % 32].toInt()).toByte()
        }
        return enc.joinToString("") { "%02x".format(it) }
    }

    private fun encodeV262(plain: String, key: String, a: Int, b: Int, c: Int, d: Int): String {
        val raw = plain.encodeToByteArray()
        val keyBytes = key.encodeToByteArray()
        val out = ByteArray(raw.size) { i ->
            val k = keyBytes[(i * a + b) % keyBytes.size].toInt() and 0xFF
            val m = (i * c + d) and 0xFF
            ((raw[i].toInt() and 0xFF) xor k xor m).toByte()
        }
        return ByteString.of(*out).base64()
    }

    private fun encodePlainV26(plain: String, key: String): String {
        return LxMangaViewerCompat.encodePlainV26(plain, key)
    }

    private fun decodePlainV26(b64: String, key: String): String? {
        val raw = b64.decodeBase64()?.toByteArray() ?: return null
        val keyBytes = key.encodeToByteArray()
        return ByteArray(raw.size) { i ->
            (raw[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        }.decodeToString()
    }

    private fun chainFor(request: Request, responseBody: String, contentType: String): Interceptor.Chain {
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns request
        every { chain.proceed(request) } answers {
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(responseBody.toResponseBody(contentType.toMediaType()))
                .build()
        }
        return chain
    }

    private fun writeZipWithDex(target: File, entryName: String, content: ByteArray) {
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            zos.putNextEntry(ZipEntry(entryName))
            zos.write(content)
            zos.closeEntry()
        }
    }
}

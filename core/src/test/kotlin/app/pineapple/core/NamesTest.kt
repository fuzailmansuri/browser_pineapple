package app.pineapple.core

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test

class NamesTest {
    private val endings = mapOf("application/zip" to "zip", "application/pdf" to "pdf", "text/html" to "html", "application/octet-stream" to "bin")
    private fun name(url: String, disposition: String? = null, type: String = "application/octet-stream") = Names.of(url, disposition, type, endings::get)

    @Test fun aZipSentAsSomeBytesStaysAZip() {
        assertEquals("app.zip", name("https://a.org/x/app.zip"))
        assertEquals("app.zip", name("https://a.org/x/app.zip?token=1.2#top"))
        assertEquals("mod.zip", name("https://cdn.a.org/8f3c", "attachment; filename=mod.zip"))
        assertEquals("mod.zip", name("https://cdn.a.org/8f3c", "attachment; filename=\"mod.zip\"; size=3", "binary/octet-stream"))
        assertEquals("tool.apk", name("https://a.org/tool.apk", type = "application/zip"))
    }

    @Test fun theTypeHelpsOnlyWhereTheNameSaysNothing() {
        assertEquals("report.pdf", name("https://a.org/report", type = "application/pdf"))
        assertEquals("get.zip", name("https://a.org/get.php?id=4", type = "application/zip"))
        assertEquals("tool-1.2.zip", name("https://a.org/tool-1.2", type = "application/zip"))
        assertEquals("8f3c", name("https://a.org/8f3c"))
        assertEquals("Download", name("blob:https://a.org/1b-2c"))
        assertEquals("Download.pdf", name("https://a.org/", type = "application/pdf"))
    }

    @Test fun namesInEveryAlphabet() {
        assertEquals("फोटो.zip", name("https://a.org/x", "attachment; filename=\"f.zip\"; filename*=UTF-8''%E0%A4%AB%E0%A5%8B%E0%A4%9F%E0%A5%8B.zip"))
        assertEquals("my file+1.zip", name("https://a.org/my%20file+1.zip"))
        assertEquals("a \"b\".zip", name("https://a.org/x", "attachment; filename=\"a \\\"b\\\".zip\""))
        assertEquals("passwd", name("https://a.org/x", "attachment; filename=\"../../etc/passwd\""))
    }

    @Test fun theBeginningTells() {
        assertEquals("zip", Names.look("PK\u0003\u0004\u0014abc.txt".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("apk", Names.look("PK\u0003\u0004\u0014AndroidManifest.xml".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("pdf", Names.look("%PDF-1.7".toByteArray()))
        assertNull(Names.look("hello".toByteArray()))
        assertNull(Names.look(ByteArray(0)))
    }
}

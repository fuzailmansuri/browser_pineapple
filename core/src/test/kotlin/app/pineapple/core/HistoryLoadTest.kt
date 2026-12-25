package app.pineapple.core

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull

/** The app never calls `remove`, so the release build deletes it, and the library has to load all the same. */
class HistoryLoadTest {
    /** `History` with its `remove` under another name, and a library of its own, as one can't be loaded twice. */
    private class Shrunk : ClassLoader(History::class.java.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name != "app.pineapple.core.History" && !name.startsWith("app.pineapple.core.History$")) return super.loadClass(name, resolve)
            findLoadedClass(name)?.let { return it }
            val bytes = getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
            val shrunk = bytes.toString(Charsets.ISO_8859_1).replace("\u0000\u0006remove", "\u0000\u0006absent").toByteArray(Charsets.ISO_8859_1)
            return defineClass(name, shrunk, 0, shrunk.size)
        }

        override fun findLibrary(name: String): String {
            val file = System.mapLibraryName(name)
            val built = System.getProperty("java.library.path").split(File.pathSeparator).map { File(it, file) }.first { it.exists() }
            val copy = Files.createTempDirectory("pineapple").toFile().apply { deleteOnExit() }.resolve(file)
            return built.copyTo(copy).apply { deleteOnExit() }.path
        }
    }

    @Test fun withoutRemove() {
        val companion = Shrunk().loadClass("app.pineapple.core.History").getField("Companion").get(null)
        val h = assertNotNull(companion.javaClass.getMethod("open").invoke(companion), "the library did not load")
        h.javaClass.getMethod("put", Long::class.java, Visit::class.java).invoke(h, 7L, Visit("https://a.b/", "page", 1, 0))
        val rank = h.javaClass.getMethod("rank", String::class.java, Long::class.java, Int::class.java)
        assertContentEquals(longArrayOf(7), rank.invoke(h, "page", 0L, 6) as LongArray)
    }
}

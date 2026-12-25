package app.pineapple

import app.pineapple.core.Vault
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The app's whole private folder, minus what it can rebuild, as one locked file. */
object Backup {
    private val PARTS = listOf("files", "databases", "shared_prefs")
    // pilot.xml holds keys only this phone can unlock.
    private val SKIP = setOf("cache2", "startupCache", "shader-cache", "Crash Reports", "crashes", "minidumps", "saved-telemetry-pings", "datareporting", "lock", ".parentlock", "profileInstalled", "pilot.xml")
    private const val MARK = "pineapple-backup-1"

    fun write(data: File, out: OutputStream, password: CharArray) = ZipOutputStream(Vault.lock(out, password)).use { zip ->
        zip.putNextEntry(ZipEntry(MARK)); zip.closeEntry()
        PARTS.map { File(data, it) }.filter { it.isDirectory }.forEach { root ->
            root.walkTopDown().onEnter { it.name !in SKIP }.filter { it.isFile && it.name !in SKIP }.forEach { f ->
                zip.putNextEntry(ZipEntry(f.relativeTo(data).invariantSeparatorsPath).apply { time = f.lastModified() })
                f.inputStream().use { it.copyTo(zip, 1 shl 16) }
                zip.closeEntry()
            }
        }
    }

    /** Unpacks and checks everything first; what is there now is only replaced once that has worked. */
    fun restore(data: File, input: InputStream, password: CharArray) {
        val fresh = File(data, "restoring").apply { deleteRecursively(); mkdirs() }
        val old = File(data, "replaced").apply { deleteRecursively(); mkdirs() }
        try {
            val root = fresh.canonicalPath + File.separator
            var marked = false
            val source = Vault.unlock(input, password)
            ZipInputStream(source).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name == MARK) { marked = true; continue }
                    val f = File(fresh, e.name)
                    if (!f.canonicalPath.startsWith(root) || e.name.substringBefore('/') !in PARTS) throw IOException("This backup is damaged")
                    if (e.isDirectory) continue
                    f.parentFile!!.mkdirs()
                    f.outputStream().use { zip.copyTo(it, 1 shl 16) }
                }
                // Read to the very end, so a backup that was cut short is refused.
                val rest = ByteArray(1 shl 16); while (source.read(rest) >= 0) Unit
            }
            if (!marked) throw IOException("This isn't a Pineapple backup")
            val moved = ArrayList<String>()
            try {
                PARTS.forEach { p ->
                    val now = File(data, p)
                    if (now.exists()) { if (!now.renameTo(File(old, p))) throw IOException("Couldn't replace the current data. Nothing was changed."); moved += p }
                    val new = File(fresh, p)
                    if (new.exists() && !new.renameTo(now)) throw IOException("Couldn't replace the current data. Nothing was changed.")
                }
            } catch (e: IOException) { moved.forEach { File(data, it).deleteRecursively(); File(old, it).renameTo(File(data, it)) }; throw e }
        } finally { fresh.deleteRecursively(); old.deleteRecursively() }
    }
}

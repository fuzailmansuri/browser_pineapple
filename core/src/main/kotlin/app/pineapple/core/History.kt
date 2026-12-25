package app.pineapple.core

/** Every visited page, searched in native code (`native/`) on each key typed. Kotlin only passes strings in and row numbers out. */
class History private constructor(private var index: Long) : AutoCloseable {
    @Synchronized fun put(id: Long, v: Visit) { if (index != 0L) put(index, id, v.url, v.title, v.count, v.last) }
    @Synchronized fun remove(id: Long) { if (index != 0L) remove(index, id) }
    /** Row numbers of the best matches, in the order of [Suggest.rank]. Null, from then on, once the native index has failed. */
    @Synchronized fun rank(query: String, now: Long, limit: Int = 6): LongArray? = if (index == 0L) LongArray(0) else rank(index, query, now, limit)
    @Synchronized override fun close() { if (index != 0L) { free(index); index = 0 } }

    companion object {
        private val loaded by lazy { runCatching { System.loadLibrary("pineapple") }.isSuccess }
        /** Null where the library is missing or fails; [Suggest.rank] then covers recent pages. */
        fun open(): History? = (if (loaded) create() else 0).takeIf { it != 0L }?.let(::History)

        @JvmStatic private external fun create(): Long
        @JvmStatic private external fun free(index: Long)
        @JvmStatic private external fun put(index: Long, id: Long, url: String, title: String, count: Int, last: Long)
        @JvmStatic private external fun remove(index: Long, id: Long)
        @JvmStatic private external fun rank(index: Long, query: String, now: Long, limit: Int): LongArray?
    }
}

package app.pineapple.core

object Uploads {
    /** What the file picker should list for a page's `accept`. It only understands types, so extensions are turned into types. */
    fun pickerTypes(accept: List<String>, typeOf: (String) -> String?): List<String> {
        val types = accept.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.map { if ('/' in it) it else typeOf(it.removePrefix(".")) }
        // One kind the phone doesn't know would be hidden by listing the others, so everything is listed.
        return if (types.isEmpty() || null in types) listOf("*/*") else types.filterNotNull().distinct()
    }

    /** Whether a page that asks for a capture can be answered by the camera. */
    fun camera(types: List<String>) = types.isNotEmpty() && (types.all { it.startsWith("image/") } || types.all { it.startsWith("video/") })
}

package app.pineapple.core

/** What a download may do next. Nothing here touches Android, so it can be tested. */
object Queue {
    const val LIMIT = 3
    enum class Stage { WAITING, RUNNING, PAUSED, FAILED, DONE }
    enum class Move { BEGIN, PAUSE, RESUME, FAIL, FINISH, APP_CLOSED }

    /** The stage after [move], or null if that is not allowed from [from]. */
    fun next(from: Stage, move: Move): Stage? {
        val live = from == Stage.WAITING || from == Stage.RUNNING
        return when (move) {
            Move.BEGIN -> Stage.RUNNING.takeIf { from == Stage.WAITING }
            Move.PAUSE -> Stage.PAUSED.takeIf { live }
            Move.RESUME -> Stage.WAITING.takeIf { from == Stage.PAUSED || from == Stage.FAILED }
            Move.FAIL -> Stage.FAILED.takeIf { live }
            Move.FINISH -> Stage.DONE.takeIf { from == Stage.RUNNING }
            // Nothing is downloading after a restart, and nothing starts again without a tap.
            Move.APP_CLOSED -> if (live) Stage.PAUSED else from
        }
    }

    /** Which of the waiting ones to start now, given oldest first. [busy] ones still hold a thread, even when paused. */
    fun <T> toStart(all: List<T>, stage: (T) -> Stage, busy: (T) -> Boolean, limit: Int = LIMIT): List<T> =
        all.filter { stage(it) == Stage.WAITING && !busy(it) }.take((limit - all.count(busy)).coerceAtLeast(0))
}

/** Continuing a half-finished download, and what the server's answer means. */
object Resume {
    enum class Verdict {
        /** Write what comes after what is already there. */
        APPEND,
        /** Everything was already there. */
        COMPLETE,
        /** The server sends the whole file again: it can't continue. */
        WHOLE,
        CHANGED, LOGIN, EXPIRED, REFUSED,
    }

    /** What proves the file is still the same one: a strong ETag, else the date. */
    fun validator(etag: String?, modified: String?): String? = etag?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("W/") } ?: modified?.trim()?.ifEmpty { null }

    /** Whether it is worth offering to continue. A compressed answer counts other bytes than the file has. */
    fun possible(url: String, etag: String?, modified: String?, acceptRanges: String?, encoding: String?) =
        url.startsWith("http", true) && validator(etag, modified) != null && !acceptRanges.equals("none", true) && (encoding == null || encoding.equals("identity", true))

    fun headers(done: Long, etag: String?, modified: String?): Map<String, String> = buildMap {
        put("Accept-Encoding", "identity")
        val v = validator(etag, modified)
        // Never a range without a check: two different files would be glued together.
        if (done > 0 && v != null) { put("Range", "bytes=$done-"); put("If-Range", v) }
    }

    private val RANGE = Regex("""bytes\s+(?:(\d+)-\d+|\*)/(\d+|\*)""", RegexOption.IGNORE_CASE)

    /** [asked] is the byte asked to continue from, 0 for the whole file. [total] is what was said before, or -1. */
    fun judge(asked: Long, status: Int, contentRange: String?, etag: String?, sentEtag: String?, total: Long, contentType: String?, wanted: String): Verdict {
        val range = contentRange?.let(RANGE::find)
        val from = range?.groupValues?.get(1)?.toLongOrNull()
        val all = range?.groupValues?.get(2)?.toLongOrNull()
        return when {
            status == 401 || status == 407 -> Verdict.LOGIN
            status == 403 || status == 404 || status == 410 -> Verdict.EXPIRED
            status == 416 -> if (all == asked) Verdict.COMPLETE else Verdict.CHANGED
            status !in 200..299 -> Verdict.REFUSED
            // A sign-in page where the file should be.
            contentType?.trim()?.startsWith("text/html", true) == true && !wanted.startsWith("text/html", true) && status != 206 -> Verdict.LOGIN
            status != 206 -> if (asked > 0) Verdict.WHOLE else Verdict.APPEND
            asked == 0L -> Verdict.APPEND
            from != asked || total > 0 && all != null && all != total -> Verdict.CHANGED
            sentEtag != null && etag != null && !sentEtag.startsWith("W/") && etag != sentEtag -> Verdict.CHANGED
            else -> Verdict.APPEND
        }
    }

    /** What the row says. */
    fun words(v: Verdict, status: Int) = when (v) {
        Verdict.WHOLE -> "The site can't continue this download"
        Verdict.CHANGED -> "The file on the site has changed"
        Verdict.LOGIN -> "The site asks you to sign in. Download it again from its page"
        Verdict.EXPIRED -> "The link has expired. Download it again from its page"
        else -> "The site refused the download ($status)"
    }

    /** Why the bytes stopped. */
    fun failure(message: String?, online: Boolean, free: Long, needed: Long) = when {
        needed > 0 && free < needed || message?.contains("ENOSPC") == true || message?.contains("No space left") == true -> NO_SPACE
        !online -> "No internet connection"
        else -> "The connection dropped"
    }
    const val NO_SPACE = "Not enough space on the phone"
}

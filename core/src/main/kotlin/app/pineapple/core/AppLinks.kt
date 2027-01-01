package app.pineapple.core

/** A tap in a page and what may follow it: a sign-in often goes through a few addresses before it reaches its app. */
data class Trail(val origin: String, val at: Long) {
    /** A server's redirect may take a while. A script moving on by itself counts only right after the tap, or it could be an advert. */
    fun follows(redirect: Boolean, now: Long) = now - at <= if (redirect) 10_000 else 2_000
}

object AppLinks {
    enum class Do {
        /** Let the page load. */
        LOAD,
        /** Let the page load and offer the app beside it. */
        OFFER,
        /** Open the app without asking: the person's own tap led here. */
        OPEN,
        /** Ask before leaving. */
        ASK,
        /** Nothing: a page may not open apps by itself. */
        DROP,
    }

    /** [tapped] is the tapped address itself, [after] a redirect that follows a tap, [again] an app opened for this a moment ago. */
    fun decide(web: Boolean, tapped: Boolean, after: Boolean, private: Boolean, on: Boolean, sameSite: Boolean, again: Boolean): Do = if (web) when {
        !on || again || sameSite -> Do.LOAD
        after -> if (private) Do.OFFER else Do.OPEN
        tapped -> Do.OFFER
        else -> Do.LOAD
    } else when {
        again -> Do.DROP
        after && on && !private -> Do.OPEN
        after || tapped -> Do.ASK
        else -> Do.DROP
    }

    /** Errs towards "same": that only ever means staying in the browser. */
    fun sameSite(a: String, b: String): Boolean {
        fun end(h: String) = h.split('.').takeLast(2).joinToString(".")
        return a.isNotEmpty() && b.isNotEmpty() && end(a) == end(b)
    }
}

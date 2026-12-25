# Tor inside private tabs

The user asked for a way to hide their address that needs no paid servers. Tor's own library runs inside the app only while it is wanted, and the page helper's proxy rule sends private tabs, and only those, to it, with a separate path for each tab. The rule closes before Tor starts, so a private page waits or fails and never goes out in the open. Calls, name look-ups and direct fallback around a proxy are turned off in the engine at the same time. The HDR player makes its own connections, so it stays off there.

This is not Tor Browser: pages can still tell phones apart by their features. The app says so where it is turned on.

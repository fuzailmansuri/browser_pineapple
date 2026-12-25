# Glass draws the page inside the app

Normally the engine draws pages straight to the screen, where the app can't see them. The Glass look bends the live page behind it, so there the engine draws into the app's own picture instead. That costs some battery and speed, which is why Material stays the default and Settings says so.

The lens is one shader of our own: a domed edge, Snell's law for where the light lands, slightly different for each color, and highlights that follow the phone's tilt. Several panes share one shape, so they can run together like drops. Bending needs Android 13; Android 12 gets blur, older phones and people who ask for high-contrast text get a nearly solid pane. Text never sits on glass over glass, and the page never changes size when the bar shrinks.

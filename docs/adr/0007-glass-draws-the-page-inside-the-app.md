# Glass draws the page inside the app

Normally the engine draws pages straight to the screen, where the app can't see them. The Glass look bends the live page behind it, so there the engine draws into the app's own picture instead. That costs some battery and speed, which is why Material stays the default and Settings says so.

The lens is one shader of our own: a domed edge, Snell's law for where the light lands, slightly different for each color, and highlights that follow the phone's tilt. Several panes share one shape, so they can run together like drops. Bending needs Android 13; Android 12 gets blur, older phones and people who ask for high-contrast text get a nearly solid pane. Text never sits on glass over glass, and the page never changes size when the bar shrinks.

## Changed in 0.11.0: less work for the graphics chip

The first version worked out every dot of every pane at full size, and drew a blurred shadow, each frame. On a phone that dropped frames. Now the blur and the bend are worked out on a small copy of the page (a third to half the width) and enlarged, since they are soft anyway. Only the thin bright rim is drawn at full size. The shadow is a few rings.

On Android 12 and later the app also watches how long the graphics chip takes. If too many frames come close to being late, the glass uses fewer dots, and if that isn't enough it becomes a solid tinted pane until the app restarts. A faster language would not help: this time is spent on the graphics chip, not on the processor.

## Changed in 0.11.1: sheets slide over one picture

A sheet used to blur and bend half the screen again on every frame of its slide. Now the page behind it is blurred once, in its place, and the sheet moves over that picture. The bend at a sheet's edge is gone; under that much blur and tint it could not be seen. The bar still bends light.

## Changed in 0.13.0: the page is no longer drawn inside the app

Every version above made each frame of a scrolling page a frame of the whole app: draw the page into the app, copy it, blur it, bend it. Making that cheaper never made it smooth. Now the engine draws the page straight to the screen in both looks, and scrolling costs the app nothing. The glass looks at small copies of the page, which the graphics chip makes: the part behind the bar at up to 30 times a second while the page moves, all of it when the page rests or a sheet opens.

What this gives up: while a page scrolls, what is seen *through* the glass is up to about a thirtieth of a second behind and moves at 30 steps a second, not at the screen's rate. Protected video can't be copied, so glass over it shows the last picture it had.

package app.pineapple.core

/** Only a picture wider than it is tall turns the screen. Unknown sizes leave it alone. */
fun turnsToLandscape(width: Long, height: Long) = width > 0 && height > 0 && width > height

/** HDR is said only when the file carries it (a gain map, PQ or HLG) and this screen can show it. */
fun showsHdr(gainmap: Boolean, pqOrHlg: Boolean, screenHdr: Boolean) = screenHdr && (gainmap || pqOrHlg)

/** Yellows and their close neighbours, which the player never wears. */
fun yellowish(hue: Float, saturation: Float) = saturation > 0.25f && hue in 35f..95f

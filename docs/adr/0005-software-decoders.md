# Software decoders for formats a phone lacks

Phones differ in what they decode: many lack AV1, MPEG-2, Dolby or DTS sound. The Player carries FFmpeg decoders, through nextlib, and uses them only when the phone has none for a format or its own fails. They cost several megabytes of download, use more battery and lose HDR, so the phone's decoder always goes first and software-decoded video is never labeled HDR. Pages themselves still depend on what the engine supports. nextlib is GPL 3.0, as Pineapple is, and its version must match media3's.

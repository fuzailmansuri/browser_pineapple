# Speed: what was found

From twelve separate looks at the code, the engine, rivals and Blood, on 0.7.0. **Measured** means timed on a computer, not a phone. **Sourced** comes from documentation or code. **Estimate** is a judgment.

## Done in 0.8.0, by effect

| Change | Effect | Basis |
| --- | --- | --- |
| Tabs stay awake when you leave the app | No reload on return | Sourced: Android's "background" signal was read as "low memory" |
| Switching to an awake tab shows its last picture | No blank frame | Sourced |
| Search bar laid out once, then moved | No layout on each keyboard frame | Sourced |
| History search skips pages that can't reach the top | `https`: 12-18.7 to 1.4-3.7 ms. `y`: 5.8-7.8 to 1.4-1.9 ms | Measured, 244,873 random searches equal |
| Index for recent visits | 21 to 4.8 ms | Measured |
| Forgetting one page no longer rebuilds the search | About 180 ms saved | Measured |
| Highlight effect tables | 52-59 to 14 ms | Measured |
| Saved tabs read when needed; previews loaded in two steps | Less work at launch | Sourced |
| Pages say which files matter most | Faster first view on some sites | Sourced; size unknown |

## Not done

| Idea | Why not |
| --- | --- |
| Connect ahead to likely sites | Perhaps 100-300 ms per new site (estimate), but tells other sites you were near them. uBlock Origin turns it off. Owner's decision. |
| Swap uBlock Origin for a native blocker | It takes 3.6 microseconds a request (measured). Nothing to win. |
| Blood for the history search | Slower than Rust in 4 of 6 searches (measured, emulated phone processor). See [the decision](adr/0004-history-search-stays-in-rust.md). |
| Another engine | See [the decision](adr/0001-geckoview-not-webview.md). |
| Start uBlock Origin's saved filters sooner | It would mean changing its official build. |

Chrome's real leads are loading the next page ahead of time, scrolling response and script speed. Those live in the engine.

## Not known

No figure from a phone: launch, scrolling, page loads or memory. An emulator can't stand in for one.

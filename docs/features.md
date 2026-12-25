# Feature register

Every feature is registered here before it is built, after being questioned with the `grilling` method. A feature is done when each edge case has a test, a check on the engine, or an honest "not checked".

**Checked by:** `T` unit or screen test (named), `E` seen on the real engine in an emulator, `P` needs a real phone, `-` not checked.

## Questions every feature must answer

1. Private Tab: does it save, fetch or show anything about one?
2. Process killed halfway: what is lost?
3. No network, slow network, or a server that never answers?
4. Very long, empty, right-to-left or odd text?
5. Rotation, split screen, large text, screen reader?
6. A hostile page: can it trigger, spoof or read this?
7. What does it cost at start-up, per page and in memory?
8. How is it turned off, and what happens to its data then?

## Built

| Feature | Edge cases | Checked by |
| --- | --- | --- |
| Private tabs | Cookies kept from other tabs; reload keeps its own | E |
| | Hidden from screenshots | E |
| | Locks when leaving; phone without a screen lock is not locked | T `privateLockHidesEverything`; second part - |
| | Burn after time away | T `privateTabsAreSeparate` for the timing rule; the burn itself - |
| | Clipboard wiped only if copied from a private tab | - |
| | Never reopened by "reopen closed tab" | T `closedTabsReopenButPrivateOnesNever` |
| | Never put to sleep, so many of them cost memory | - |
| Held page | Next page slow, cancelled load, blank first page | T `oldPageStaysUntilTheNextHasContent`; E for the ordinary case |
| Pull to reload | Short page, long page, small pull ignored | E |
| Add-ons | GitHub link without `.xpi`, look-alike address, plain http refused | T `addonsAndLater`; install from GitHub E |
| | Install from Mozilla's site; unsigned file; add-on settings page | - |
| | Private tab: file is saved, not installed | - |
| Read later | Empty or private page not saved; same page saved once | T `addonsAndLater`, `later` |
| | Broken list file | T for a missing file only |
| Favorites | Rename, move to front, remove | T `favoriteEdits` |
| Reader | Long page; phone with no speech voice | T `reader`; voice - |
| Translation | Language not supported, download fails, page changes midway | - |
| Site settings | Delete one site's data | T `site` (screen only) |
| Search suggestions | Bad answer from the server; never from a private tab | T `answersFromTheWeb` |
| Closing tabs | Undo, second touch during a swipe, pinned tabs stay | T `swipeInTheTabListSurvivesAnotherTouch`, `clearAllKeepsPinnedAndGoesHome` |
| Backup | Wrong password, damaged or foreign file | T `backupBringsEverythingBackAndRefusesBadFiles`, `vaultRoundTripAndTampering` |
| Save as PDF | Short page | E |
| | Very long page, storage full | - |
| HDR player | Which formats count as HDR | T `manifestKeepsHdrOnly`, `tenBit`; brightness P |
| Updates | Version order; offline; no release published yet | T `answersFromTheWeb` for order; rest - |

## Being questioned

Filled from the research in progress.

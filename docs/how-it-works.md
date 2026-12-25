# How it works

The words here are explained in the [glossary](../GLOSSARY.md); the rules for changing any of it are in [AGENTS.md](../AGENTS.md).

```mermaid
flowchart LR
  UI["ui/<br>Compose screens"] --> B["Browser<br>all state"]
  B --> E["Engine<br>GeckoView, uBlock Origin, helper"]
  B --> S["Store<br>tabs file, history database"]
  S --> N["native/<br>history search, Rust"]
  B --> P["hdr/<br>player and downloads"]
  B & S & P --> C["core/<br>plain Kotlin, no Android"]
```

The screens only read `Browser`; only `Browser` touches engine sessions.

## When a page opens

1. A link is tapped. `Tab.hold` takes a picture of the page being left and keeps it on top.
2. The engine loads the next page underneath. uBlock Origin has already been waiting since launch, so nothing gets through before it.
3. When the engine reports something to show, the picture fades. If the next page redirects first, the picture stays. If nothing comes, a time limit lets it go.

Switching to a tab works the same way with the tab's last picture, because a page's surface is blank for a moment when it changes hands.

## When Pilot takes a step

1. The page helper lists what can be used and seen on the page, and marks private fields.
2. The chosen model gets the goal, the steps so far and that list, and names one step.
3. `PilotRules` in `core/` lets it pass, asks the user, hands it to the user, or refuses. The model has no say in this.
4. The helper checks that the control is still what the user agreed to, shows the pointer, and uses it.

## When a key is typed

1. The search bar was laid out once, for where the keyboard ends up, and moved there with it.
2. The whole history sits in one block of text in Rust. One pass finds every match; matches that can't reach the top are dropped before their score is worked out.
3. Kotlin gets row numbers back and reads those rows from the database.

## Memory

Four to ten tabs stay awake, depending on the phone's memory; the rest are asleep and return where they were. A tab that is playing sound is never put to sleep. When Android asks for memory the three most recent stay; when it is urgent, only the one on screen.

## Starting

The opening screen stays until the engine has started, then fades into the last page's picture. Page states are read only when their tab wakes. Pictures beyond the first few load once the first page has had its time. The engine's `omni.ja` is stored uncompressed in the APK, because Gecko otherwise unpacks it at every start.

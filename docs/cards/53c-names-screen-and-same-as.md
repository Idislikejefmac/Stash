# 53c · The Names screen, with "Same as…" for a name heard two ways

**Status: written 2026-12-25, built on the PC 2026-12-26 (see the end), not installed. Its wording was approved 2026-12-26 (the owner: "yes all", D107).** This is part C of card [53](53-walks-questions-names.md), changed by [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F9, and with its wording written out as card 53 asked. [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 7. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

**Buildable tonight on the PC with nothing sent: yes.** No database version change (`subject.merged_into_id`, `subject.kinds`, `kinds_by` and `revision` are all there).
**Needs from the owner:** the wording at the end; a phone check after the install.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Sonnet |
| Depends on | 51, 53 A and B |
| Needs the phone | For the last check |
| Sends anything | No |

## Goal

He can see every place and thing Stash knows by name, say what kind each is, and tell Stash that two names are the same one ("garden eight" and "Garden Gate"), so that a question by either finds the notes of both. Nothing is joined without him, and every join can be undone.

## Why "Same as…" was added

Speech-to-text writes one shop two or three ways. A plural or possessive ending ("finches", "Finch's") is being put right in the walk itself (the fix after card 58's first run, 2026-12-25): that needs no join. A mishearing of more than that ("garden eight") is never matched by code, and should not be. The walks already treat a name merged into another as that other (`NameRow.rootId`, `AskRepository.placeAndThingNames`), and a new note that says a merged name is filed under the kept one (`SubjectResolver.resolve`). But no screen sets `merged_into_id`. D39 stays: names are never merged silently.

## Scope

**1. The screen (`ui/NamesScreen.kt`, words in `domain/NamesWords.kt`, data through a new `NamesRepository`).** Opened from Settings and from Lists. Places first, then things; inside each, grouped by main kind, then "No kind yet". Private names are not listed. A name merged into another is not a row of its own: it is shown under the kept name.

**2. A name's page.**

- Kinds: tick up to three (`NameKind.MAX`), the first ticked is the main one. Saving sets `kinds_by = OWNER`, so a later filing never changes them, and writes a `revision` (new `RevisionKind.KINDS_SET`, `subject_id`, old and new lists).
- Under the kinds, who set them.
- "Same as…": a list of the other names of the same sort (place with place, thing with thing). First those that sound alike or are a letter apart (`SoundKey.sameName` and the walk's `oneApart`, moved to a shared place), then all others by name, with a field to type in. Not offered: Private names, and names already under this one.
- Choosing one asks once (sentence below). Yes: this name's `merged_into_id` becomes the chosen name's root; names already under this one now lead to that root too. If the kept name has no kinds and this one has, the kept name takes them. A `revision` is written (`RevisionKind.MERGED`, which exists; `subject_id` this name, new value the kept name's id).
- A loop cannot be made: the chosen name is replaced by its root, and a name cannot be put under itself.

**3. Undo.** The kept name's page lists "Also said as" with each name under it and a "Separate" button: `merged_into_id` back to null, a `revision` (new `RevisionKind.SEPARATED`). Kinds the kept name took stay. A snackbar "Undo" after "Same as…" does the same.

**4. Look-alikes, offered and never done.** When two names not yet joined sound alike or are a letter apart, the top of the Names screen shows one line with a count; it opens the pairs, each with "Same" and "Different". "Different" is remembered as a `revision` (new `RevisionKind.NAMES_DIFFERENT`, the two ids), so the pair is not offered again. No offer anywhere else, no notification.

**5. Under an answer.** "Counted as grocery stores: Finch's, Halloran's." (built in part A) gains "Change", which opens the Names screen. Nothing else in an answer changes: a question by either spelling already reads both through `rootId`.

**6. What follows a join without more code, to be tested:** walks by either name; the place of a to-do (card 59's card reads the root); backup and restore (`backup/Merge.kt` maps `merged_into_id`); the list of kinds on the root.

## Out of scope

People (no kinds, and joining two people is another matter: D39); correcting the act, thing or place of one filed item (the other half of the old part C: its own card when wanted); joining by a model; Private names on this screen.

## Acceptance checks

- Unit, new `NamesRepositoryTest`: kinds set and kept through a later filing of the same name; join; join of a name that already has names under it; a loop refused; kinds taken only when the kept name has none; Separate restores the answers of before; every action writes its `revision`; a Private name is never listed or offered.
- Unit, `WalksTest` and `AskLookupsTest`, invented notes: purchases filed at "garden eight" and at "Garden Gate", which no likeness finds (card 58's `s30`); before the join, asking about Garden Gate gives only its own; after it, asking by either gives the newest of both and the things of the same day; after Separate, as before. The same with two names a letter apart, where before the join the other is at most a line under the answer.
- Unit: look-alike pairs: found, not found for Private names, gone after "Different".
- Robolectric, new `NamesScreenTest`: the groups, the page, 200% text, 56 dp, TalkBack labels on the ticks.
- `BackupModelTest`: a join survives backup and restore.
- Both gates: no bar moves.
- Phone (lead, with the owner): the screen opens with real names, which are his to look at and are not written down by the lead; one join and its Separate.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Screen title; the rows in Settings and Lists | "Names" |
| Sections | "Places", "Things" |
| Group with no kind | "No kind yet" |
| Who set the kinds | "set by the model", "set by you" |
| Kinds page heading | "What is Finch's? Tick up to three." |
| Kinds of places | Store, Grocery store, Hardware store, Pharmacy, Clothing store, Electronics store, General store, Pet store, Restaurant or cafe, Gas station, Doctor or clinic, Service (bank, post office, garage, gym), Travel (hotel, airport, station), Outdoors, Town or region, Home or work |
| Kinds of things | Food, Drink, Medicine, Household, Tool, Clothing, Electronics, Document, Vehicle, Furniture or appliance, Plant or garden, Book, film or music |
| Button on a name's page | "Same as…" |
| Above the list | "Which name is this the same as?" |
| The question | "Count "garden eight" and "Garden Gate" as the same place? Your notes keep the words you said." with "Yes, the same" and "Cancel" |
| After it | "Joined with Garden Gate." with "Undo" |
| On the kept name's page | "Also said as: garden eight" with "Separate" |
| After Separate | "Separated." |
| Top of the screen, look-alikes | "2 names look alike. Check" |
| A pair | ""Dunmore's" and "Dunmoor's"" with "Same" and "Different" |
| Under an answer | "Change" after the existing "Counted as …" line |

## Risks

- Joining two different places that sound alike (two shops with near names) makes "last time at" answer with the wrong one. That is why it is never automatic, why the question names both, and why Separate exists.
- The kept name's spelling is the one shown in answers. He chooses it by which name he opens "Same as…" from (the one opened goes under the one picked); the question's wording must make that plain on the phone check.

## What was built, and what differs

Built 2026-12-26 on the PC. Not installed, nothing sent. No database version change; three new `RevisionKind` values (`KINDS_SET`, `SEPARATED`, `NAMES_DIFFERENT`). Unit tests: 1643 run, 0 failed, 2 skipped (28 new; before: 1615). Both gates unchanged: old corpus A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0; spoken group A 12, B 2, C 1, N 0, P 1, M 1, W 0, I 0; filed replay A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0, 0 requests not recorded. `assembleDebug` builds.

| What | Where |
| --- | --- |
| Data: kinds, join, Separate, Different, which names are shown | `data/NamesRepository.kt`, two queries in `data/Daos.kt` |
| Grouping, the order of "Same as…", look-alike pairs | `domain/NameBook.kt`, `domain/NameLikeness.kt` (the likeness moved out of `ask/Walk.kt`) |
| Words | `domain/NamesWords.kt` |
| Screen | `ui/NamesScreen.kt`; opened from Settings, Lists and "Change" under an answer |
| Walks of a joined thing | `ask/Walk.kt` |
| Restore | `backup/Merge.kt` |

**Differs from the card, or settles what it left open**

- **A joined thing needed a change in the walks.** Places already followed `rootId`; things did not. A walk now takes every name joined with the thing asked, in filed items and in the words of notes not yet sorted.
- **A name that only Private notes say is not listed**, offered or changed, besides the names marked Private: listing it would show what such a note says.
- **Restore** also re-points the second name inside a "Same as…" or "Different" revision when the other phone holds that name under another id.
- **Separate and Undo** put back under a name whatever had come with it into a later join.
- **Kinds are saved at each tick**; there is no Save button.
- **In a look-alike pair** the name used by more items is kept (then the older); the first name in the question goes under the second.
- **Choosing a name that is under another** means the one it is under, as the card says.
- The kept name takes the other's kinds whenever it has none, also when he had unticked them all.

**Limits**

- A note made while two names are joined is filed under the kept name, and stays there after Separate.
- Only the walks and the "While you're out" card read a join. Plain search and the other question shapes still take each spelling by itself.
- Just after a join, a new note at the same outing can count as a new place and show the outing card once more.

### Every sentence (OWNER REVIEW)

| Words | Where it shows |
| --- | --- |
| "Names" | Screen title; the rows in Settings and Lists |
| "Places", "Things" | Sections of the screen |
| "No kind yet" | Group heading |
| "set by the model", "set by you" | A name's page, under the kinds |
| "What is Finch's? Tick up to three." | Heading of a name's page |
| The 16 kinds of places and 12 of things, as listed below under New wording | Ticks, group headings |
| "Same as…" | Button on a name's page |
| "Which name is this the same as?" | Above the list to choose from |
| "Count "garden eight" and "Garden Gate" as the same place? Your notes keep the words you said." | The question |
| "Yes, the same", "Cancel" | Its two buttons |
| "Joined with Garden Gate.", "Undo" | Snackbar after it |
| "Also said as: garden eight", "Separate" | The kept name's page (the first also under the name in the list) |
| "Separated." | Snackbar |
| "2 names look alike. Check" | Top of the screen |
| ""Dunmore's" and "Dunmoor's"", "Same", "Different" | A pair |
| "Change" | Under an answer with a "Counted as …" line |

Added wording (not in the card's list):

| Words | Where it shows |
| --- | --- |
| "Count "syrup" and "maple syrup" as the same thing? Your notes keep the words you said." | The question, for things |
| "Back" | Bottom of every Names page |
| "No names yet." | The screen with no names |
| "No other names." | "Same as…" with nothing to offer, or nothing matching what was typed |

### Phone checks (one step each)

1. Open Settings and tap "Names".
2. Read whether places and things are grouped as you would expect.
3. Open one place and tick its kind.
4. Go Back, then open a name that was heard wrong and tap "Same as…".
5. Choose the right name and read the question: is it clear which spelling is kept?
6. Tap "Yes, the same", then "Undo".
7. Join them again, then ask when you were last there, by the wrong spelling.
8. On the kept name's page, tap "Separate".
9. If the top line says names look alike, open it and answer one pair.
10. Ask about a kind of store and tap "Change" under the answer.

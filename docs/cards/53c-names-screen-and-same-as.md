# 53c · The Names screen, with "Same as…" for a name heard two ways

**Status: written 2026-12-25, not built.** This is part C of card [53](53-walks-questions-names.md), changed by [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F9, and with its wording written out as card 53 asked. [KINDS_DESIGN.md](../KINDS_DESIGN.md) section 7. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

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

(For the builder.)

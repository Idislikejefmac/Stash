# 50 · Earlier notes: ten to judge, then the rest

**Status: written 2026-12-23, not built.** Step 2, slice 7 (list in [44](44-filer-reply-shape.md)). Design section 4.5.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Sonnet; Opus for the pipeline part |
| Depends on | 49 |
| Needs the phone | Yes, with the owner |
| Sends anything | Only after the owner taps, with card 49's switch on: first ten notes, then, after a second tap that shows the count and cost, the rest |

## Goal

The notes already on the phone are filed by the model only when the owner asks: ten first, shown side by side with what the phone had, then the rest for a stated price. Nothing he has touched is changed, and old notes do not change each other.

## Scope

### A. Which notes (`data/EarlierNotes.kt`)

1. **Eligible:** a note that could be sent (not Private, not naming a Private subject, has words of its own, not in the bin), has no current extraction by `anthropic-filer-*`, and has **no pinned record** (anything the owner or a later note acted on is kept as it is). Counted separately for the screen: Private, pinned, and "put back" (item 6).
2. **The queue** is a small preferences file of capture ids (it must outlive the worker). Queued notes are set to `PENDING`; the ordinary pipeline files them. An id leaves the queue when its note is stored as filed, or gives up.

### B. Filing an earlier note differently (`pipeline/`, `data/ExtractionRunner.kt`)

3. For a queued note the request carries **no related items**, and any link in the reply is dropped: a note from March must not close a to-do from December.
4. `TaskHook` skips its close-by-speaking step for a queued note (folding a repeated to-do into the open one stays). A to-do first found in an earlier note is created **quiet** (shown under To do, no nudge), so filing 500 old notes cannot start a wave of reminders.
5. At most 25 model requests in one pass; `PassResult.moreWaiting` makes the worker run again. The spend limit, retry and off-switch rules are the pipeline's own: at the limit the queue waits, and the screen says so.

### C. Screen (Settings, under card 49's switch; shown only while that switch is on)

6. **First tap** queues the ten newest eligible notes. When they are done, each is shown: his words, "The phone had" (kind and title of each record before) and "The model has" (type, topic, title of each item now). Each has **Put it back**, which files that note again by the phone's rules (`ExtractionRunner.runLocal`) and remembers not to offer it again.
7. **Then** the offer: how many are left, the estimated cost (the ten's measured mean cost times the number left, rounded up to a cent), how much of the month's limit remains, and the two counts of notes left out. One button files the rest; one says not now. If the estimate is above what remains, the screen says filing will stop at the limit and can be continued next month.
8. While it runs: "Sorted 120 of 480", a **Stop** button (empties the queue; what is filed stays filed), and the waiting reason if it is waiting. When done: the count, the real cost, and how many were put back.
9. A line links to the existing phone-number review screen when notes are still Private only for a phone number (the rule before D90).
10. `Dbg`: counts and codes only. No note text in any log or preference.

## Out of scope

Filing Private notes by any route. Applying links among earlier notes. Filing again a note the model already filed (a new instruction version would need its own decision and price).

## Acceptance checks

- Unit: eligibility, each exclusion and its count; the ten newest; a queued note's request has no related items and its links are dropped; a pinned note is never queued and its records are identical afterwards.
- Unit: an earlier "I changed the furnace filter" does not close a newer to-do; a to-do found in an earlier note is quiet and plans no nudge; folding still works.
- Unit: the queue survives a new `Container`; the 25-a-pass limit and `moreWaiting`; Stop; the limit reached mid-way; the switch turned off mid-way (queued notes settle by the rules, nothing more is posted).
- Unit: Put it back restores the rules' records and the note is not offered again; the cost estimate from the ten's token counts.
- Unit, screen (Robolectric): each state of items 6 to 8; hidden while the switch is off.
- All existing tests; the scorecard gate.
- Phone, with the owner, one step at a time: safety copy; ten; the owner judges them on his own screen (the lead never reads them: counts and `Dbg` codes only); then the rest or not, as he chooses. Log the counts and the cost.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Entry | "Sort earlier notes" |
| Before the first tap | "Your earlier notes were sorted by the phone. The model can sort them again. Start with ten and see what you think. This sends those ten notes." · button "Sort ten notes" |
| The ten | "The phone had: *…*" · "The model has: *…*" · button "Put it back" |
| The offer | "480 more notes can be sorted. About $0.25. You have about $1.60 left this month." · "Left out: 12 Private notes, and 30 notes you have changed, which stay as they are." · buttons "Sort the rest" / "Not now" |
| Over the limit | "This is more than is left this month. Sorting will stop at the limit; you can carry on next month." |
| Running, done | "Sorted 120 of 480." · "Stop" · "Done. 480 notes sorted for about $0.22. 3 put back." |
| Review link | "Some notes are Private only because they hold a phone number. Review them" |
| Under the offer | "Earlier notes are sorted one at a time. Sorting them does not tick off or change other notes." |

## Risks

- The model will file some old notes as to-dos that the phone's rules missed; quiet keeps them from nagging, but To do may grow. The ten show the owner what to expect before he pays for the rest.
- With no related items, old pairs ("put the passport in the safe", then "moved it to the desk") are linked only by the phone's own placement rule, as today.
- The lead cannot check the ten by reading them (the notes are the owner's); the owner's judgement is the check.

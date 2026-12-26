# 50 · Earlier notes: ten to judge, then the rest

**Status: written 2026-12-23, revised 2026-12-25, built on the PC 2026-12-26 (both passes, reviewed; see the end), not installed. Its wording and its two choices were approved 2026-12-26 (the owner: "yes all", D107); see "After the owner's yes" at the end.** Step 2, slice 7 (list in [44](44-filer-reply-shape.md)). Design section 4.5. Read [00-READ-FIRST.md](00-READ-FIRST.md), card [49](49-filer-switch-and-wording.md) with its "What was built", and [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md) F5 first.

| | |
| --- | --- |
| Size | Medium to large: two passes (see "Parts and order") |
| Suggested builder | Sonnet; Opus for the pipeline part |
| Depends on | 49. Card 58's set, if wired, gives one of the checks |
| Needs the phone | Not to build. Yes, with the owner, to use |
| Sends anything | The builder sends nothing: every test uses a pretend service. On the phone, only after the owner taps, with card 49's switch on (it stays off by default) |

## What changed on 2026-12-25, and why

The first version filed each earlier note alone: no related items, every link dropped, the ten newest first. The audit found that the owner's own example would then lose its shop: the last trip is two notes a quarter of an hour apart, and the second, which lists the most things, names no shop.

| Change | Where below | Why |
| --- | --- | --- |
| Within a batch, oldest first | item 5 | The earlier note's filed item, with its place, must be there when the next one is filed |
| A queued note is sent with related items from the three hours before it only, and of the reply's links only `adds_to` is kept | item 3 | A place is carried from "I'm at the shop" to "also got milk". Nothing is closed or corrected, as before |
| A batch is never cut inside a run of notes made within three hours of each other | item 6 | Same reason, at the edge of the ten |
| "Sort again", with its price, for notes the model sorted under an older instruction | items 11, 12 | The instruction will change (card 52b). All the owner's notes cost about 8 cents to sort, so "once only" is not needed |
| How card 49's "only notes made after the switch came on" is lifted | item 4 | Card 49 left it to this card |
| The lead may look at the ten | Acceptance checks, Risks | The owner allowed work with the real notes on 2026-12-25 |

Everything not marked "changed" or "new" stands as written on 2026-12-23.

## Goal

The notes already on the phone are filed by the model only when the owner asks: ten first, shown side by side with what the phone had, then the rest for a stated price. Nothing he has touched is changed. Old notes do not close or correct each other; a note said minutes after another may take its place from it.

## Scope

### A. Which notes (`data/EarlierNotes.kt`)

1. **Eligible:** a note that could be sent (not Private, not naming a Private subject, has words of its own, not in the bin), has no current extraction by `anthropic-filer-*`, and has **no pinned record** (anything the owner or a later note acted on is kept as it is). Counted separately for the screen: Private, pinned, and "put back" (item 7).
2. **The queue** is a small preferences file of capture ids (it must outlive the worker). Queued notes are set to `PENDING`; the ordinary pipeline files them. An id leaves the queue when its note is stored as filed, or gives up. The queue is not part of a backup; a restore, and turning card 49's switch off, empty it.

### B. Filing an earlier note differently (`pipeline/`, `data/ExtractionRunner.kt`)

3. **Related items (changed).** For a queued note, `ExtractionRunner.forSending` offers only items of notes made in the three hours before it (`RelatedPicker.RECENT_MS`): up to `MAX_RECENT`, newest first, and from a note with several items the one that says a place, as `RelatedPicker` does for new notes. No items found by word search, no open to-dos. Of the links in the reply, only `adds_to` is kept; `finishes` and `corrects` are set to null before the records are stored. `FilingHook` then carries the place as it does today (`RecordLinks.carryPlace`: only a place he said, only within three hours, never to or from a to-do). A new note's request is built exactly as today, so the saved scorecard recording still replays.
4. **How card 49's rule is lifted (new).** Today `ExtractionPipeline.readOne` leaves a note to the rules when `capture.createdAt < sendFrom()`. `sendFrom` (`settings.filingFrom`) stays as it is. The pipeline gains one parameter, `asked: suspend (captureId: String) -> Boolean`, default never, which `Container` supplies from `EarlierNotes`. The test becomes: rules only, when `from == null`, or when the note is older than `from` and `asked` says no. `asked` is true for:
   - an id that is in the queue;
   - a note that already has an extraction by `anthropic-filer-*`, current or replaced, so that a note the owner had sorted is not thrown back to the rules when he corrects a word in it or taps "Read it again" (OWNER REVIEW: see the last row of the wording table).

   Every other gate still stands for such a note: `MODEL_FILING` on, its moment known (`from != null`; turning the switch off forgets it), `Sensitivity.sendable` (never a Private note), a key, a network, room under the limit, and `GatedPoster` with `Outbound.EXTRACT_NOTE`. An id enters the queue only from the buttons of part C. The main screen's waiting line (card 49) keeps counting new notes only.
5. **Oldest first (changed).** `captures.toRead()` already reads oldest first; a test pins that a batch is filed in that order across passes. At most 25 model requests in one pass; `PassResult.moreWaiting` makes the worker run again. The spend limit, retry and off-switch rules are the pipeline's own: at the limit the queue waits, and the screen says so.
6. `TaskHook` skips its close-by-speaking step for a queued note (folding a repeated to-do into the open one stays). A to-do first found in an earlier note is created **quiet** (shown under To do, no nudge), so filing old notes cannot start a wave of reminders.

### C. Screen (Settings, under card 49's switch; shown only while that switch is on)

7. **First tap** queues a first batch: the ten newest eligible notes, **and (changed)** each older eligible note made within three hours of the oldest one taken, repeated until there is none, so that a trip said in several notes is never cut in two. The button shows the real number. When they are done, each is shown: his words, "The phone had" (kind and title of each record before) and "The model has" (type, topic, title of each item now, and "at *place*" where a place was said or carried). Each has **Put it back**, which files that note again by the phone's rules (`ExtractionRunner.runLocal`) and remembers not to offer it again.
8. **Then** the offer: how many are left, the estimated cost (the first batch's measured mean cost times the number left, rounded up to a cent), how much of the month's limit remains, and the two counts of notes left out. One button files the rest; one says not now. If the estimate is above what remains, the screen says filing will stop at the limit and can be continued next month.
9. While it runs: "Sorted 120 of 480", the waiting reason if it is waiting (card 49's own four reasons), and a **Stop** button (empties the queue; what is filed stays filed; a note still waiting is settled by the rules). When done: the count, the real cost, and how many were put back.
10. A line links to the existing phone-number review screen when notes are still Private only for a phone number (the rule before D90).
11. **Sort again (new).** Offered when at least one note's current extraction is by `anthropic-filer-*` with a version other than `FilerScript.VERSION`, has no pinned record, and was not put back. The line shows the count, the estimated cost (the mean cost of the notes the model has sorted, from their stored token counts; with none, $0.00065 a note) and what is left this month. One button queues them all; they are filed by items 3 to 6, oldest first, with the same progress, Stop and done lines. No "ten first" here: the owner has already judged the model's sorting.
12. **A note being sorted again keeps the model's earlier records until a new reply is stored (new).** While it waits (no network, the limit), and when the new try fails, gives up or comes back with no items, nothing is stored for it. Today the pipeline stores the rules' result in each of those cases (`readOne`: `waitingForNetwork`, `hostedFailure`, `NO_ITEMS`), which is right for a new note and would here replace the model's filing with a poorer one.
13. `Dbg`: counts and codes only. No note text in any log or preference.

## Parts and order

Two passes. Each ends with all unit tests and both gates passing, and a commit.

| Pass | Part | Builder | Holds |
| --- | --- | --- | --- |
| 1 | 1 | Sonnet | `data/EarlierNotes.kt`: items 1, 2, the batch of item 7, the eligibility of item 11, the cost estimates. Pure and repository code, with its tests |
| 1 | 2 | Opus | The pipeline: items 3 to 6 and 12, `Container` wiring, turning the switch off. Tests with a pretend service |
| 2 | 3 | Sonnet | The screen, items 7 to 11 and 13; the words (`domain/FilingWords.kt`, `ExplanationTexts.FILING_SENDS`); the documents below |
| after | 4 | Lead, with the owner | Safety copy, install with the owner's yes, the first batch, the rest. Not part of the build |

After pass 1 nothing can be queued on a phone, since no button exists: it is safe to stop there.

## Out of scope

Filing Private notes by any route. Links among earlier notes other than `adds_to` within three hours **(changed)**. Letting a carried place head an answer (card 62). Raising the limit of eight things (card 52b). Any change to how a new note's related items are chosen.

## Acceptance checks

- Unit, `EarlierNotesTest`: eligibility, each exclusion and its count; the first batch is the ten newest, extended back over notes within three hours (eleven notes when the tenth and eleventh are ten minutes apart; ten when they are a day apart); a pinned note is never queued and its records are identical afterwards; the queue survives a new `Container`.
- Unit, pipeline (pretend service; beside `FilerPipelineTest`): a queued note older than `filingFrom` is sent once; the same note not queued is not; with the switch off, or no key, or the note Private, a queued note is not sent and is settled by the rules.
- Unit: a queued note's request holds only related items from the three hours before it, and no open to-do from elsewhere. A reply's `finishes` or `corrects` link is not stored; its `adds_to` is.
- Unit, **the continuation**: "I'm at Costco getting paper towels" and, twelve minutes later, "and also the big bag of rice", both filed by the rules first, then queued together. The first is requested first; the second ends with its place from the earlier note (`PlaceFrom.EARLIER_NOTE`). Queued in the other order by hand, the same.
- Unit: an earlier "I changed the furnace filter" does not close a newer to-do; a to-do found in an earlier note is quiet and plans no nudge; folding still works. An earlier "put the passport in the safe", filed again, stays replaced by the newer "moved it to the desk": "Where is my passport" answers as before.
- Unit: a note the model filed, read again after a corrected word, is sent again though it is older than `filingFrom`; one the model never filed is not.
- Unit: the 25-a-pass limit and `moreWaiting`; Stop; the limit reached mid-way; the switch turned off mid-way (queued notes settle by the rules, nothing more is posted, the queue is empty).
- Unit: Put it back restores the rules' records and the note is not offered again; a later note that took its place from the note put back is left with no carried place, or with the place the rules' record says, and never points at a record that is gone. The cost estimate from the first batch's token counts.
- Unit, Sort again: offered only when the version differs; counts and estimate; pinned and put-back notes left out. A note being sorted again has the same records as before, by the model, in each of: no network, the limit reached, a failed try, a reply with no items, Stop, the switch turned off.
- Unit, with card 58's set if it is wired: its 46 notes saved with filing off, then the switch on and every eligible note queued, with card 58's pretend service: `s20` and `s38` have their place from the earlier note, no to-do changed state, and the requests went oldest note first.
- Unit, screen (Robolectric): each state of items 7 to 11; hidden while the switch is off.
- All existing tests; `:app:understandingGate`; and `:app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json` with no `recording` failure (a new note's request has not changed).
- `FilerOffByDefaultTest` passes unchanged: with no stored value for the switch, nothing is posted whatever is in the queue.
- Phone, with the owner, one step at a time: safety copy; the first batch; the owner judges it on his own screen, and **(changed)** the lead may read the same notes over adb to check places and things, keeping every word out of logs, documents and commits; then the rest or not, as he chooses. Log the counts and the cost.

## New wording (OWNER REVIEW)

None of this card's wording has been approved. Rows marked "same" are as written on 2026-12-23. Numbers are examples; "1 note" forms follow each plural.

| Where | Words | |
| --- | --- | --- |
| Entry | "Sort earlier notes" | same |
| Before the first tap | "Your earlier notes were sorted by the phone. The model can sort them again. Start with the newest few and see what you think. This sends those 12 notes." · button "Sort 12 notes" | changed: the number is the real one |
| Nothing to sort | "There are no earlier notes to sort." | new |
| The first batch | "The phone had: *…*" · "The model has: *…*" · button "Put it back" · after the tap: "Put back." | "Put back." is new |
| The offer | "480 more notes can be sorted. About $0.25. You have about $1.60 left this month." · "Left out: 12 Private notes, and 30 notes you have changed, which stay as they are." · buttons "Sort the rest" / "Not now" | same |
| Under the offer | "Earlier notes are sorted oldest first. A note made within three hours of another can take its place from it, as new notes do. Sorting them does not tick off or correct other notes." | changed |
| Over the limit | "This is more than is left this month. Sorting will stop at the limit; you can carry on next month." | same |
| Running | "Sorted 120 of 480." · "Sorted 120 of 480. Waiting (no network)." with card 49's other three reasons · "Stop" | the waiting form is new |
| Done, stopped | "Done. 480 notes sorted for about $0.22. 3 put back." · "Stopped. 120 notes sorted for about $0.06." | "Stopped" is new |
| Review link | "Some notes are Private only because they hold a phone number. Review them" | same |
| Sort again | "The way notes are sorted has changed. 118 notes the model sorted before can be sorted again. About $0.08. You have about $1.60 left this month." · "Left out: 6 notes you have changed, which stay as they are." · buttons "Sort again" / "Not now" | new |
| Sort again, running and done | "Sorted again 40 of 118." · "Done. 118 notes sorted again for about $0.08." | new |
| Card 49's "what it sends", which is also the "Sorting a note" row of "What leaves my phone" (`ExplanationTexts.FILING_SENDS`; approved on 2026-12-25 in its present form, so this is a change to approved words) | "The words of each new note, the day you made it, your word list, and up to ten of your earlier notes that look related (your words and their dates). An earlier note goes the same way only when you ask for earlier notes to be sorted, with up to three notes from the three hours before it. Never a Private note, never audio, pictures or your location. Numbers of six or more digits are blanked first." | changed: the second sentence is new |
| A choice for the owner, not a sentence on the screen | A note the model has sorted before is sent again when you correct a word in it or tap "Read it again". If the answer is no, such a note goes back to the phone's own sorting and is offered under "Sort earlier notes" again | new; suggested: yes |

## What "What leaves my phone" and `docs/PRIVACY.md` must then say

In the same change as part 3:

- **"What leaves my phone"**: no new row. An earlier note is one "Sorting a note" request and is counted in that row's number for the month. The row's sentence is the changed `FILING_SENDS` above.
- **`docs/PRIVACY.md`, "What does leave, and when", item 2.** Replace "Only notes made after you turn the switch on are sent, even if an older one is read again." with: "Notes made before you turned the switch on are sent only when you tap "Sort 12 notes", "Sort the rest" or "Sort again" under "Sort earlier notes". Each goes in its own request: its words, the day it was made, your word list, and up to three items from notes of the three hours before it. No other earlier notes and no open to-dos go with it. A note sorted this way is sent again if you later correct a word in it or have it read again. Turning the switch off stops the sorting at once and forgets what was still waiting."
- **`docs/PRIVACY.md`, "The prototype today"**, the "What is sent" row: add "Earlier notes are sent only on the owner's taps under "Sort earlier notes" *(card 50)*."
- **`docs/EXPLANATION_CARDS.md`**: the changed "what it sends" sentence and the new sentences of the table above.
- If the owner answers no to the last row of the wording table, the sentence "A note sorted this way is sent again ..." is left out, and so is the second case of item 4.

## Risks

- The model will file some old notes as to-dos that the phone's rules missed; quiet keeps them from nagging, but To do may grow. The first batch shows the owner what to expect before he pays for the rest.
- Old pairs more than three hours apart ("put the passport in the safe", then "moved it to the desk") are linked only by the phone's own placement rule, as today.
- **(changed)** An `adds_to` link is the model's judgement. A wrong one gives a note a place it was not said at; the place is marked as carried, the walks say "Probably at ..." and never lead with it (until card 62), and Put it back undoes it.
- **(changed)** The lead may now read the first batch. The owner's own screen stays the main check; what the lead reads goes into no file.
- The second case of item 4 widens what card 49 built by one case. It is listed for the owner as a choice and is easy to leave out.

## What was built, and what differs

### Pass 1, part 1 (2026-12-25, PC only; nothing sent, nothing installed)

| What | Where |
| --- | --- |
| Eligibility and counts (item 1; item 11) | `data/EarlierNotes.kt`: `unsorted()`, `sortedUnderAnOlderInstruction()`, each an `EarlierSurvey` (notes oldest first; Private, pinned, put back) |
| Queue (item 2) | `CaptureIdList`, `PrefsCaptureIdList`, `MemoryCaptureIdList`; `queueFirst/Rest/Again`, `queued`, `isQueued`, `leave`, `emptyQueue`, `rememberPutBack` |
| First batch (item 7) and sums (items 8, 11) | `EarlierRules` (pure); `meanNoteNanos(ids)` |
| Tests | `EarlierNotesTest`, 8 new; no other test changed |

Results: 1505 unit tests, 0 failed, 2 skipped; ordinary gate and the filed gate pass with unchanged totals, 0 requests not recorded. No database change.

Differences and choices:

- No schema, pipeline, `Container`, screen or wording change. Nothing constructs `EarlierNotes` yet, so nothing can be queued.
- Each left-out note is counted once: Private, then put back, then pinned. Notes already queued are neither offered nor counted.
- With no measured cost, the first batch's estimate also uses $0.00065 a note.
- `rememberPutBack` only remembers; filing the note again by the rules is not built.
- Item 1 as written also offers a new note that is still waiting for the model (no filer extraction yet). Queued, it would get the three-hour related items only.

For part 2, which must not assume:

- `Container` must make the two lists (preferences files of their own, so not in a backup), empty the queue on restore and on the switch off, and supply `asked`.
- An id leaves the queue only by `leave`. A queued note that is then binned, purged, made Private or pinned stays in the queue until the pipeline takes it out; a pinned one with unchanged words is marked done without a read.
- `emptyQueue` touches no note. A model-filed note left PENDING or RETRY by Stop would be true for `asked`'s second case and be sent again: item 12's Stop case needs it settled (for example marked done when its current extraction is the model's and the words are unchanged).
- Queueing does not ask the worker to run.
- For part 3: the ids of the first batch are returned by `queueFirst` and stored nowhere.

### Pass 1, part 2 (2026-12-26, PC only; nothing sent, nothing installed)

| What | Where |
| --- | --- |
| Which notes go (item 4) | `EarlierQueue` in `pipeline/ExtractionPipeline.kt` (default: no notes); `EarlierNotes` is it |
| Related items, links, quiet to-dos (items 3, 6) | `ExtractionRunner.readWith(earlier = true)`; `RelatedPicker.recentOnly` |
| No finishing (item 6) | `AfterProjection.afterEarlier`, overridden by `TaskHook` |
| 25 a pass, `moreWaiting` (item 5) | `ExtractionPipeline.MAX_REQUESTS`; `ExtractionWorker` |
| The earlier sorting stays (item 12) | `ExtractionPipeline.keeps`, `ExtractionRunner.Outcome.Kept` |
| Wiring, the switch turned off, a restore | `Container.earlierNotes`, `Settings.onFilingOff`, `EarlierNotes.stop`, `forgetAfterRestore` |

**The owner's choice (item 4, second case): `EarlierNotes.RESEND_SORTED_NOTES`, set to `false`** (set to `true` 2026-12-26 on his yes). Both settings are tested.

Results: 1527 unit tests, 0 failed, 2 skipped (22 more than part 1: `EarlierPipelineTest` 16, `EarlierContainerTest` 2, `EarlierSpokenTest` 1, `EarlierNotesTest` 3 more; no test of another card changed). Both gates pass with unchanged totals; 0 requests not recorded. No database change. The item 12 test was seen to fail first.

**Stop.** `emptyQueue()` is now `stop()`: it sends nothing more and moves the queue to a second list. The next pass marks each of those notes done with the sorting it has, before the question of sending is asked. So it holds with the owner's choice set either way. The switch turned off does the same, also when it is turned on again before a pass.

Differences and choices:

- A new note still waiting for the model is not offered as an earlier note (lead's ruling; changes part 1).
- Item 12 is wider than written. A queued note keeps the **rules'** sorting too when the model gives nothing: reading it again by the rules would start its reminders afresh. A **new** note the model sorted also keeps that sorting when it is read again and the model cannot. A sorting that quotes words no longer in the note is not kept.
- While offline or at the limit a queued note stays `PENDING` and untouched.
- The limit of 25 counts every request, but holds back earlier notes only.
- "First found" (item 6): a to-do the note already had, open and nudged, keeps its nudges. One the phone had stopped asking about comes back quiet.
- Two rules added because `quiet` was never set before: a quiet to-do said again in a new note is nudged from then on (`TaskRepository.foldInner`), and so is one brought back from "Stopped asking" (`TaskRules.bringBack`).
- An earlier "gave it back" does not mark a later loan returned.
- An `adds_to` link now follows an older note that was sorted again under another title, by its quoted words, so a carried place is not lost half way (`RecordLinks.follow`). This holds for every note.
- With the owner's choice on, such a note is treated as a queued one: three hours, no finishing.

For pass 2, which must not assume:

- **Ask for a pass** (`container.scheduler.enqueueNow()`) after queueing and after `earlierNotes.stop()`. Neither does it. Turning the switch off in Settings already does.
- **"Put it back" is not built.** `rememberPutBack` only remembers. `ExtractionRunner.runLocal` alone runs no hooks and gives the to-dos fresh nudges counted from the day of the note, which may be long past. The card's checks for it are open.
- **Leaving the queue does not mean sorted.** A note also leaves when it gave up, turned Private, was changed by the owner, or there is no key. Count sorted notes by their current extraction. The ids of a run are stored nowhere.
- With no key, or the model switch off, a pass empties the queue without sorting.
- `FilingWaiting` leaves queued notes out, so the screen needs its own reason for waiting.
- The Notes list says "Filed by simple rules. Will try a model again later." for any note in `RETRY`. That is untrue of one that kept the model's sorting (`ui/MainActivity.kt`).
- The put-back list is not in a backup and is not cleared by a restore.

### Pass 1, review fixes (2026-12-26, PC only; nothing sent, nothing installed)

An independent review found no way for a note to be sent that must not be. Each finding below was fixed with a test (`EarlierPipelineTest`) that failed first. Where this entry and "part 2" differ, this one holds.

| Finding | What was done | Test |
| --- | --- | --- |
| 1. Two passes at once sent a note twice | One lock for the whole process round `runPass` | `twoPassesAtOnceSendEachNoteOnce` |
| 2. A past deadline read by the model fired a reminder | A to-do the note already had gets a new nudge only from a new due date still to come. A past date, or "soon", starts none; nudges it already had go on | `aPastDeadlineReadByTheModelStartsNoReminder` |
| 3. Every queued note was tried against a refused key or a failing service | A refused key at once, or three failures in a row, ends the earlier requests of that pass. The rest stay queued and `moreWaiting` is not set. The worker returns when a failed note is due, or in an hour | `aRefusedKeyDoesNotTryEveryQueuedNote`, `threeFailuresInARowEndTheEarlierRequestsOfThatPass`, `whatIsHeldBackIsComeBackToEvenWhenTheNoteThatFailedGivesUp` |
| 4. A note binned while queued was filed again when taken out | `tidy` marks it done with the sorting it has. `rememberPutBack` does the same through the next pass | `aNoteBinnedWhileQueuedIsNotRefiledWhenItComesBack`, `aNotePutBackWhileItWaitsIsNotReadAgain` |
| 5. A to-do the phone had stopped asking about came back | A to-do matched by its words keeps its state: expired, folded, quiet or nudged. The "folded into" mark follows when the other to-do is sorted again | `anExpiredToDoStaysStopped` |
| 6. A reply that could not be stored set no retry | The worker is told when to come back, for every note | `aNoteThatCouldNotBeStoredIsComeBackTo` |

Lead's rulings on part 2's differences:

- **Quiet.** Part 2 said the app never set `quiet`; it does, after three ignored reminders (`NudgeSweep`). The two rules stay and now also clear the count of ignored reminders. Both are tested on a to-do the sweep made quiet. Sorting an old note is not "saying it again": a fold from one starts no new nudge.
- **A return never closes a later loan**, now for every note that is read again (`anEarlierReturnDoesNotCloseALaterLoan`).
- **An `adds_to` link with two possible new items** is dropped, not guessed (`aLinkWithTwoPossibleNewItemsIsDroppedNotGuessed`; it passed at once).

Also added, and passed at once: `aNoteThatNamesAPrivateSubjectSinceItWasQueuedIsNotSent`, `killedBetweenReplyAndStoreSendsOnceMoreAndTheQueueEnds`, two on folding, and `ExtractionSchedulerTest` (what the worker asks for after a pass; WorkManager itself is not run).

Results: 1554 unit tests, 0 failed, 2 skipped; both gates pass with unchanged totals, 0 requests not recorded. No database change (one new query).

Open:

- 7. "Sort again" removes a question about a link that he has not answered yet ("did this finish ...?").
- A to-do **first found** in an earlier note stayed quiet even when its date was still to come (item 6 as written). Changed 2026-12-26: see "After the owner's yes".
- A key that stays refused still uses up a note's six tries, one note at a time; that note then leaves the queue unsorted and is offered again.
- "Read it again" on an ordinary note by the phone's rules still brings back an expired to-do, as before this card.
- For pass 2: after "Put it back", file the note with the rules at once; until then it keeps the model's sorting. The nudge trap in the list above still stands.

### Pass 2 (2026-12-26, PC only; nothing sent, nothing installed)

| What | Where |
| --- | --- |
| Every sentence, and what is shown in each state (items 7 to 11) | `domain/EarlierWords.kt` (`EarlierScreenState.of`, pure) |
| What the buttons do, what the screen knows, "Put it back" | `data/EarlierSorting.kt`; the last run's ids and time in preferences `earlier_run` |
| Screen, under the filing switch | `ui/EarlierSection.kt`, `ui/MainActivity.kt`, `ui/MainViewModel.kt` |
| Wiring, switch off, restore | `data/Container.kt` |
| Event codes (item 13): counts and an id only | `EARLIER_QUEUED`, `EARLIER_STOPPED`, `PUT_BACK` in `domain/Dbg.kt` |
| Words and documents | `ExplanationTexts.FILING_SENDS`, `PRIVACY.md`, `EXPLANATION_CARDS.md` |

Nothing changed in `pipeline/`, `ExtractionRunner.kt` or `EarlierNotes.kt`. No database change.

**Put it back** remembers the note, then files it by the rules as an earlier note is filed (`ExtractionRunner.readWith(earlier = true)` and the hooks' `afterEarlier`): it finishes nothing, a to-do it already had keeps its nudges as they were, and one that comes back is quiet.

Results: 1572 unit tests, 0 failed, 2 skipped (18 more: `EarlierScreenTest` 8, `EarlierSortingTest` 10). `ExplanationCardsTest` changed for the new sentence. Ordinary gate (A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0; spoken A 12, B 2, C 1, N 0, P 1, M 1, W 0, I 0) and filed gate (A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0; 0 requests not recorded) unchanged; `assembleDebug` builds.

New or changed sentences (all OWNER REVIEW): the wording table's rows as written, under Settings, "Let the model sort new notes", "Sort earlier notes"; the changed "what it sends" is also the "Sorting a note" row of "What leaves my phone". Added wording:

- "This sends that 1 note." (before the first tap, one note)
- "1 more note can be sorted." (the offer, one note)
- "Left out: 12 Private notes." and "Left out: 30 notes you have changed, which stay as they are." (one count alone)
- "Stopped. 40 notes sorted again for about $0.03." (Sort again, stopped)
- "You have changed this one, so it stays as it is." (first batch, no "Put it back")
- The kinds in "The phone had" and "The model has": where it is, loan, to-do, measurement, happened, fact, idea, musing, opinion, someday, other.

Differences and choices:

- The part is also hidden while the model switch is off or there is no key: nothing could be sorted, and the switch's state line says why.
- "Put it back" is not offered on a note he has acted on since it was sorted.
- "Ten first" is offered until the model has sorted at least one note at his asking.
- The progress line counts the last tap's notes; the done line after "Sort the rest" counts that and the first batch together, with what was put back. "N put back." is left out when none was.
- "Not now" lasts while the app's screen model lives; the offer then returns.
- The done line stays until the next tap or a restore.
- The real cost is from the stored token counts of replies that were kept. A failed try or a reply with no items is in the month's spend but not in that figure.
- The phone-number line shows also after the one-time list was answered "Keep them all private".
- The Notes list line "Filed by simple rules. Will try a model again later." is unchanged: still untrue of a note that kept the model's sorting; the card gives no wording for it.

Phone checks for the lead, with the owner, one step at a time (after a safety copy and an install with the owner's yes):

1. Settings: with "Let the model sort new notes" off, "Sort earlier notes" is not there.
2. Turn the switch on: the part appears with the real number on the button. Check the count of "Sorting a note" is unchanged.
3. Read "What it sends" on the card and the row in "What leaves my phone".
4. Tap the "Sort N notes" button: progress moves, then "Done." with a count and a price.
5. Judge each note: "The phone had" and "The model has", and places.
6. Tap "Put it back" on one: "Put back.", no notification, and To do holds no new reminder for it.
7. Read the offer: how many, the price, what is left, the left-out counts.
8. Tap "Sort the rest" or "Not now", as he chooses; if sorting, try "Stop" only if he wants it.
9. Aeroplane mode during a run shows "Waiting (no network)."
10. Largest text: the part reads whole and the buttons are reachable.

## After the owner's yes (2026-12-26, D107)

The owner answered "yes all" to the morning list (`QUESTIONS.md`, items 2, 3, 4 and 16 are this card's). Built on the PC the same day, not installed:

- **Wording** approved as written.
- **A sorted note is sent again** when he corrects a word in it or taps "Read it again": `EarlierNotes.RESEND_SORTED_NOTES` is `true`. The sentence "A note sorted this way is sent again if you later correct a word in it or have it read again." is now in `PRIVACY.md`, "What does leave, and when", item 2. It is not a sentence on the screen.
- **A to-do first found in an earlier note reminds when its date is still to come** (`ExtractionRunner.firstFound`). Today counts as still to come; "today" is the day of sorting. A past date, no date, or "soon" stays quiet as before. The reminder follows the app's ordinary rule: an "on" date or the first day of a window reminds on that day; a "by" date first reminds part of the way there, not on the last day itself. A to-do the note already had goes on as it was.
- Not handled: if the note's old to-do quoted words that do not overlap the model's quote, the to-do counts as first found (as before) and may now remind.
- Test: `EarlierPipelineTest.aToDoFirstFoundInAnEarlierNoteRemindsOnlyForADateStillToCome`; the pinned default in `aSortedNoteReadAgainIsSentAgainOnlyIfTheOwnerSaysSo` is now true.

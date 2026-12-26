# 59 · Errands: "next time I'm out", and things for a place

**Status: written 2026-12-25, built on the PC 2026-12-26 (see the end), not installed. Its wording was approved 2026-12-26 (the owner: "yes all", D107).** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F8 and section 5. It rewrites stage 1 of card [11](11-place-reminders.md) without location; the location part is card [60](60-youre-here.md). Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

**Buildable tonight on the PC with nothing sent: yes.** No database version change, no new permission, no change to the rules or to the filer's instruction.
**Needs from the owner:** the wording at the end, and a phone check after the install (`install ok`).

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Sonnet; Opus for part 3 (the hook that runs when a note is sorted) |
| Depends on | 05, 06, 48 |
| Needs the phone | Only for the last check |
| Sends anything | No |

## Goal

"Remember to get the mail on my next errand" and "milk next time I'm at Halloran's" come back when he is out, without being asked for. He is known to be out from his own words: a note that says he is at a shop or heading to one. Nothing nags, and nothing stops being shown without having been named first.

## The faults today

- "On my next errand" and "next time I'm out" name no place, so the to-do is filed with no date and no place. `NudgePlan.firstNudgeOn` (`domain/NudgePlan.kt:22`) gives it no nudge, and it is never shown unless he opens "To do".
- A to-do for a place is never nudged either (`NudgePlan.kt:22` and `:40`), and nothing shows it when he is at that place. `TaskRules.expiresOn` ends it after 45 days (`TaskLifetimes.atPlaceDays`). The weekly review counts it among things "stopping soon" and names none of them.

## Scope

**Part 1. The outing words (`domain/Outing.kt`, new, plain Kotlin).**

`Outing.phrase(words): String?` gives the outing phrase in a to-do's words, as he said it, or null. He may speak to the app, so "I", "we" and "you" all count. The list is fixed and tested:

| Counts | Examples |
| --- | --- |
| "next errand", after on, during or for | "on my next errand", "on your next errand" |
| when, next time, the next time, whenever or while, then I, we or you, then go on, run, do or am on, then errand or errands | "when you go on your next errand", "next time I run errands" |
| the same lead words, then am, are, 'm or 're, then "out" or "out and about" | "next time I'm out", "while we're out" |
| when, next time, the next time or whenever, then I, we or you, then go, head or am going, then "out" | "when I go out", "next time we head out" |
| "leave the house" after the same lead words; "next trip out" | "when I leave the house" |

| Does not count (each one is a test) | Why |
| --- | --- |
| "when I'm out of oat milk", "when I go out of town" | "out of" |
| "when we go out to dinner", "out for a walk", "out with Tobin" | "out" followed by to, for or with: a named occasion, not any outing |
| "when the power is out", "figure out", "when the bins go out" | not him being out |
| "the errand list is long" | no lead words |

Also: `Outing.isAny(atPlaceText)` (the stored text is one of these phrases) and `Outing.shown(title)` (the title without the phrase: "get the mail").

**Part 2. Storing it, with no database change (`domain/Projector.kt`, lines 99 and 190 to 212).** For a to-do:

1. When the item's place is itself an outing phrase (`Outing.isAny(r.atPlace)`), no place name is made for it: `at_place_subject_id` stays null and `at_place_text` keeps his words.
2. When the item has no place and `Outing.phrase(r.quote)` finds one, `at_place_text` is that phrase.
3. A to-do with a real place keeps it ("milk at Halloran's next time I'm out" is for Halloran's).

The title is stored as it came. `TaskRules.hasPlace` is then true, so the to-do sits under "At a place" and lives 45 days, as a place to-do does. Notes already on the phone gain this only when read again; no pass over old notes.

**Part 3. Knowing he is out (`pipeline/OutingHook.kt`, beside `TaskHook` and `FilingHook`).** After a note is sorted, an outing starts or goes on when the note is not Private and either:

- it holds an item that is not a to-do, with a place he said in this note (`place_subject_id` set, `place_from` null), and the model marked it as now (`said_now` true); for a note the phone's rules sorted (`said_now` null), the note's words must hold one of: "I'm at", "I am at", "we're at", "just got to", "pulled in at", "heading to", "headed to", "going to", "on my way to", "off to", "stopping at", "stopping by", "leaving for"; or
- it names no place and its words hold "running errands", "heading out", "on my way out" or "out and about".

What is kept: the note's id, its time, the place's id (or none) and what he hid, in the app's private preferences file `outing.xml`. No words and no names. An outing lasts three hours after the newest such note (`Outing.LASTS_MS`) and ends at midnight. Restore and "Delete everything" clear the file.

**Part 4. The card (`ui/OutingCard.kt`; sentences in `domain/OutingWords.kt`).**

- Lists the open to-dos that are not Private, not snoozed and not folded: those for any outing, and, when the outing has a place, those for that place (the same match as `Lookups.openTasks(atPlace = …, includeSensitive = false)`, names merged by card 53 C included). Five lines of each, then "and 3 more", which opens "To do".
- Where: on the Saved screen of the note that started the outing or named a new place, once that note is sorted, and at the top of the main screen while the outing lasts.
- Locked phone (rule 5 of 00-READ-FIRST): the Saved screen shows a count only, never a title.
- Each line has Done (56 dp), with the same Undo as the "To do" list. "Not now" hides the card until the next outing. Nothing to list: no card.
- No notification, no sound, no repeat. Being shown does not restart the 45 days.
- One switch (rule 7): `Capability.OUTING_CARD`, on by default, no permission.

**Part 5. Asking (`domain/TaskLists.kt`, `TaskQuestions`).** New fixed forms: "what do I need (to do, to get) while I'm out", "what are my errands", "what's on my errand list", "do I have any errands", "anything for my next errand". The answer lists the any-outing to-dos. "What do I need at Halloran's?" lists that place's first, then the any-outing ones. `Router.VERSION` becomes `r6`.

**Part 6. Never stopped unseen (`ui/TasksScreen.kt`, the weekly review screen, `domain/DigestPlanner.kt`).** `NudgePlan` stays as it is: time never nudges a to-do for a place or an outing.

- "To do": a place or outing to-do within 14 days of `expires_on` shows the day it stops and a Keep button (`TaskRules.touch`, which starts the 45 days again).
- The weekly review screen names these to-dos under its "stopping soon" line, each with Keep. The notification still shows counts only.
- "At a place" shows "While you're out" where a place to-do shows its place.

## Out of scope

Location of any kind (card 60), a notification on arrival (card 11 stage 2), leaving reminders (card 18), a change to the rules or the filer's instruction (the filer's mark for an outing is in card 52b; this card works without it), a new column (an occasion column would be database version 7: only if this slice proves too narrow).

## Acceptance checks

- Unit, new `OutingTest`: every phrase and every near miss in the two tables; `isAny`; `shown`.
- Unit, `ProjectorTest`: the three rules of part 2; no place name is made for an outing phrase.
- Unit, new `OutingHookTest`: each way an outing starts; a Private note starts none; a to-do at a place starts none; three hours; midnight.
- Unit, `TaskRulesTest` and `ReminderPlannerTest`: an outing to-do gets no time nudge; Keep moves `expires_on`; the review names place and outing to-dos about to stop and never a Private one.
- Unit, `AskRouterTest` and `AskEngineTest`: the new questions, `r6`; "what do I need at Halloran's" gives both groups.
- Robolectric, `TasksScreenTest` and a new card test: Done and Undo; "Not now"; the locked Saved screen shows no title; 200% text; 56 dp.
- Both gates: no bar moves (`:app:understandingGate`, and with `-Pfiled=`). The saved filing recording must still replay: nothing here changes a request.
- Phone (lead, with the owner, one step at a time): say an invented errand to-do; later say "I'm at" a shop; the card shows; Done; nothing else appears that day.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Card heading, any outing | "While you're out:" |
| Card heading, a place | "At Halloran's:" |
| Card, more than five | "and 3 more" |
| Card buttons | "Done", "Not now" |
| Saved screen, phone locked | "2 things to do while you're out. Unlock to see them." |
| "To do", label on an outing to-do | "While you're out" |
| "To do" and weekly review, about to stop | "Stash stops showing this on Friday 8 January." with the button "Keep" |
| Weekly review, in place of "I'll stop asking about 2 things in the next two weeks." when all of them are for a place or an outing | "2 things for a place or an outing stop showing in the next two weeks." |
| Answer, any outing | "While you're out: get the mail; return the library books." |
| Answer, a place, second part | "Also while you're out: get the mail." |
| Answer, none | "Nothing on your list for while you're out." |
| Switch name | "Show what to do while you're out" |
| Switch, what it does | "When a note says you are at a shop or on your way out, Stash shows the things you said to do there, or on your next errand." |
| Switch, what it sends | "Nothing leaves your phone." (existing) |
| Switch, without it | "Things for a place or an outing stay on your To do list." |

## Risks

- He is out far more often than he says so (a note at a shop on about one day in four). Card 60 adds the second way to know. Until then the card is rare; the question and "To do" always work.
- "Going to" also starts plans ("going to call the vet"): the rules-sorted form counts only with a place item in the same note. Test it.
- A to-do that said "soon" and an outing was nudged after two days; it no longer is. This is intended and is logged.

## What was built, and what differs

Built on the PC 2026-12-26. Nothing sent, nothing installed, no database change, no change to the filer's instruction, `Lookups.matching` or search.

| Part | Where |
| --- | --- |
| 1. The outing words | `domain/Outing.kt` |
| 2. Storing it | `domain/Projector.kt`; `domain/TaskCloser.kt` (a repeated errand is still found, an outing being no place); `data/NoteViews.kt` (an outing is not shown as a place) |
| 3. Knowing he is out | `domain/OutingRules.kt` (pure), `pipeline/OutingHook.kt`, `data/Outings.kt` (the file `outing.xml`), `data/Container.kt` (restore clears it) |
| 4. The card | `domain/OutingCards.kt` (what is shown), `domain/OutingWords.kt`, `ui/OutingCard.kt`; `capture/CaptureActivity.kt`, `ui/MainActivity.kt`, `ui/MainViewModel.kt`; `Lookups.outingToDos`; `Capability.OUTING_CARD` |
| 5. Asking | `domain/TaskLists.kt`, `ask/Router.kt` (`Route.Errands`, `r6`), `ask/AskEngine.kt`, `ask/AnswerWriter.kt`, `ask/Trace.kt` |
| 6. Never stopped unseen | `TaskRules.stopsSoonOn`, `TaskRepository.keep`, `domain/DigestPlanner.kt`, `ui/TasksScreen.kt`, `ui/RemindersUi.kt` |

### Limits to know first

1. **With the phone's rules alone the card almost never appears at a shop.** The rules give "I'm at Halloran's", "heading to Halloran's" and "I just got to Halloran's" no place (tried on the PC), so those notes start nothing. Notes sorted by the model (card 49's switch on) do. "Running errands", "heading out", "on my way out" and "out and about" start an outing either way.
2. The rules do not make a to-do of "When I go on my next errand, remember to get the mail" or "Next time I'm out I need to get the mail". "Remember to get the mail on my next errand" works. Changing the rules is out of this card's scope.

### Words, and where they show

As in the table above, and these added ones (`// OWNER REVIEW (card 59), added wording`):

| Where | Words |
| --- | --- |
| Saved screen, phone locked, one thing | "1 thing to do while you're out. Unlock to see it." |
| Weekly review, one thing | "1 thing for a place or an outing stops showing in the next two weeks." |
| Beside "Undo" after Keep | "Kept on your list" |
| Answer, when newer notes say every errand is done (the notes are quoted under it) | "Everything on your list for while you're out may be done." |
| How an answer was found | "what to do while you're out"; "I looked up what to do while you're out and found 2 tasks." |

The switch's cost line is the existing "Nothing" text. After Done the existing "Marked done" and "Undo" show.

### Differences and choices

- Home is no outing ("I'm at home"). "When I'm heading out" and "before heading out", and the outing words of a to-do, start none.
- A note that names something Private starts none, as a Private note does. If the note is made Private or deleted later, the outing is over.
- The same note sorted again (by the model after the rules) replaces what it said; an older note sorted late, and card 50's earlier notes, say nothing.
- "Not now" holds for the whole outing, a new place included.
- "What do I need at Halloran's?" with nothing listed for Halloran's still goes on to search (card 29) and does not mention the errands.
- A place to-do with a date gets no Keep: it is nudged, and Keep would not move its day. One with a short life (food, 14 days) shows its day from the start.
- When the weekly line also counts other things, the old sentence stays, and the place and outing to-dos are named under it.
- A to-do said to be "soon" stays under "Soon" on "To do", without the outing label.
- "Out in the garden" counts as out: the card excludes only of, to, for and with.
- "Delete everything" is not built yet; it must call `Outings.forget()`.
- The Saved screen scrolls while the card is on it. The card starts its ten-second close again.
- `docs/EXPLANATION_CARDS.md` (the new switch) and `docs/PRIVACY.md` (`outing.xml`: two ids, a time, two marks) do not mention this yet.

### Tests

New: `OutingTest`, `OutingHookTest`, `OutingCardTest`. Added to: `ProjectorTest`, `TaskRulesTest`, `ReminderPlannerTest`, `TasksScreenTest`, `AskRouterTest`, `AskEngineTest`. Changed: the router version `r5` to `r6` (`AskRouterTest`, `AskEngineTest`); the pretend actions in `TasksScreenTest` and `ListsTest` have `keep`; `AskQuotedAnswersTest` lists the new answer. No test pinned the old nudge of a "soon" outing, so none was changed; a new one in `ProjectorTest` pins the new behaviour.

Results: 1615 unit tests, 0 failed, 2 skipped (1572 before). The ordinary gate (A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0), its spoken group (A 12, B 2, C 1, N 0, P 1, M 1, W 0, I 0) and the filed gate (A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0; 0 requests not recorded) are unchanged. The debug build succeeds.

Not tested by a machine: the Saved screen and the main screen with the card on them (the card itself, and what it holds, are).

### Phone checks (one step each)

1. Type the note "Remember to get the mail on my next errand". Open "To do": it is under "While you're out".
2. Ask "What are my errands?" The answer names it.
3. Say "Running errands this morning". The Saved screen shows "While you're out:" with the line.
4. Tap Done on it, then Undo within five seconds. The line comes back. (With one line, this also checks that Undo stays after the card goes.)
5. Open Stash. The card is at the top of the first screen.
6. Tap "Not now". The card goes. Say "Still out and about": no card.
7. Three hours later or the next day, lock the phone and say "Heading out" from the lock screen. Only a count shows, no title.
8. With card 49's switch on, add "Coffee filters next time I'm at Halloran's", then say "I'm at Halloran's". The card shows "At Halloran's:".
9. Turn off "Show what to do while you're out" in Settings. The card is gone.
10. With the largest text, open the card. Every line and button can be reached.

# 47 · Links applied, and "What Stash changed" with Undo

**Status: written 2026-12-23, not built.** Step 2, slice 4 (list in [44](44-filer-reply-shape.md)). Design sections 1 (promise 5), 4.3; D99. Absorbs the filing half of card 34.

| | |
| --- | --- |
| Size | Medium |
| Suggested builder | Sonnet; Opus for the hook's rules if two fixes fail |
| Depends on | 45, 46 |
| Needs the phone | Later, for the screen (largest text, TalkBack) |
| Sends anything | No. Only a filed note carries a link, and no note is filed by the model until card 49. Until then the list is empty and its row on the main screen is not drawn |

## Goal

When a filed note finishes or corrects an earlier item, a clear case is carried out and listed with Undo; an unclear one changes nothing and is listed as a question. The owner can always see and reverse what was done without being asked.

## Scope

### A. Deciding (pure, `domain/LinkRules.kt`, then `pipeline/FilingHook.kt`)

1. `Projector`: a `FINISHES` link whose target is a to-do also sets `claims_to_close_record_id`, so card 05's `TaskHook` and `TaskCloser` decide exactly as they do today, with the owner's "close it when sure / always ask" setting.
2. `FilingHook : AfterProjection`, registered after `TaskHook`. For each new record with a `link_kind` and no `link_state`:

   | Link | Clear: do it, `APPLIED` | Unclear: `ASKED`, nothing changes |
   | --- | --- | --- |
   | `FINISHES`, target a to-do | `TaskHook` closed it by this record | `TaskHook` left the "did this finish" mark |
   | `FINISHES`, target not a to-do | never: the link is only stored (`link_state` stays null) | |
   | `CORRECTS` | the record is `HIGH`, the target is not pinned and not an open to-do: set this record's `supersedes_record_id` to the target | anything else, an open to-do always (D99: taking away a reminder asks first) |
   | `ADDS_TO` | never: only stored and shown on both notes | |

   A target that is now Private, in the bin or gone: the link is cleared and nothing is listed. Applying writes one `LINK_APPLIED` revision (`record_id` the target, `new_value` this record's id) and pins both records, in one transaction. A failure in the hook is an event (`Dbg`), never a lost note.
3. Nothing here deletes, makes a note not Private, or changes a note's words.

### B. Answering and undoing (`data/ChangesRepository.kt`)

4. One function per action, each one transaction, each writing a revision and pinning both records:

   | Action | From → to | Does |
   | --- | --- | --- |
   | Undo | `APPLIED` → `UNDONE` | finishes: `TaskRepository.reopen`; corrects: clears `supersedes_record_id` |
   | Yes | `ASKED` → `APPLIED` | finishes: `closeBySpeaking`; corrects: sets `supersedes_record_id`, and an open to-do target is dropped by card 05's existing drop action |
   | No | `ASKED` → `DECLINED` | clears the "did this finish" mark |
   | OK, Clear the list | `APPLIED` → `KEPT` | nothing else |

   Card 05 leaves its question as a mark on the record (`Attention.DID_THIS_FINISH_PREFIX`). If any screen answers that mark today (search `ui/` for it; none was found when this card was written), route it through these functions, so that the question is asked and settled in one place.
5. `changes(includeSensitive: Boolean)` (no default): rows with a `link_state`, newest first, each with both records and their notes. If either note is Private it is left out and not counted. Pinned records are already kept by a re-read, so an undone change is not made again.

### C. Screen (`ui/ChangesScreen.kt`, debug title `[Changes]`, reached from `MainActivity` only)

6. Main screen: one row, drawn only when the count of `APPLIED` plus `ASKED` is above zero. Tap opens the list.
7. The list: questions first, then changes, then "Earlier" (`KEPT`, `UNDONE`, `DECLINED` of the last 30 days, no buttons). Each row: the line below, the owner's quoted words with the date, and its buttons. Tapping the quote opens the note. Buttons at least 56 dp; works at 200% text and with TalkBack.
8. On a note's own screen: "Finishes: …", "Corrects: …", "Adds to: …" under the item, and "Corrected by a later note" on the older one.
9. `Dbg` events hold codes and counts only.

## Out of scope

Changes the owner asks the assistant to make (step 3). Listing closures made by the phone's own rules (they stay as card 05 shows them). Finishing a someday item or an idea.

## Acceptance checks

- Unit, `LinkRules`: every cell of the table in item 2, both ways; a target that became Private or was binned.
- Unit, with a fake extractor through the real pipeline: "I did the filters" with a sure link closes the to-do, lists it, and Undo reopens it; reading the note again does not close it again; an unsure link asks and changes nothing; Yes and No each clear card 05's mark; a sure correction of a fact makes the older one history and Undo brings it back; a correction of an open to-do only asks.
- Unit: each action writes its revision and pins both; a Private note on either side is neither listed nor counted; the main-screen row is absent at zero.
- Unit, screen (Robolectric, as `AskScreenTest`): the three sections, the buttons, the empty state.
- A backup made with applied and undone changes restores with them (the columns are on `record`).
- All existing tests; the scorecard gate.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Main screen row | "Stash changed 2 things" · "Stash changed 1 thing" · "Stash has 1 question" · "Stash changed 2 things and has 1 question" |
| Screen title, first line | "What Stash changed" · "When a new note finishes or corrects an older one, Stash makes the change and lists it here. Undo puts it back." |
| A change | "Marked done: *title*" · "Replaced: *older title*" · "Because you said: “…” (2 Dec)" · buttons "Undo", "OK" |
| A question | "Did this finish “*title*”?" with "Yes, it's done" / "No" · "Does this replace “*title*”?" with "Yes, replace it" / "No, keep both" |
| After a tap | "Put back." · "Done." |
| Foot | "Clear the list" · "Earlier" · "Nothing has been changed." |
| On a note | "Finishes: *title*" · "Corrects: *title*" · "Adds to: *title*" · "Corrected by a later note" |

## Risks

- A wrongly closed to-do is the worst case here; the bar is card 05's (the model named it and is sure), and the list with Undo is the net.
- "Corrects" in this step only makes the older item history; it does not rewrite it. Whether answers treat every replaced item as history is checked by the builder (list which lookups honour `supersedes_record_id`) and reported, not changed here.

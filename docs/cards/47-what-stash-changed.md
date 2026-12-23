# 47 · Links applied, and "What Stash changed" with Undo

**Status: built 2026-12-23, tested on the PC only; not seen on the phone. The list stays empty until card 49.** Step 2, slice 4 (list in [44](44-filer-reply-shape.md)). Design sections 1 (promise 5), 4.3; D99. Absorbs the filing half of card 34.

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
| Added while building: "Earlier" | "Put back: *title*" · "Not finished: *title*" · "Kept both: *title*" |
| Added while building: words under a question, an undone or a declined change | "You said: “…” (2 Dec)" (a date in another year shows the year) |
| Added while building: older note that was added to; leaving the list | "Added to by a later note" · "Close" |
| Added while building: counting someday items in an answer (was "3 somedays") | "1 thing for someday" · "3 things for someday" |
| On a note | "Finishes: *title*" · "Corrects: *title*" · "Adds to: *title*" · "Corrected by a later note" |

## Risks

- A wrongly closed to-do is the worst case here; the bar is card 05's (the model named it and is sure), and the list with Undo is the net.
- "Corrects" in this step only makes the older item history; it does not rewrite it. Whether answers treat every replaced item as history is checked by the builder (list which lookups honour `supersedes_record_id`) and reported, not changed here.

## What was built, and what differs

Built 2026-12-23 on the PC, with invented notes and a pretend filer. 1323 unit tests, 0 failed, 2 skipped; the scorecard gate passed. `FilerStaysOffTest` is unchanged; nothing was sent.

| Part | Where |
| --- | --- |
| Rules | `domain/LinkRules.kt`; the claim on a to-do in `domain/Projector.kt` |
| Hook, after `TaskHook` | `pipeline/FilingHook.kt` |
| Apply, answers, list, lines on a note | `data/ChangesRepository.kt` |
| Words, sections | `domain/ChangesWords.kt` |
| Screen; row on the Ask tab; lines in "What you said" | `ui/ChangesScreen.kt`, `MainActivity`, `CaptureDetailDialog` |
| Tests | `ChangesTest.kt`, additions to `FiledFieldsTest` and `BackupModelTest` |

Cases the card left open:

- **A settled link is never made twice.** Pinning was not enough: if the filer words the item differently on a re-read, it is stored again with its link. A link already listed on a pinned record of the note is now ignored.
- **Folded to-dos.** "Ring the vet at 4", correcting "Ring the vet at 3", is folded into the old one by card 05. Without care, "Yes, replace it" would lose both. Either answer now makes the new one a to-do of its own again. Undo of a "Yes" also reopens the to-do it dropped.
- A moved item, already replaced by the projector, is listed as a change (whatever the confidence), not asked. A record that already replaces a different one keeps its link and nothing is listed.
- An unfinished to-do is asked about even when card 05 could not leave its mark because the record had another one.
- Answered elsewhere: a to-do put back on "To handle" is listed under "Earlier" as put back; a question about a to-do no longer open is not shown.
- "Private" here also covers a note naming a Private subject, as for answers.
- **Re-reads and links (audit of card 45).** Applied and answered links have both records pinned, so a re-read cannot remove them. A stored link or open question follows the older note's new record of the same kind and title. If there is none, or the older note is really deleted, the link comes off, and one that had a state leaves a `LINK_DROPPED` revision (new kind; no database change). One `FiledFieldsTest` check that expected the link to vanish was changed.

**Who honours `supersedes_record_id`:** where-is and loan answers, search ranking (current first, older still listed), the assistant's notes (marked as replaced), related items for the filer, and the loans in the weekly review. **Who does not:** "when did I last", "did I", notes on a date, "about …", readings, and the to-do list (a replaced open to-do is dropped instead). So after a correction, those can still quote the older note as if current.

Not checked: the screen on the phone, largest text, TalkBack.

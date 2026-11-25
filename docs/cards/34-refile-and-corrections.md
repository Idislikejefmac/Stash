# 34 · One tap to re-file, and corrections that link themselves

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) sections 3 and 7. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium (two days) |
| Suggested builder | Sonnet for the sheet; Opus for section B (supersession and closing touch records the owner relies on) |
| Depends on | 32, 33 |
| Needs the phone | Yes |
| Needs an API key | No |

## Goal

When the app files a note wrongly, one tap puts it right and the fix sticks. When the owner corrects himself by speaking, the older record steps back without being lost.

## Scope

### A. The "Not right?" sheet

1. On a note (Notes list, an answer's source, a list row): **Not right?** opens one sheet for one record, with three rows of chips:
   - what it is: "A thing to do" · "Something for someday" · "What I think of something" · "Where something is" · "A loan" · "A measurement" · "Something that happened" · "A fact" · "An idea";
   - the topic (the plain names from `Categories`), the current one marked;
   - for an opinion or wish: "Liked" · "Didn't like" · "Mixed" · "Want to" · "Recommended to me".
   The Private switch is on the same sheet. 56 dp targets; works at 200% text and with TalkBack.
2. One tap applies. `RecordRepository.refile(recordId, kind?, category?, stance?)` in one transaction: writes the revision (`KIND_CHANGED`, `CATEGORY_CHANGED`, `STANCE_CHANGED`), **pins** the record, and moves side rows: leaving `TASK` drops the task row as `DROPPED` with its reminders; entering `TASK` creates an open, undated task; entering `OPINION` or `WISH` creates the `opinion` row with the record's subject (or its title when it has none); entering `PLACED` or `LOAN` or `READING` is offered only when the fields can be read from the quote by the rules, otherwise the chip is greyed with "Say it again as a new note".
3. Undo for five seconds (the existing pattern). The full-text index is refreshed.
4. A re-filed record is an **example**: `data/Examples` exposes (quote, kind, category, stance) for pinned re-filed records, for card 38's topic-by-meaning step. Nothing else in this card uses it.
5. Check, and fix if untrue: when a re-read returns a record whose quote overlaps a pinned record's quote by more than half the words, the new one is dropped and the pinned one stays (`RecordRepository.replaceRecordsFor`).

### B. Spoken corrections and closing

6. `pipeline/CorrectionHook` (an `AfterProjection` hook): for a new record with `corrects = true`, find candidates among live, unpinned-or-pinned records of the last 60 days: same item or subject (exact, then by sound key), same kind family. Exactly one candidate → set `supersedes_record_id` on the new record. For `PLACED` the existing latest-wins rule already does this; do not double-link. More than one, or none → attention reason `CORRECTS_WHAT` (card 09 asks "Does this correct '…'?"); until answered, both stay live and card 29's newer-mention line shows the newer one.
7. A task whose date is corrected ("Actually the dentist appointment is Thursday not Friday"): when the new record names a date and exactly one open task shares its subject words, offer in the attention list "Move 'Call the dentist' to Thursday?" It is **not** changed automatically: the note is about the appointment, the task is the call.
8. **Wishes closed by a later note:** when a new `OPINION` or `EVENT` ("I watched…", "I read…", "we went to…") has the same subject as an open `WISH` (exact after normalising; or by sound key with the same topic) → `done_at`, `done_how = SPOKEN`, `done_by_record_id`, a `WISH_DONE` revision, pinned. Only close: one candidate. Otherwise the attention list asks once.
9. Nothing in this card sends anything. The hooks pass `includeSensitive = true` only where card 05's `TaskHook` already does and for the same reason (they run on the phone and show nothing); the source-scan test that lists such callers is updated deliberately.

## Out of scope

The attention list screen itself (card 09; until it exists, the reasons are stored and shown as a small mark on the note). Lists (card 35). Merging subjects.

## Acceptance checks

- **Unit:** each re-file path: revision written, pinned, side rows right, index text right, undo restores everything.
- **Unit:** a re-read after a re-file (rules and a fake hosted extractor) leaves the re-filed record as it is and adds no duplicate.
- **Unit:** "I moved my passport to the safe" supersedes the drawer; "Actually the dentist appointment is Thursday not Friday" raises the question and changes no task; two candidate records → asks, links nothing.
- **Unit:** "I watched doon part two, loved it" closes the wish "Dune part two" by sound only when the topic agrees; a different film is not closed.
- **Unit (Robolectric):** the sheet at 200% text; chips reachable; the Private switch works from it.
- **Scorecard:** the correction questions (passport, wallet, dentist) answer with the newer value and "before that"; W = 0.
- **Real phone:** re-file one of the owner's notes each way that matters to him; say a correction; check the list and the answer. Log it.

## Notes and risks

- Never delete or rewrite the older record. Superseded means "history", shown as "before that".
- A wrong automatic close is silent. Keep item 8 to exact or sound-plus-topic matches; everything else asks.

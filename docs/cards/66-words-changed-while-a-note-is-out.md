# 66 · Words changed while a note is being read are read again

**Status: built on the PC 2026-12-26, not installed.** Found while building card [65](65-a-cut-reply-is-asked-again.md) (log, 2026-12-26, "card 65"): a note whose words are corrected while its reading is out ends `DONE` with the filing of the old words, and is not read again. It is older than card 65 and happens with one ordinary request. Since D108 (effort "medium") a reply takes several seconds, and up to 120 when asked again, so "he sees a wrong word on the Saved line and fixes it" can fall inside that time.

**Buildable on the PC with nothing sent: yes.** **Needs from the owner:** nothing to build. No new sentence, no new thing sent: a corrected note is already read again, by the model when it may go (D107: "a sorted note is sent again when corrected or read again"). To tell him: the reply to the old words was paid for and is thrown away (about 0.09 to 0.13 cents each time it happens).

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Sonnet |
| Depends on | 03, 13, 49, 65 |
| Needs the phone | No (an optional try is in "Acceptance checks") |
| Sends anything | No. The reading again that follows is the one a correction already asks for |

## The fault, in the code

`ExtractionRunner.readWith` takes the note once (`db.captures().get`), then waits for `produce` (the rules, and the model for up to 30 or 120 seconds), then stores:

- `store` checks the reply's quotes against the words it took at the start, writes the extraction with `textHash` of those words, and `RecordRepository.replaceRecordsFor` takes the note again and writes `extractState = finalState` (`DONE`) over whatever is there.
- Meanwhile `CaptureRepository.updateText` (a corrected word, "fix the words") or `TranscriptionRepository.use` (another writing-out chosen) has put new words in and set `PENDING`. That `PENDING` is the request to read again, and `store` wipes it out.
- `keep` (card 50 item 12) does the same, and `fail` can write `GAVE_UP` over it.

So the note shows records quoting words it no longer has (a reminder, a place, a "this closes that" made from the word he just fixed), and nothing reads it again unless he taps "Read it again".

## Rule

When the reading comes back, the note's words must be the words that were read. If they are not, **nothing of that reading is stored and the note stays as the correction left it**, so the next pass reads the new words.

1. `ExtractionRunner.store`: at the start of its transaction, take the note again. If it is gone, or `text` is not the `text` that `readWith` took: write nothing (no extraction row, no records, no subjects or metrics, no pins, no loans marked returned, no picture offer, no failed try, no change to `extractState` or `extractAttempts`) and return a new outcome, `Outcome.WordsChanged`. The check and every write are in the one transaction, so a correction lands wholly before it (seen) or wholly after it (its `PENDING` then stands over our `DONE`, as today).
2. `ExtractionRunner.keep`: the same test on the note it takes inside its transaction; changed words give `Outcome.WordsChanged` and nothing written.
3. `ExtractionRunner.fail`: the `FAILED` row is written as now (it is true: that try failed), but when the words have changed the note's `extractState` and `extractAttempts` are left alone. Returns `Outcome.Failed` as now.
4. `ExtractionPipeline.pass`: on `WordsChanged` the pass sets `moreWaiting`, so the worker runs again at once and the new words get their turn. It is not counted in `processed`, and no hook runs (`runHooks` is for `Stored` only: check, do not add). The earlier-notes queue keeps the note (it still waits).
5. One debug event: `DbgComponent.EXTRACT`, a new `DbgCode.WORDS_CHANGED`, `refId` the note, `n1` and `n2` the thrown-away reply's tokens in and out when the model gave it (null when only the rules read). No words.
6. Only `text` is compared. A note binned while out is handled already (`replaceRecordsFor` stores its records as binned). A note made Private while out had gone before he marked it; storing the reply sends nothing, and it is left as it is.

The request itself does not change: `FilerRequest`, the instruction, the effort and the token limits are untouched, so the recordings replay (`theRequestIsTheStoredOne`, the filed gate). Search and ranking are untouched.

## Why throw the reply away, and not store it and read again

Storing first would run what follows a filing on words he has just corrected: a reminder nudged, an older to-do closed, an older note pinned as corrected, a loan marked returned. Some of that is not undone by the second reading. The note keeps what it had before (nothing, for a new note, which shows "Saved. Sorting it..." a little longer).

## Cost (to tell the owner)

Nothing new is sent. The reply that came for the old words was paid for (about 0.087 cents for a short note, 0.129 for a long spoken one; up to about 1.1 if it was cut and asked again) and buys nothing. `onUsage` has already counted it in the day's spending; it is not written on the note, because no extraction row is stored for it. Say so in "What was built".

## Out of scope

- "Read it again" tapped while a reading of the same words is out: that reading ends `DONE` and the tap is not acted on. The words are the same, so the filing is of the right words. Left as it is; say so in "To know".
- Stopping a request that is out when the words change (cancelling it would save a few seconds, not the money).
- A picture added or removed while a note is out.
- Card 42's questions.

## Acceptance checks

Unit tests, no network. `FilerPipelineTest` already has what is needed: `say`, the fake service with `bodies`, `cutAfter` and `cutWhile`. Add a way to do something while an ordinary (uncut) request is out, if there is none.

1. **A new note, corrected while its one request is out:** after the pass the note is `PENDING`, has no records and no `CURRENT` extraction, `extractAttempts` unchanged, and the pass says `moreWaiting`. A second pass sends the new words (two bodies, the second holding the new word and not the old) and the note ends `DONE`, filed by the model, its extraction's `textHash` that of the new words, every record's quote found in the new words.
2. **A note with records already, corrected while a reading again is out:** after the first pass its records are exactly those it had (compare ids), the extraction that was `CURRENT` still is; after the second pass they are replaced as in check 1.
3. **Corrected while a cut reply's second request would go** (card 65's `wordsCorrectedWhileItWasOutAreNotFollowedByTheOldOnes`): strengthen it: one body in the first pass, the note `PENDING` with no records from the old words and no `MAX_TOKENS` failed row; the second pass files the new words.
4. **The rules alone** (switch off, or a Private note), corrected while the rules read: same as check 1 with no body ever sent. If nothing can be made to happen "while the rules read" in the pipeline test, test `ExtractionRunner.readWith` directly, changing the words inside `produce`.
5. **`keep`:** a model-filed note asked again, the model gives nothing it can use (a failure that would keep the old records), words corrected while out: state stays `PENDING`, attempts unchanged, `WordsChanged`.
6. **`fail`:** `produce` throws after the words were corrected: a `FAILED` row is written, the note is still `PENDING` with the attempts it had (not `RETRY`, not `GAVE_UP`). And with words unchanged: `RETRY` and one more attempt, as today.
7. **Nothing that follows a filing ran** for the old words: no hook called (the test's counting hook), no older note pinned, no to-do closed, no loan marked returned. One test with an old-words reply that closes an open to-do is enough.
8. **Another writing-out chosen** (`TranscriptionRepository.use`) while out: as check 1 (one test, to show the rule does not depend on who changed the words).
9. **The debug event** is written once, with the tokens, and holds no words.
10. **Unchanged words:** every existing test of the runner, the pipeline and the filer passes untouched except check 3's. `:app:testDebugUnitTest --rerun`, `:app:understandingGate`, and the filed gate with `scorecard-replies-20261226.json` (no `recording` failure).

Optional, on the phone, only after card 49 is installed (`install ok`): say a long note, correct a word within a few seconds, then `python -I tools/peek.py events` should show `WORDS_CHANGED` and a second reading, and the note's records should quote the corrected word. Hard to time; not required.

## Risks

- A pass that runs again at once: only when the words changed during a reading, so it cannot loop without him typing.
- `Outcome` is a sealed interface: every `when` over it needs the new case (the pipeline's `readOne`, the tools that score and rehearse). The compiler finds them.

## What was built, and what differs

**Built**
- `ExtractionRunner`: `Outcome.WordsChanged` (new). `store` and `keep` compare the note's words, inside their transaction, with the words that were read; if they differ nothing is written. `fail` still writes its `FAILED` row but leaves the state and the attempts alone.
- `ExtractionPipeline`: `WordsChanged` sets `moreWaiting`; it is not counted in `processed` and no hook runs.
- `DbgCode.WORDS_CHANGED` (new), component `EXTRACT`: `n1`, `n2` the thrown-away reply's tokens, `ms`.

**Differs**
- Nothing from the rule. A note that is gone altogether gives `WordsChanged` from `store` (rule 1) and still `NoSuchCapture` from `keep`, as before.

**To know**
- The reply that came for the old words was paid for and buys nothing (about 0.087 cents for a short note, 0.129 for a long spoken one, up to about 1.1 if cut and asked again). It is in the day's spending, and on no note.
- "Read it again" tapped while a reading of the same words is out is still not acted on: the words are the same, so the filing is of the right words.
- The check-and-store is one transaction; the hooks run after it. A correction landing between the two (milliseconds) still has the hooks run on the reading just stored, then the note is read again.
- The `NUMBER_BLANKED` and `DOWNGRADED` events can still be written for a reading that is then thrown away.
- "Put it back" (`EarlierSorting.putBack`) whose words change while the rules read now stores nothing; the note waits as the correction left it.

**Tests** (1720 run, 0 failed, 2 skipped; both gates pass, the filed one with 0 requests not recorded and 0 replies not asked for)
- Added, `FilerPipelineTest`: a new note corrected while out (1); a reading again (2); a reading again that fails (5); nothing that follows a filing, with the real to-do and filing hooks (7); the rules alone, switch off and Private (4); another writing-out chosen (8); the debug event (9).
- Added, `ExtractionRunnerTest`: `keep` with changed words (5); `fail` with changed and with unchanged words (6).
- Changed: `wordsCorrectedWhileItWasOutAreNotFollowedByTheOldOnes` (3) now also checks the waiting note, no failed row, and the second pass. `pipeline()` in that class takes the phone's extractor and hooks; the fake service can do something while an ordinary request is out.
- Removed: none. No loan has a test of its own: the transaction is left before anything is written.

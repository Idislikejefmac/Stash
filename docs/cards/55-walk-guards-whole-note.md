# 55 · The walks read the whole note, not only the stored quote

**Status: written and built on the PC 2026-12-25 (see the end), not installed.** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F2. Read [00-READ-FIRST.md](00-READ-FIRST.md) and card [53](53-walks-questions-names.md) first.

| | |
| --- | --- |
| Size | Small |
| Suggested builder | Opus |
| Depends on | 53 A and B |
| Needs the phone | No |
| Sends anything | No |

## Goal

A "last time" answer never states an older note as the last when a newer note the model filed says the thing or the place in words that none of its stored items quote. Such a note is pointed out, as an unsorted note is.

## The fault

`Walks.text(r)` (`ask/Walk.kt`) is `title + quote` for a row the model filed and the note's whole words only for an unfiled row. `Asked.namesThing` and `says` (used by `namesPlace`) read it. When the model's items quote only part of a note (a long list split, an item dropped by a check, a quote that stops early), the rest of the note is invisible to every guard.

## Scope

All in `ask/Walk.kt` and `ask/WalkWords.kt`. Pure code; no database, repository or search change.

1. **Uncovered words of a note.** For each capture that has at least one filed row: the note's words (`NoteRow.captureText`) with the quote of each of that capture's rows taken out, matched as `ExtractionChecks.quoteInText` matches (case, punctuation and spacing ignored; first occurrence). If a quote cannot be found in the text, the whole text counts as uncovered. Rows of one capture share the result. Computed once per `Walks`, only for captures the walk looks at.
2. **In `doubt()`**, for a filed row, before the `TASK` line: if the uncovered words name the place asked (`says`, with its ordinary-word rule unchanged) or the thing asked (stems, as `namesThing`), give `DoubtNote(r, Doubt.MENTIONS, name, strong = true)`. `name` is the place's shown name when the place is what was found, else `"it"`. This holds for a to-do row too: the uncovered words are not that to-do's words.
3. **The line quotes the whole note.** A doubt raised by rule 2 shows `captureText`, not the row's quote (which does not hold the word). `DoubtNote` gains what it needs for `WalkWords` to do that.
4. **In `none()`** ("No note says you bought ..."): a filed row whose uncovered words name the thing leaves room for a purchase, so the walk gives null and the question goes on as before. Same for the place.
5. **Words that a row does quote are that row's business, as today.** "Bought milk at Costco, need chicken next time", filed as a purchase of milk and a to-do for chicken, raises no doubt about chicken.
6. **`PARTLY_FILED` needs no rule of its own.** The walk does not read `attention`. A note so marked has uncovered words by definition (its quotes hold under half its words), and rule 1 reads them. One test pins this.

## Out of scope

Things dropped past the limit of eight (card 52b). The head note's own list of things being incomplete. Any change to `AskRepository.rows()`, `Lookups.matching`, ranking or search: the saved filing recording must keep replaying. New sentences.

## Acceptance checks

Write test 1 first and see it fail. All in `WalksTest` (its `note(...)` helper sets title and quote to the whole text; use its `change` argument to shorten them, and add a helper for a note with two records).

1. **The reproduction.** `note("got chicken at Costco", 5, "Costco", listOf("chicken"))`, then `note("at Costco we got bread walnuts soup and detergent and then later some chicken", 12, "Costco", listOf("bread", "walnuts", "soup", "detergent")) { it.copy(title = "Costco shopping", quote = "at Costco we got bread walnuts soup and detergent") }`. Ask "When did I last buy chicken at Costco?" and "When did I last buy chicken". Today both answer "... Saturday 5 December: chicken ..." with no extras. Wanted: the text starts with `WalkWords.MAY_CHANGE` and still gives 5 December; `extras.single().text` starts with "A newer note also mentions it:" and holds "then later some chicken".
2. The place: a head purchase at Costco on the 12th; a newer note "picked up a prescription and then stopped at Costco for coffee", filed at Walgreens with quote "picked up a prescription". "What was the last thing I purchased at Costco?" starts with `MAY_CHANGE` and has "A newer note also mentions Costco:".
3. Rule 5: the two-record note above raises nothing; the answer is as without it.
4. An older note with uncovered words is not shown; a note whose uncovered words name neither is not shown.
5. Rule 4: with purchases at Costco filed and one of them holding "chicken" only in uncovered words, "When did I last buy chicken at Costco?" is not answered "No note says ...".
6. Rule 6: test 1 with `attention = Attention.PARTLY_FILED` gives the same; a `PARTLY_FILED` note that does not name the thing raises nothing.
7. An ordinary-word place ("target") in uncovered words counts only after "at", "from" and the like, as in `aNameThatIsAnOrdinaryWordIsNotMentionedByAccident`.
8. A quote that is not in the text makes the whole text uncovered.

No existing expectation in `WalksTest` should change (its notes quote their whole text). If one does, stop and report it.

Then: all unit tests; `:app:understandingGate`; and `:app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json` with no `recording` failure. Totals not lower than the handoff's on either; W and I stay 0. A failing gate prints question ids, held-out ones included: read the totals only.

## New wording (OWNER REVIEW)

No new sentence. Rule 2 reuses "A newer note also mentions Costco:" / "... mentions it:" (`Doubt.MENTIONS` in `WalkWords.doubt`). That sentence has been in the code since card 53 but is missing from card 53's numbered wording list: show it to the owner with the rest.

## Risks

- More answers open with "A newer note, shown below, may change this." That is the intended direction; rule 5 keeps it to words nothing filed.
- A long note is quoted whole under the doubt line, as unsorted notes already are.

## What was built, and what differs

Built 2026-12-25 on the PC. Not installed, nothing sent. 1477 unit tests, 0 failed, 2 skipped (10 new, all in `WalksTest`; no existing expectation changed). Both gates pass with totals unchanged: A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0; with the filed recording A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0, and 0 requests not recorded.

| Part | Where |
| --- | --- |
| Words no item quotes (rule 1) | `Walks.unquoted` in `ask/Walk.kt`, kept as separate runs so that words either side of a quote are not read as one name |
| Pointing out, and "No note says" (rules 2, 4) | `placeUnquoted` and `thingUnquoted`, read in `doubt()` and `none()` |
| The whole note in the line (rule 3) | `DoubtNote.whole`, read by `WalkWords` |

**Differs from the card: two small changes in `Lookups.walk`** (`ask/Lookups.kt`)

- **A note with a Private item is not quoted whole.** Its Private item is not among the walk's rows, so the whole note would have shown those words. It is still pointed out, with the quote of the item that is not Private.
- **A to-do pointed out as a newer note** would have had its age written twice, because the age of "On your list" lines is added there. It is now added only to a line that has none.

**Limits**

- As the card says, the place alone is enough, also when a thing was asked. "I'm at Costco. Got bread", with only "Got bread" quoted, is pointed out for "When did I last buy chicken at Costco?", though its item is already filed at Costco. For the same reason it stops "No note says you bought chicken at Costco". How often depends on how the model quotes; not measured.
- A place name cut in two by a quote, or an ordinary-word place whose "at" is inside the quote, is not seen.

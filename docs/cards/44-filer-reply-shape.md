# 44 · The filer's reply: its shape and its checks

**Status: written 2026-12-23, not built.** Step 2 of [ASSISTANT_DESIGN.md](../ASSISTANT_DESIGN.md) (sections 4, 6, 8; D96 to D100) is cards 44 to 50, in that order. Read [00-READ-FIRST.md](00-READ-FIRST.md) first; where it disagrees with D95 to D102, the decisions win.

| | |
| --- | --- |
| Size | Small: about 30 minutes for one builder. **This is the first slice** |
| Suggested builder | Sonnet |
| Depends on | Nothing |
| Needs the phone, a key, a database change | No, no, no |

## The seven slices, and how they stay silent

| Card | What | Sends anything? |
| --- | --- | --- |
| 44 | The reply shape and its checks (pure Kotlin) | No. No app code calls it |
| 45 | Database version 6, new kinds, storing what a filed item holds | No |
| 46 | The request, the client, the pipeline's spend check | No: built and tested with hand-written replies, **not registered** |
| 47 | Links applied; "What Stash changed" with Undo | No |
| 48 | Lists screen | No |
| 49 | The switch, the wording, registering the filer | Only after the owner turns on a new switch that is **off by default** |
| 50 | Earlier notes: ten to judge, then the rest | Only when the owner taps, with 49's switch on |

The owner's phone has a saved key and the model switch on. So until card 49: `Container.hostedExtractors` stays `NoHostedExtractor` and no file under `app/src/main` constructs the filer (card 46 adds a test that scans the sources for both). Card 49 puts sending behind its own switch, default off, so even installing 49 sends nothing until the owner turns it on, having read what it sends.

## Goal of this card

Plain Kotlin that turns the model's reply text into checked items, or says why not. No Android imports, no database, no network, nothing in the app calls it yet.

## Scope

New file `domain/Filing.kt` (and `domain/Topics.kt`).

1. **Types.** `FiledType`: `TO_DO, REMINDER, IDEA, MUSING, WHERE_IT_IS, FACT, HAPPENED, MEASUREMENT, LOAN, OPINION, SOMEDAY, UNSURE` (reply names are the lower-case forms, `to_do` … `unsure`). `FiledLinkKind`: `FINISHES, CORRECTS, ADDS_TO`. `FiledLink(kind, to: Int)`. `FiledItem(type, title, quote, topic: String?, tags, people, place: String?, thing: String?, where: String?, direction: Direction?, whenExpr: DateExpr?, readings: List<ExtractedReading>, otherWords, link: FiledLink?, sure: Confidence)`. Reuse `DateExpr`, `ExtractedReading`, `Direction`, `Confidence` as they are. Add one nullable field to `DateExpr`: `time: String?` ("15:00", 24-hour), written and read by `ExtractionJson` as key `time`; absent parses as null, so stored version 1 JSON reads as before.
2. **Topics.** `Topics.ALL`: `movie, tv, book, music, podcast, game, food_drink, place, product, shopping, home, car, health, weather, person, gift, money, work, schedule, pet, other`, each with a plain name for the screen (card 32's list). `Topics.orNull(s)`.
3. **The reply's JSON schema** as one constant, `FilerShape.REPLY_SCHEMA`: `{"items":[…]}`, every field required, nullable where it may be absent, `additionalProperties: false` throughout, `type`, `topic`, `link.kind`, `sure` and `direction` as enums. `FilerShape.MAX_ITEMS = 8`, `MAX_RELATED = 10`. Card 46 may trim the schema to what the API accepts.
4. **`FilingJson.parse(reply: String): List<FiledItem>?`**: strict; null when it is not the shape; never throws. An unknown `type` is `UNSURE`; an unknown `topic` is null.
5. **`FilingChecks.check(items, sentNote: String, offered: Set<Int>): Filing`**, where `Filing(items, codes: List<FilingCode>)`. `sentNote` is the note as it was sent (numbers blanked). In order:

   | Check | When it fails |
   | --- | --- |
   | At most 8 items | Keep the first 8; `TOO_MANY` |
   | `quote` is in `sentNote`, by `ExtractionChecks.quoteInText` | Drop the item; `QUOTE_NOT_FOUND` |
   | `title` not blank, at most 80 characters | Blank: the quote's first words. Long: cut at a word |
   | `thing`, `place`, `where` and each of `people` are said in `sentNote` (same test) | That field becomes null or is left out; `NOT_SAID` |
   | `tags`: lower case, at most 5, each at most 30 characters | Extra ones dropped |
   | `other_words`: at most 8, each at most 30 characters, not already a word of the note, no repeats | Extra ones dropped |
   | No tag, other word or title holds a long number (`NumberBlanking.holdsLongNumber`) | That value dropped; `LONG_NUMBER` |
   | `link.to` is in `offered` | Link dropped; `LINK_UNKNOWN` |
   | `WHERE_IT_IS` has `thing` and `where`; `LOAN` has `thing` and one person; `MEASUREMENT` has a reading | Becomes `FACT`; `MISSING_FIELD` |
   | `time` matches `HH:mm`, 00:00 to 23:59 | `time` becomes null |

   No items left means the caller has nothing to store (card 46 then keeps what the phone's rules filed).
6. `FilingCode` values are names only. Nothing here logs; no word of a note is in any code or exception.

## Out of scope

The request, the instruction, turning items into records, anything stored, any screen.

## Acceptance checks

- Unit (`FilingTest`): a full reply with one item of every type parses and round-trips its fields; each row of the table both ways; not-JSON, a missing field and a wrong type each give null; nine items; a quote that differs only in spacing and capitals passes; a quote with a blanked number (`[number 1]`) is found in a blanked note.
- `DateExpr.time` round trip in `ExtractionLogicTest`; a version 1 record still parses to the same value.
- All existing tests pass. No scorecard run is needed (nothing the app does changes).

## New wording (OWNER REVIEW)

None on screen. The topics' plain names are first shown by card 48 and are listed there.

## What was built, and what differs

Built 2026-12-23: `domain/Filing.kt`, `domain/Topics.kt`, `DateExpr.time`, `FilingTest`. 1262 unit tests run, 0 failed, 2 skipped; the scorecard gate passed. No app code calls it.

- Reply keys are `type, title, quote, topic, tags, people, place, thing, where, direction, when, readings, other_words, link, sure`; `when` has the fields of `DateExpr`; `direction` is `lent`, `borrowed` or `returned`.
- Besides an unknown `type` or `topic`: an unknown `sure` reads as low, an unknown `direction` as none, an unknown `link.kind` as no link. An extra field, or a code fence around the reply, gives null.
- A tag or other word over 30 characters is dropped, not cut. Repeated tags are dropped. Those drops and the dropped extras have no code.
- A title with a long number is replaced by the quote's first words (an item must have a title). One code is recorded for each thing that fails, so a code can appear more than once.
- `ExtractionJson` now writes `"time": null` in a date expression that has no time.
- The schema writes nullable fields as `anyOf` and carries no length limits; card 46 confirms what the API accepts.

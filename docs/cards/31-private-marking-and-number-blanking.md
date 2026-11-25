# 31 · Phone numbers are not secrets by themselves; long numbers are blanked before anything is sent

*Status 2026-11-24:* Committed and installed; typed notes checked on the phone 2026-11-24 (spoken numbers not tried). (An older status line below is as of its own date.)

**Status: built 2026-11-24 (JVM only; the phone check is still to do). See "What was built, and what differs" at the end. The owner accepted (2026-11-24) decision 3 in [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) (D90).** Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Small to medium (one to two days) |
| Suggested builder | Opus (it moves a privacy boundary) |
| Depends on | 27 |
| Needs the phone | Yes: two spoken notes |
| Needs an API key | No |

## Goal

"The plumber's name is Rick and his number is 555 0142" is an ordinary, findable note. And no run of six or more digits ever appears in text handed to a hosted model, whatever the note.

## Context

`domain/Sensitivity.kt`: any run of six or more digits returns `PERSONAL_CODE`, which marks the note Private. Private notes are left out of answers until the app gate exists (card 02), so the audit's "What's the plumber's number?" answered "I don't have a note about that" (2 of the 60 questions failed this way).

Today the rule protects one thing: a long number never leaves the phone. This card keeps that protection by a different means (blanking) and stops hiding the note from its owner.

`SendableText` is the only type a hosted call accepts, and `Sensitivity.sendable` is the only way to make one. Blanking there covers every present and future request by construction.

## Scope

1. **Narrow the automatic mark.** A digit run is not a reason for Private when it is phone-shaped (7, 10 or 11 digits, optionally grouped 3-4, 3-3-4 or 1-3-3-4) **and** a phone cue is within six words before it ("number", "phone", "cell", "mobile", "call", "text", "reach", "contact") **and** no secret or personal-code word is in the note (`SECRET_WORDS`, `PERSONAL_WORDS` unchanged). Every other long run is Private exactly as today. Spoken markers and the owner's own words are untouched.
2. **Blank on the way out.** `Sensitivity.sendable` returns text in which every run of six or more digits (the same `DIGIT_RUN`, including the price and comma exceptions) is replaced by `[number 1]`, `[number 2]`… in order, together with the list of originals. `SendableText` gains `restore(s: String): String`, which puts the originals back into a quote, title or answer that came from a model. The constructor stays private; the source-scan test that keeps `mint` out of other files stays.
3. The same blanking function is public as `Sensitivity.blank(text)` for card 40 (question text and note excerpts).
4. `ExtractionChecks.quoteInText` is given the blanked text when the extractor was hosted; quotes are restored before they are stored. Add `Attention.NUMBER_BLANKED` when a hosted record's reading or field would have needed a blanked number; the phone's own rules result is kept for that record.
5. **Existing notes.** A one-time pass, on the phone, lists notes that are Private only for `PERSONAL_CODE` and would no longer be: show them on one screen ("These 3 notes were marked private because they hold a long number. They look like phone numbers. Make them ordinary notes?") with a tick per note. Nothing changes without the tap. Each change writes a `MADE_PUBLIC` revision.
6. `docs/PRIVACY.md` "Private" and `docs/EXPLANATION_CARDS.md` "Private notes": change "a long number" to "a long number that is not a phone number", and add under "What does leave": "Numbers of six or more digits are blanked before a note is sent." (The second sentence is true only once a hosted call exists; write it as part of card 39 if that is built later, and say so in the hand-back.)

## Out of scope

Health and money topics staying on the phone (card 39). The app gate and showing Private notes in answers (card 02). Any change to what "Private" means (D68).

## Acceptance checks

- **Unit:** 30 notes: phone numbers with a cue (not Private); the same digits with "account number", "code", "PIN" (Private); a bare 10-digit run with no cue (Private); a card-length run (Private); prices and "16 by 25 by 1" (not Private, not blanked).
- **Unit:** `sendable` on a note with two long numbers yields `[number 1]` and `[number 2]`; `restore` on a quote holding `[number 2]` gives the original; no blanked text holds six consecutive digits (property test over random digit strings and groupings).
- **Unit:** card 13's test that a Private capture never reaches the transport still passes. A new test: with a fake hosted extractor, the request text for the plumber note holds no digit run of six or more.
- **Unit:** the one-time list selects only `PERSONAL_CODE` notes that pass item 1, and changes nothing until confirmed.
- **Scorecard:** "What's the plumber's number?" is answered with the quote; the gate-code and password questions are still P.
- **Real phone:** say "The plumber is Rick, his number is five five five, zero one four two" and "Private note the gate code is 4 4 7 1". The first is found by "What's the plumber's number?"; the second is still Private. Log it.

## Notes and risks

- A phone number is someone else's detail. With this card it stays on the phone in digits even when the note's words are sent. Say that in the hand-back so the owner can check the wording.
- The speech engine sometimes writes digits as words ("five five five"). Then nothing is a digit run and nothing is blanked. `NumberWords` can read such runs; treat a run of six or more spoken digits the same way if `NumberWords` already exposes it, otherwise record the gap in the log.

## What was built, and what differs

Built 2026-11-24. Scores: `docs/EXPERIMENT_LOG.md`, "Understanding scorecard", card 31. No schema change, no new dependency, no network code, nothing run on the phone. Full run: 1153 tests, 0 failed, 2 skipped.

**Built**

- `domain/Sensitivity.kt`: the phone exemption in `check` (item 1); `SendableText` is now a class (private constructor) holding the blanked note, the blanked context (`context`) and the numbers, with `restore`; `sendable(capture, context)`; `blank(text)` and `blank(fields)` for card 40; `onlyPhoneNumbers(text)`.
- `domain/NumberBlanking.kt`: finds and blanks long numbers and puts them back. `domain/BlankedRecords.kt`: item 4 (checks against the blanked words, `NUMBER_BLANKED`, restore).
- `model/Extractor.kt`: `extract(text: SendableText)` has no second argument. The context goes inside `SendableText`, so the word list, subject and metric names and to-do titles are blanked by the same call, with one numbering.
- `pipeline/ExtractionPipeline.kt`, `data/ExtractionRunner.kt`: the hosted path passes what was sent and the rules' result; the runner settles the hosted records through `BlankedRecords`.
- `model/hosted/Anthropic.kt`: `GatedPoster`, the one poster the app uses, refuses (`LongNumberRefused`) any body that still holds a long number, after undoing JSON escapes, before the gate counts it or anything opens.
- Item 5: `domain/PhoneNumberReview.kt` (which notes, and the wording), `CaptureDao.privateForPersonalCode`, `CaptureRepository.phoneNumberNotes` and `makeOrdinary`, `ui/PhoneReviewScreen.kt`, a line on the Notes tab, `Settings.phoneReviewDone`.
- `Dbg` codes `NUMBER_BLANKED`, `LONG_NUMBER_REFUSED`, `PHONE_REVIEW` (counts only).
- `docs/PRIVACY.md` and `docs/EXPLANATION_CARDS.md` (item 6, first half).
- Tests: `NumberBlankingTest` (the rule over 30+ notes, every written and spoken form, a 3,000-case property test, fields, put-back, item 4, the last door) and `PrivateNumbersTest` (the request a fake hosted model builds for the plumber note, through the app's gate; Private notes never reach it; the one-time list; the button; the screen). Existing test fakes take the one-argument `extract`.

**What happens to existing notes on upgrade**

Nothing changes by itself. The new rule decides only for notes saved or checked from now on (a new note, or a recording when its words are written out). Notes already marked Private stay Private. The Notes tab shows one line, "N private notes look like phone numbers. Review", only if some note passes **all** of these:

- it is live and Private, and the reason stored is `PERSONAL_CODE` (never `SAID` or `AUTO_SECRET`, so a spoken marker, a password word or one of his "always private" words never qualifies);
- it has no `MADE_PRIVATE` or `MADE_PUBLIC` revision (he never switched Private for it);
- neither its words nor its words as first heard are Private under the new rule, with his own private words (so no marker, code, PIN, password, account, card or the like is in it);
- it holds at least one run of six or more digits, and every one is a phone number with a phone word before it.

The screen lists them with a tick each, none ticked. "Make the ticked notes ordinary" changes only ticked notes and checks each again inside the transaction; each change writes `MADE_PUBLIC`. "Keep them all private" changes nothing. Either answers the list for good; "Not now" or Back shows it again next time.

**One kind of note cannot be told apart, and is guarded only by the tick:** before this card, a note he marked with the Private button while saving, or tapped Private on just after saving, was stored as `PERSONAL_CODE` when it also held a long number (the rule's reason was written first, and tapping an already-Private note did nothing). If such a note holds only a phone number it can appear on the list. The screen says "If you made one private yourself, leave it unticked." From now on that cannot happen: his button is stored as `SAID` first, and tapping Private on a note that is Private for an automatic reason changes the reason to `SAID` and writes `MADE_PRIVATE`.

**Differs from, or adds to, the card**

- **Blanking is wider than `DIGIT_RUN`, on purpose, and has no price or comma exception.** D90 says every number of six or more digits. So "$1,250,000" and "1,250,000" are blanked (they are still not Private), as are digits with dots, brackets, colons, slashes, bars or plus signs between parts (at most three marks between two parts), line breaks, full-width and other scripts' digits, an "O" between digits, spoken digits ("five five five, zero one four two", "double five", "oh") and spoken magnitudes ("three hundred thousand"). Prices and measurements under six digits ("$24.99", "16 by 25 by 1", "7.4") are not blanked. The cost: a hosted model would not see a price of a million or a date written 2026-11-24; the rules' reading is kept for it (item 4).
- **The spoken-digits gap is closed for blanking** by `NumberBlanking`, not `NumberWords` (which ends a run at a comma, so it would miss the card's own example). For the Private mark nothing changed: spoken digits never made a note Private and still do not.
- **A phone-shaped number is narrower than the card:** 11 digits must start with 1 (1-3-3-4 too). The phone word is within six words before the run, with its plural and verb forms ("numbers", "called", "texting", "cellphone").
- **The words that keep a phone-shaped number Private are wider than `SECRET_WORDS` and `PERSONAL_WORDS`**, which are unchanged and still apply first: code, PIN (any case), password, combination, account, card, licence, policy, member, serial, ID, passport, tax, bank, IBAN, SWIFT, VIN, credit, debit, insurance, alarm, gate, locker, lock, safe, door, garage, keypad, wifi, secret, private, confidential. Any of them anywhere in the note keeps today's behaviour.
- **Item 4's "the phone's own rules result is kept for that record"** is read as: a hosted record that needed a blanked number (a reading's value, metric or unit holds one; a reading has no number and its quote holds one; a date holds one) is replaced by the rules' records whose quote overlaps it, the first marked `NUMBER_BLANKED`. If no rules record overlaps, the hosted record is kept with the numbers put back (a reading's number read from its restored value) and marked `NUMBER_BLANKED`. A field that only held a placeholder (an item, a place) is restored and not marked. `extraction.output_json` keeps the model's reply as it came, with placeholders.
- **The last door (not in the card).** Blanking is applied at `Sensitivity.sendable`, the one way into a hosted extractor; `GatedPoster` also refuses any body with a long number, so the older `HostedStructurer` and `HostedAnswerer`, which take plain strings and are not wired into the app, cannot send one either. A refusal is a failed hosted call (the note keeps the rules' filing). A future request that itself needs a six-digit number (a large `max_tokens`, say) would be refused.
- The one-time list has a "Not now" button; the card named only the question and the ticks.
- The scorecard: "What's the plumber's number?" is A (quoted) in the probe set but B in the whole corpus, because a Private note also matches and card 29 does not quote then. The corpus and the scorer were not changed.

**New sentences for the owner to review**

1. These 3 notes were marked private because they hold a long number. They look like phone numbers. Make them ordinary notes? (One note: "This note was marked private because it holds a long number. It looks like a phone number. Make it an ordinary note?")
2. An ordinary note shows in answers, and may be sent to a hosted model if you switch one on. Nothing changes unless you tick a note. If you made one private yourself, leave it unticked.
3. Make the ticked notes ordinary · Keep them all private · Not now
4. 3 private notes look like phone numbers. · Review (one: "1 private note looks like a phone number.")
5. 1 note is now an ordinary note. / 3 notes are now ordinary notes. / Nothing changed. Those notes stay private.
6. `docs/PRIVACY.md`: "a long number that is not a phone number", and "A phone number said with a word such as "number", "phone", "call" or "text" before it does not make a note private by itself (D90), unless the note also mentions a code, a PIN, an account, a card or the like. Such a note is an ordinary note: you can find it, and if a hosted model is ever switched on its words may be sent, with the phone number taken out first."
7. `docs/EXPLANATION_CARDS.md`: "Marked private because it looks like a <… / long number that is not a phone number / …>", and the one-time list above.

A phone number is someone else's detail. With this card it stays on the phone in digits even when the note's words are sent: a model would see "his number is [number 1]".

**Known ways a long number could still leave** (each needs a hosted call, which does not exist yet)

- Digits mixed with letters other than "O" ("AB12CD34EF56", "555-0l42" with a letter l).
- Parts separated by a word ("555 then 0142"), by more than three marks, or by a character not in the list (a quote mark, for one).
- Two short numbers in different fields with other words between them in the request ("Word list: … 555" and "Note: 0142 …"). Fields that touch are blanked together.
- Digits the speech engine wrote as other words ("for", "to", "won"), digits in another language, Roman numerals, and digit characters that are not decimal digits (circled or superscript).
- Not a leak, but a known limit: a literal "[number 1]" already in a note would be filled in on the way back.

**Not done**

- Item 6's second sentence ("Numbers of six or more digits are blanked before a note is sent.") under "What does leave", and the `Outbound.EXTRACT_NOTE` wording: card 39, when a hosted call exists.
- The phone check.

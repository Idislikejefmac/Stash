# 31 · Phone numbers are not secrets by themselves; long numbers are blanked before anything is sent

**Status: accepted 2026-11-24, not built. The owner accepted (2026-11-24) decision 3 in [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) (D90).** Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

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

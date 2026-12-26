# 49 · Turning the filer on: its switch, its wording, its registration

**Status: written 2026-12-23, built on the PC 2026-12-25 (see the end), not installed. Do not install before the owner has read the wording below and been told what is sent.** Step 2, slice 6 (list in [44](44-filer-reply-shape.md)). Design sections 4.4, 6, 9; D96, D97, D98, D100.

| | |
| --- | --- |
| Size | Small to medium |
| Suggested builder | Sonnet |
| Depends on | 46, 47 (48 is independent) |
| Needs the phone | Yes, with the owner, one step at a time |
| Needs an API key | The owner's, already on the phone. The builder sends nothing |

## Goal

New notes are filed by the model when, and only when, the owner has turned on a switch that says what it sends. Everything else about capture is unchanged: saved first, filed at once by the phone's rules, then filed properly when the model can be reached.

## How it stays silent until the owner acts

- A new capability, `MODEL_FILING`, **off by default** (`defaultOn = false`; its stored switch is absent on the owner's phone, so it reads off after the install).
- `Outbound.EXTRACT_NOTE` moves to that capability, so `GatedPoster` itself refuses a filing request while the switch is off, whatever the pipeline does.
- Filing needs all of: this switch, the model switch (`HOSTED_MODEL`, since `activeKey()` is null without it), a key, a network, and room under the monthly limit.
- Turning it on files **only notes made from then on**. No existing note changes state (test). Earlier notes are card 50.
- `FilerStaysOffTest` (card 46) is replaced by `FilerOffByDefaultTest`: with the model switch on, a key saved and no stored value for the new switch (the owner's phone today), saving a note posts nothing; with the switch on it posts once as `EXTRACT_NOTE`; switched off again, a waiting note is settled by the rules and nothing more is posted.

## Scope

1. `Capability.MODEL_FILING` with its plain name and "without it" sentence. It then appears by itself in Settings, in "What leaves my phone", in "Turn everything off" and in the settings backup; check each. A restored backup may turn it on only if it was on in that backup, and a key is never restored.
2. `Container`: `hostedExtractors` supplies `AnthropicFiler(poster, { settings.activeKey() }, spend::add)`; the pipeline's `hostedOn` reads `MODEL_FILING`; `canSpend` as card 46.
3. `Outbound.EXTRACT_NOTE`: new `sends` text. `LeavesMyPhone`: the "switch on but no key" rule now covers both capabilities that need the key. The row shows this month's count, as every row does.
4. Explanation card for the switch (five lines, `ExplanationTexts`), in every live state: off; on; on with the model switch off; on with no key; at the limit.
5. **Waiting line** on the main screen, drawn only when its count is above zero: non-private notes saved but not yet filed by the model, with the reason (no network, limit reached, key refused). Private notes are never counted here: they are never waiting.
6. `Capability.HOSTED_MODEL` keeps its name and card (questions). The two switches share one key and one monthly limit of $2.
7. Documents, in the same change: `docs/PRIVACY.md` "What does leave" (a new note's words, the day it was made, the word list, up to ten related earlier items with their dates; 30-day deletion by Anthropic), `docs/EXPLANATION_CARDS.md`, the card's own "What was built". `00-READ-FIRST.md` rule 4 still says "the word list only" and "never told the date": add a dated line that D96 and D97 changed that.

## Order of events (lead session)

1. Built and tested on the PC. The owner is shown the wording table and the "what is sent" row, and told the cost.
2. With the owner's yes: `:app:scoreFiler -Pcases=20` on invented notes (a few cents). Read the result; log it.
3. Safety copy, `installDebug` over the top. Check over adb that the switch reads off and the count of `EXTRACT_NOTE` is zero.
4. The owner turns the switch on and says one new note. Check: "What leaves my phone" shows one; `peek.py` shows the items; the Changes list and Lists behave. One step at a time; log each.

## Acceptance checks

- Unit: `FilerOffByDefaultTest` (above); the card 23 tests (every capability has a card, every outbound kind a row); "Turn everything off" turns this off; the settings backup round trip.
- Unit: the waiting line's count and reason in each state; zero draws nothing; a Private note is never counted.
- Unit: turning the switch on leaves every existing capture's `extract_state` as it was.
- All existing tests; the scorecard gate.

## New wording (OWNER REVIEW, needed before the install)

| Where | Words |
| --- | --- |
| Switch name | "Let the model sort new notes" |
| Without it | "The phone sorts each note by its own rules, as it does now." |
| Card: what you get | "Each new note is sorted into to-dos, reminders, ideas, musings and more, with a topic, and with extra words so that loose questions find it. A note that finishes or corrects an older one is linked to it." |
| Card: what it sends | "The words of each new note, the day you made it, your word list, and up to ten of your earlier notes that look related (your words and their dates). Never a Private note, never audio, pictures or your location. Numbers of six or more digits are blanked first." |
| Card: if it's off | "Notes are still saved and sorted by the phone. Nothing is sent when you add a note." |
| Card: what it costs | "About a fifteenth of a cent a note, from your own key. It shares the $2 monthly limit with questions." |
| State lines | "Off." · "On. 14 notes sorted this month." · "On, but the model switch is off, so nothing is sent." · "On, but there is no key, so nothing is sent." · "This month's limit is reached. New notes are sorted by the phone until next month." |
| "What leaves my phone" row | "Sorting a note" with the "what it sends" sentence above |
| Waiting line | "3 notes are waiting for the model (no network)." · "… (this month's limit is reached)." · "… (the key was refused)." |
| Anthropic's keeping | The sentence the model card already uses for questions (deleted within 30 days, kept up to 2 years if flagged), reused word for word from `ExplanationTexts` |

## Risks

- The cost sentence is the design's estimate; replace the figure with the measured one from step 2 before the owner reads it.
- A note is sent without the owner seeing its words first when it is spoken; a misheard Private name may not be recognised (the same limit D102 accepted for questions). The card's "what it sends" does not say this; the owner may want it to.

## What was built, and what differs

Built 2026-12-25 on the PC, with invented notes and a pretend service. **Nothing was sent, and nothing is on the phone.** 1455 unit tests, 0 failed, 2 skipped; the scorecard gate passed with the same totals.

| Part | Where |
| --- | --- |
| Switch, off by default | `Capability.MODEL_FILING`; `Outbound.EXTRACT_NOTE` moved to it |
| Words | `domain/ExplanationTexts.kt` (card, row), `domain/FilingWords.kt` (state and waiting lines) |
| Wiring | `data/Container.kt` (`AnthropicFiler`, `hostedOn`, `sendFrom`), `data/FilingWaiting.kt` |
| Screens | Settings card; waiting line on Ask and Notes (`ui/MainActivity.kt`, `ui/MainViewModel.kt`) |
| Test | `FilerOffByDefaultTest` (replaces `FilerStaysOffTest`) |
| Filed scorecard | `understandingGate -Pfiled=<recording>`; `scoreFiler -Pset=scorecard` makes the recording |

Differences from the card, and cases it left open:

- **Only notes made after the switch was turned on are sent**, also when an older one is read again (a corrected word, "Read it again", a recording written out later, a restore). The moment is kept on the phone, not in a backup; turning the switch off forgets it. Card 50 will have to lift this for the notes it files.
- "What it sends" is followed by the question card's two sentences (who receives it, how long it is kept), because its "It deletes them" needs the sentence before it.
- "It does not sort your notes yet." is removed from the question card: it is no longer true.
- A waiting note whose try failed for another reason than network, limit or key says "(it will try again)" (new wording).
- With filing on and the model switch off, the "What leaves my phone" row shows the card's state line for that.
- A note waiting for a network is now settled by the rules at once when filing is off, not only when the network returns. A change to either model switch or the key asks for a pass at once.
- **A reminder with a time and no day** ("at 3") was never nudged. Fixed 2026-12-25: it is due on the day that time next comes (that day if still ahead of the note, else the next), so the daily reminder picks it up (`Projector.taskRow`; log).

### Lead check and the owner's word (2026-12-25)

- The owner was shown the switch name and the "what you get", "what it sends" and cost lines (with "a fifteenth of a cent"), and the spoken-note limit, and typed: "wording ok". Not shown yet, so not approved: the "without it" and "if it's off" lines, the state and waiting lines, the singular forms, "(it will try again)", and the removal of "It does not sort your notes yet." from the question card.
- Tests rerun by the lead: 1455, 0 failed, 2 skipped; ordinary gate passes.
- The never-noted floor: missed at first with notes filed by the model (N 3, floor 5), **met after a fix on 2026-12-25** (N 5; A 44, B 39, C 6, P 7, M 11, W 0, I 0; log, "the filed scorecard passes"). A note's added search words no longer count as the note mentioning a place, nor make it a closest note for a "when did I last" or "did I" question about something else.
- Done 2026-12-25 (second session): the reminder with a time and no day (above); `HOSTED_SETTINGS` gains "If "Let the model sort new notes" is on, each new note goes too, with up to ten earlier notes that look related."; the question card's cost line ends "once questions and note sorting together have cost $2." 1467 tests, 0 failed, 2 skipped; both scorecards pass with unchanged totals.
- The owner was shown, in that session, everything listed above as not shown, and the two changed sentences, and typed: "wording ok". **All of this card's wording is approved.** Still open before the install: a safety copy; the owner's `install ok`.
- Measured cost: $0.108 for 171 requests, about a sixteenth of a cent each.

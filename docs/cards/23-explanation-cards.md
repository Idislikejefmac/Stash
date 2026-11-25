# 23 · Explanation cards and the "What leaves my phone" screen

*Status 2026-11-24:* Installed and checked on the phone in part (2026-11-24). (An older status line below is as of its own date.)

Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

## Goal

Wherever the owner switches something on or off, the app says in five plain lines what he gets, what it sends and to whom, what is lost without it, and what it costs. One screen lists, live, every kind of thing the app is able to send and whether it is on.

## Depends on

13 (the capability list and the outbound register). Best built with the hardening block, after 04 so that there is a real outbound request to show. Cards built later add their own card text and register rows as part of their own scope.

## Context

The wording is written already, in `docs/EXPLANATION_CARDS.md`. This card puts it in the app and keeps it true by construction. Do not rewrite the wording while building; if a sentence is false for the code as built, stop and say so in the hand-back.

Card 13 made two registers: `Capability` (every optional ability, its permission, its "without it" sentence) and `Outbound` (every kind of request that can leave the phone; `HttpPoster` refuses a request that does not name one, and counts each).

## Scope

1. `ui/explain/ExplanationCard`: a composable taking a `CardText(title, youGet, sends, ifOff, costs)` and the capability's live state (switch, permission granted or not, any live figure). Five labelled lines, always in the same order. "Nothing leaves your phone" and "Nothing" are shown in full, never left blank.
2. `domain/ExplanationTexts.kt`: one `CardText` per capability, copied from `docs/EXPLANATION_CARDS.md`, with named slots for the live values (`provider`, `cents`, `period`, `count`, …). Strings live here, not scattered in screens.
3. Settings → "What Stash may use" (card 13's list) shows each capability as its card. Turning a switch on that needs a permission shows the card first, then Android's permission dialog; if the permission is refused, the card's state line says so and the switch stays off.
4. The same card is shown at the point of use the first time a capability matters (for example the first time he taps the camera button), with **Turn on** / **Not now**. "Not now" is remembered for a month.
5. `ui/explain/LeavesMyPhoneScreen` (behind the app gate): the header sentence, one row per `Outbound` kind (destination, what is sent, on or off, count this month, last time), the three fixed paragraphs, and **Turn everything off**. Each active watch (card 19) is its own row. Rows for kinds whose cards are not built yet do not exist, because their enum values do not exist yet.
6. `ProviderFacts` (in `model/hosted/`): per provider, the lines the card shows (trains on input or not, retention, price per 1,000 notes at the median note size, link to terms) and a `checkedOn` date. Older than 365 days → the card adds "Check <provider>'s current terms".
7. Replace card 10's planned in-app privacy page with a link to this screen plus the "short version" text from `docs/PRIVACY.md`.

## Out of scope

New capabilities. Changing what is sent. Onboarding flows for other people.

## Acceptance checks

- **Unit:** every `Capability` has a `CardText` with all five lines non-empty; every `Outbound` kind has a row description. Adding an enum value without text fails the test.
- **Unit:** with every sending capability off, the header reads "Nothing leaves your phone" and `HttpPoster` refuses every kind.
- **Unit:** "Turn everything off" sets each sending capability off and cancels the watch worker.
- **Unit (Robolectric):** the screen renders counts from a seeded `outbound_count`; an over-age `checkedOn` shows the "check current terms" line.
- **Real phone, S25 Edge:** read every card on the phone at 200% font size: nothing is cut off. Turn the hosted model off and on: the row changes at once. Make one note with the model on: the count rises by one. Ask the owner whether any sentence is unclear or untrue and write his words in `docs/EXPERIMENT_LOG.md`.

## Notes and risks

- The value of this screen is that it cannot lie. If a later card adds network code that does not go through `HttpPoster` with an `Outbound` kind, card 13's source-scan test must fail; check that it does.
- Keep it to five lines. A sixth line is a sign the capability is doing two things and should be two capabilities.

## What was built, and what differs

Built 2026-11-24 on the PC (JVM and Robolectric tests only; nothing installed, no phone check run). No new dependency, no schema change. Card 04 (the real hosted request), card 02 (the app gate) and card 19 (watches) are not built, which shapes several items below.

**Files added**
- `domain/ExplanationTexts.kt`: `CardText` (title and four lines, always in order), `CardLive` (the live slots: `provider`, `termsLink`, `recordingRoute`, `recordingKbPerMinute`, `recordingsCount`, `recordingsBytes`, `modelMegabytes`, `lockScreenFirstTask`), `ExplanationTexts.of(Capability, CardLive)` and `ExplanationTexts.row(Outbound)` as exhaustive `when`s with no `else` (a new enum value without text does not compile; the test also checks for `else`), `PermissionNames` (Android's names), `CardState.line` (the state line).
- `domain/LeavesMyPhone.kt`: the header rule, the rows (on first, with "On · N this month · last today 9:14" or "Off"), "Turn everything off" (every capability that gates an `Outbound` kind), the fixed paragraphs.
- `domain/FirstUse.kt`: "Turn on" remembered for good, "Not now" for 30 days.
- `model/hosted/ProviderFacts.kt`: `ProviderFacts` and `Providers.ANTHROPIC` (checked 2026-11-11), the provider line, "Check Anthropic's current terms" after 365 days.
- `ui/explain/ExplanationCard.kt` (the card, and `ExplanationDialog` with Turn on / Not now, scrolling so it is whole at 200%), `ui/explain/LeavesMyPhoneScreen.kt` (`leavesModel`, the screen; a row opens its card).
- `data/Capabilities.kt`: `FirstUseStore` (`PrefsFirstUseStore` in the `first_use` preferences file, `MemoryFirstUseStore`); `Container.firstUse`.
- Test: `ExplanationCardsTest` (18).

**Wired in**
- Settings: a "What leaves my phone" button at the top; "What Stash may use" draws each capability as its card (except `VOICE_RECORDING`, still 26j's switch row in Voice notes: card 26k makes it a card). Turning on a switch whose permission is not allowed shows the card, then Android's dialog; refused, the state line says "The Camera permission was not allowed, so this stays off." and the switch stays off. The hosted model's card carries the provider line. The 16f stopgap disclosure line under the picture-text switch is no longer drawn (the card says it); `PictureTextRules.DISCLOSURE` stays because a 16f test pins it (card 16k removes it).
- First use: only the main screen's "Take a picture" button, while the Camera permission is not allowed. The capture-screen and share-screen camera buttons are card 16k's.

**Where the screen differs from the card**
- `HttpPoster` and `outbound_count` were already card 13's; the screen reads them. The header counts kinds whose capability is on (what the gate would let through). **Nothing in this build actually sends**: no hosted extractor is registered (`NoHostedExtractor`) and the Ask screen never calls `HostedAnswerer`. So with the hosted model on (the default) the header says "2 things can leave your phone" while the hosted card says "Nothing yet". The screen errs towards saying more can leave, never less. Card 04 resolves it.
- The header follows card 16k item 5 already: while "Read the words in pictures" is on (default on) it reads "Nothing you chose to send leaves your phone. One thing leaves by itself: see below.", and 16k's paragraph is shown, cut to the text reader (no barcode reader is built). Without that the header would be untrue whenever the reader is on.
- "Turn everything off" turns off `HOSTED_MODEL` (the only sending capability). No watch worker exists to cancel (card 19).
- The price per 1,000 notes is left out of the provider line: no request has been made, so the median size is not measured.
- Item 7: card 10's planned page is replaced by a note in card 10; the short version of `docs/PRIVACY.md` is not put in the app (it is stale: "today's prototype keeps no sound at all", watches and product lookup).
- Behind the app gate: **stopgap**. The screen lives inside `MainActivity` (unlocked phone, `FLAG_SECURE`) until card 02.
- MainActivity still asks for the microphone, notification and location permissions at first launch without a card; left as it was.

**Sentences of `docs/EXPLANATION_CARDS.md` not true of the code as built** (left out or replaced; each marked `OWNER REVIEW` in the code)
1. A model to understand your notes: all of "What you get" (sorted by a model; questions get a sentence); "What it sends" (nothing is sent; the built request carries the note's words and the word list only, not names of things or to-do titles); "What it costs" (cents, a monthly limit, this month so far). Replaced by "Nothing yet" lines. "If it's off": "Questions return matching notes as a list." dropped (questions the router knows get a sentence, model or not).
2. Where you were: "…build your outings from your notes, and show your shopping list when you are at the shop" and "Outings are pieced together from the place names you speak." (cards 17, 18, 11 not built). Also "answer 'what was that bottle at Total Wine?'" (no place lookup by name in Ask). Kept: "Each note remembers where you made it."
3. Reminders: "On the lock screen a reminder shows a count, not your words." is untrue while "Show the first task on the lock screen" is on; a second form is shown then.
4. Rows: "Sorting a note" sends "the note's words and your word list" (not names of things or open to-do titles); "Answering a question" sends "your question and the words of up to three matching notes" (whole notes, not short excerpts).
5. 16k's "Sent without asking each time" paragraph names a barcode reader and codes; none is built.
6. "Never sent, whatever is switched on": kept, but "Export notes as text" hands every note (Private ones and coordinates included) to the app he picks; a stopgap line under the paragraph says so. Also "usage statistics … (there are none)" sits beside the reader paragraph about Google's usage figures; kept as written, for the owner to judge.
7. Not checked and kept as written: "About 250 KB of storage a picture" (16k item 2 measures it), "About 4 MB of the app's size" (16k), and Pictures' "The app reads any printed words in it…" (true only while the reader is on).

**Wording added (for the owner to review)**: the four "Nothing yet" lines of the hosted card; the card "Add a note from the lock screen" (no card existed; also added to `docs/EXPLANATION_CARDS.md`); the reminders lock-screen variant; the state lines ("Not working yet: the <permission> permission is not allowed.", "The <permission> permission was not allowed, so this stays off."); the provider caveat ("If it flags a request as breaking its usage rules, it can keep it for up to 2 years."); the Export line on the screen. The camera and picture-reader cards are 16k's text, added to `docs/EXPLANATION_CARDS.md` as 16k asks.

**Hooks for 26k and 16k**: both add text by editing the `when` branch of their capability in `ExplanationTexts.of`; live figures go in `CardLive` (26k: the state line "On · 214 recordings, 34 MB · <model>", the locked-phone and screen-off variants; the recordings figures, per-minute size and model size slots exist already). 26k draws `VOICE_RECORDING` as an `ExplanationCard` in place of `VoiceRecordingSwitchRow` and wires first use through `vm.firstUseDue/firstUseTurnOn/firstUseNotNow`. 16k wires first use on the other camera buttons, replaces "About 250 KB" with the measured slot, removes `PictureTextRules.DISCLOSURE`, and adds the barcode words to `LeavesMyPhone.READER` when card 21 exists.

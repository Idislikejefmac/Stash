# Design audit, 2026-12-25

Independent audit by a Fable agent at the owner's request. It read the design, the cards, the code and, for the first time, the owner's real notes (a scratch copy of `stash-safety-46`, deleted afterwards). Nothing in the app, tests, cards or other documents was changed. Every example sentence here is invented; real notes appear only as counts and shapes.

## Page one: for the owner

**"Are we actually making those changes?" Yes, and most of it is built, but none of it is working on your phone yet.**

The small linked database you describe is the accepted design (kinds and linked events, 23 December). Since today's install your phone has the tables: for each thing a note says, what was done (bought, ate, visited), the day, the place, and one row for each thing named. The code that answers "when did I last buy chicken" from those tables exists, and I ran it on invented notes: it answers with the day, the thing as you said it and the shop, with your note quoted underneath. It needs no network to answer.

On your phone those tables are empty. All 126 sorted items have no "what was done", no day and no things. Three things are in the way:

1. **Nothing fills the tables.** Only the hosted model can pick the things, the shop and "bought" out of a spoken sentence. That switch (card 49) is built but not installed.
2. **Nothing sorts the notes you already have** (card 50, not built). Your chicken is in those. About 15 of your notes are purchases; the phone's own rules filed 11 of them as "other".
3. **The phone recognises too few ways of asking.** I tried 44 natural wordings of this kind of question; 11 are recognised. "When was the last time I purchased chicken" is one of the 11. Your two purchase questions of 23 December are not: one says "some of the", and both end in "and when".

**"Is there a better, more efficient on-device way?" No. The linked tables are the right shape, and I would not change the storage.**

- Word search cannot tell "bought" from "need to buy", or which note is the last one. Linked tables can, exactly, from dates the phone keeps.
- "Meaning search" (a small model on the phone that matches by sense) would help find a note that uses different words from the question. It cannot decide "last", "bought" or "at Costco", and it does nothing for misheard words. Worth having later, not now.
- A language model on the phone that could do the sorting is too large for a mid-range phone (your decision D81).
- Speed and size are not a concern. You have 122 notes with words, about 4,000 words in all. Any method is instant at this size and at a hundred times this size.

What is weak is not where the facts are kept. It is getting them in (mishearing, long run-on lists) and recognising the question.

**The reminder ("get the mail when I go on my next errand"): not there, and the design had no plan for it.** Today it would be saved as an ordinary to-do. Nothing knows what an errand is, and nothing brings a to-do up when you go out. A to-do tied to a shop is in fact never brought up at all: it waits 45 days and then moves to "Stopped asking". Your one real to-do of that kind does that within a day of this audit, never having been mentioned. A first version needs no location: you often say "I'm at the shop" or "I'm heading to the shop" into Stash (on 8 of your 31 days with notes), and that is the moment to show "while you're out: ...".

**The five findings that matter most**

1. **The tests do not look like your notes.** The invented test notes are 9 words long on average and never longer than 19. Yours are 22 words on average; more than half are longer than the longest test note; a shop note can list 14 things in one breath, and about a quarter hold a misheard name. Every "passed" so far was measured on the short, clean kind.
2. **One way to get a confidently wrong "last time".** If a newer note names the thing in words the sorter did not keep, the phone gives the older date with no warning. I reproduced it.
3. **A date still to come is stored as last year.** "Booked the dentist for March the 9th", said in February, is put on the 9th of March a year ago. One of your notes already has this.
4. **A long shopping list is cut at eight things.** Two or three of your ten shop notes name more.
5. **For your own example the answer would come out weaker than you expect.** When you say the shop in one note and list more things a few minutes later without naming it, the second note is treated as a guess and never leads the answer about that shop.

**What I recommend building next**

Tonight, on the PC, nothing sent, no cost: fix findings 2 and 3; widen the question wordings; write test notes shaped like real ones; build card 50 (earlier notes), changed so it carries the shop across notes made minutes apart. Then, with your yes: install, switch sorting on, sort the earlier notes (about 10 cents for all of them), and ask your question on the phone. After that: errand to-dos, a screen to say two heard names are the same place, and a way for the model to read only your question (not your notes) when the phone does not recognise the wording.

---

## 1. How this was checked

| What | How |
| --- | --- |
| The real notes | Copy of `stash-safety-46/databases/stash.db*` in the scratch folder, read with `python -I` and `sqlite3`. Database version 6: 134 live notes (122 with words, 12 without), 126 records, 11 names, 10 to-dos, 16 questions asked, 0 `record_thing` rows. Notes run from 2026-11-11 to 2026-12-25 |
| The code path | Read `ask/Router.kt`, `ask/Walk.kt`, `ask/WalkWords.kt`, `ask/Lookups.kt` (walk), `ask/AskEngine.kt`, `data/AskRepository.kt`, `domain/Filing.kt`, `model/FilerScript.kt`, `domain/Projector.kt`, `domain/DateResolver.kt`, `domain/RelatedPicker.kt`, `domain/NudgePlan.kt`, `domain/TaskRules.kt` |
| Behaviour | A temporary probe test (deleted) ran the real `Router.walk` over 44 wordings and the real `AskEngine` over hand-filed invented notes shaped like real ones. One Gradle run, that test class only |
| Design and history | `ASSISTANT_DESIGN.md`, `KINDS_DESIGN.md`, cards 11, 50, 53, 54b, the experiment log from 2026-12-23 on, D12, D21, D39, D62, D81, D95 to D104 |

## 2. From a spoken note to the answer: each link

Question traced: "When was the last time I purchased chicken", with and without "at Costco".

| Link | State | Evidence |
| --- | --- | --- |
| Note saved, words written out | Works | 122 of 134 notes have words; 9 voice notes came out with no words (finding 12) |
| Phone rules file it | Works, but understands little of real speech | 93 of 126 records are `OTHER`, 117 are `LOW`. Rules give no act, day or things by design |
| Model files it (`act`, `day`, `things`, place, kinds) | Built, measured on invented sentences only, **not installed** | Card 52 floors met on 72 sentences (log, 2026-12-25); none longer than 15 words or with more than 4 things |
| Things stored one row each | Built; **cut at 8** | `FilerShape.MAX_THINGS = 8`, `Filing.kt:59`, `:374` |
| Earlier notes filed | **Not built** (card 50) | Real database: `act` null on 126 of 126, `record_thing` 0 rows |
| Question recognised | **Narrow** | 11 of 44 wordings (appendix); 1 of the owner's 3 real purchase questions |
| Walk finds the last purchase | Built and careful; two defects (findings 2, 3) | `Walk.kt`; probe |
| Wording not recognised, key present | Goes to the assistant; its `search` cannot yet ask by place, thing or act (card 53 D not built), and its answer must pass the strict word check | Of the 2 real model answers, 1 was right and 1 was rejected (`ANSWER_WORD_NOT_FOUND`) |
| A name heard two ways | **No way to join them** | Probe, with the design's own example (`KINDS_DESIGN.md` section 9): place stored as "fries", asked as "Fry's" or "Frys": "I couldn't find a note about that" |

With notes filed and a recognised wording, the probe gave the right day, thing and shop for the place-less question, and for "at Costco". So the middle of the chain is sound. The ends are not.

## 3. Findings, ranked by threat to the core promise

**F1. The measurements rest on notes that do not resemble real ones. Risk (the largest).**
- Evidence: invented corpus `eval/notes.jsonl`: 120 notes, median 9 words, longest 19. Filer set `filer/kinds.jsonl`: 72 sentences, median 7, longest 15, at most 4 things. Real notes with words: median 22, a quarter over 45, longest 186; 69 of 122 are longer than any corpus note. About 45 are diary-style accounts of a day with several facts each; shop notes list up to about 14 things with no pauses; about a quarter hold a misheard name; in about half the shop notes the speaker says "we", not "I".
- Shapes the invented sets lack: a place said twice in one breath, differently ("I'm at X and I'm at Y"); a follow-on note that adds to the list a few minutes later; a purchase mentioned later in passing ("the fish we bought at X"); a dish planned that contains a bought thing's name ("going to make chicken soup"); a to-do buried in a long account; the same note said two or three times.
- Change: card 58 below, a real-shaped invented set, used for the filer measurement and the walks' scorecard group. With the owner's yes, a rehearsal that files a copy of the real notes on the PC (section 8).

**F2. The walk can state an older "last time" as fact when a newer filed note names the thing outside its stored quote. Defect in what is built (confidently wrong).**
- Evidence: `Walk.kt:214`, `text(r)` is `title + quote` for a filed row and the whole note only for an unfiled one. `namesThing` and `namesPlace` use it. Probe: an older purchase with thing "chicken"; a newer filed purchase at the same shop whose list was long, whose item quote stopped before the last thing. Answer: the older date, no "a newer note may change this". When the quote does hold the word, the warning appears as designed.
- When it happens: the model splits a long note and one part is dropped by a check (`QUOTE_NOT_FOUND` is likelier on long, garbled speech), or the quote covers only part of the list. `PARTLY_FILED` is set on the record but the walk does not read it.
- Change: in the doubt checks, a filed row also counts by its note's whole words. Card 55.

**F3. A said date that is still to come is stored as the year before. Defect in what is built.**
- Evidence: `DateResolver.resolveHappened` (`:165` to `:191`) takes "the most recent such date that is not in the future"; `resolveDay` (`:199`) uses it for `record.day`. Real database: a note that names a day two days ahead has `happened_on` a year earlier. Of the 5 dates the rules set on real notes, 3 are right, 1 is a year off, and 1 is the date of a different event mentioned in the same sentence.
- Effect once filed: a purchase made for a coming day ("got flowers for the 9th") would be given as bought a year ago.
- Change: when the nearest such date is ahead of the note, give no day (the walk then says "this note gives no clear day"). Card 56. In the instruction: a time that belongs to something else in the sentence is not the item's `when` (card 52b).

**F4. The question shapes are few, and the owner's own questions miss. Gap in what is built.**
- Evidence: probe, 11 of 44 (appendix). Missed: "we" for "I"; "some of the last things"; a trailing "and when" or "and where" (taken into the place or thing name: place "costco and when"); "what did I get at X"; "the last time I went to X"; "where did I last buy X"; "how long since"; "ordered"; "did I buy X at Y"; "my last X trip". Real traces: of 3 purchase questions on 2026-12-23, 1 reaches a walk shape.
- Change: card 57 (more shapes, router `r5`), then card 61 (the model reads the question only).

**F5. Earlier notes cannot be filed, and card 50 as written would lose the shop on continuation notes. Gap in the design.**
- Evidence: card 50 not built; it sends no related items and drops every link, and takes the ten newest first. Real notes: the most recent trip to the owner's example shop is two notes about a quarter of an hour apart; the second, which lists the most things, names no shop. Cost fear behind "file once only" does not hold at real size: all 122 notes cost about 8 cents at the measured $0.00065 a note.
- Change: card 50 revised: within a batch, oldest first; related items only from the three hours before the note, and only `adds_to` kept (so a place is carried, nothing is closed or corrected); "Sort again" for model-filed, untouched notes when the instruction changes, with the price shown.

**F6. A place carried from a note minutes earlier never heads an answer. Gap in the design (owner's decision).**
- Evidence: `Walk.kt:207`, `firm` excludes `placeGuessed` when a place is asked; `PlaceFrom.guessed` covers `EARLIER_NOTE` and `NEARBY` alike. Probe: "I am at Costco ..." and then, in a second note, "and I also got ..." gives, for "at Costco", the older visit as the headline and the newer note as "Probably at Costco"; for the place-less question, the right day with no shop named. This is the owner's own example.
- Change: let a place he said himself within a short time (suggest 60 minutes, same day, linked by the model) head an answer, labelled "you said you were at Costco a few minutes earlier". A guess from location stays a guess. Reopens part of D103 (section 6).

**F7. A list of more than eight things is cut. Gap in the design.**
- Evidence: `Filing.kt:59`, `:374`; `FilerScript` tells the model "at most 8". Real shop notes: 2 name more than eight (about 11 and about 14), 2 more name about eight.
- Effect: the ninth thing on has no row. With F2 fixed the walk warns instead of answering wrongly, but it cannot answer.
- Change: raise the limit (suggest 24) in instruction `f5`, card 52b. A changed instruction means the saved scorecard recording must be made again (about 11 cents, owner's yes).

**F8. Reminders: the design builds for a time of day; real notes ask for a place or an occasion. Gap in the design.**
- Evidence, real notes: about 19 notes hold something to do. With a clock time: 0. Tied to a shop or a trip ("next time I'm at X", "when we go to X"): 3, plus 1 implied. The rest are plain intentions inside longer accounts. The rules made 10 to-dos: 9 real (1 a repeat) and 1 false (from a sentence of regret, not intent); they missed 10, among them the two notes that plainly ask to be reminded or to remember.
- Evidence, code: `NudgePlan.kt:22` and `:40`: a to-do with a place and no date is never nudged. `TaskRules.expiresOn`: it stops after 45 days. Real database: every to-do has `nudge_count` 0; of 5 weekly digests, 3 were ignored and 1 dismissed.
- "Next errand" has nowhere to go: the filer's `when` has no such value, `place` must be a place said, and nothing fires on going out.
- Change: cards 59 and 60 (section 5). The exact-alarm try-out (handoff, Next 3) can wait.

**F9. Names heard two ways are two names, and nothing joins them. Gap in what is built.**
- Evidence: real notes: of the three shops named most, one is always heard right, one is heard as an ordinary plural word every time (3 of 3, once with a capital, once without), one is heard wrong in 2 of 4. One person's name, in about a dozen notes, is written four ways, three of them ordinary words. The owner corrected words on 5 of 122 notes; the word list holds 9 words and 5 corrections. `merged_into_id` exists and the walks honour it, but no screen sets it. Probe: asking with the right spelling finds nothing.
- Change: card 53 C gains "Same as ..." for two names, offered when they sound alike or are a letter apart. Not automatic (D39 stays).

**F10. The strict word check rejects answers over garbled notes. Risk.**
- Evidence: 1 of 2 real model answers rejected on 2026-12-23, on the owner's headline question. Likely cause, not proven: the two shop notes it read hold at least six misheard product words, and a fluent answer writes them correctly.
- Change: none to D101 now. Take this family of questions away from the model's sentence (cards 57 and 61: the phone writes the answer). Count rejections by cause before reopening.

**F11. The size assumptions are ten to thirty times too high. Risk to priorities, not to data.**
- Evidence: designs assume 30 notes a day. Real: 134 in 45 days; 109 in November, 25 in December; 16 questions ever, about half of them tests, 3 of them notes typed into the question box. The whole non-Private collection is under 10,000 tokens: one request, about a tenth of a cent.
- What follows: cost limits on refiling are not needed; the two new indexes and any vector index are irrelevant for years; and use is falling before answers have started to work. The first priority is that the owner's real questions get answered on the real notes.

**F12. Smaller points.**
- Defect: the rules made a place out of a weekday name once (1 of the 3 place names on the phone).
- Risk: 9 voice notes have no words; 2 of those recordings are about 8 seconds long, and one was not said again. The recording is kept; nothing brings such a note back to the owner's attention.
- Note, not a defect: the walks read every row into memory for each question and do not use `record(place_subject_id, day)` or `record_thing(subject_id)` (card 53 says so). Fine at this size. Leave the indexes.
- Risk: place guessing from location (card 54b) would have added a place to 1 of 10 real shop notes, and the three-hour link already covers that one.

## 4. Is there a better on-device way

The relational shape is right. What each alternative would add:

| Option | Adds | Costs | Verdict |
| --- | --- | --- | --- |
| Linked tables in SQLite (built) | Exact "last", "bought" against "to buy", place, day; works offline once filed | Needs the hosted model once per note to fill | Keep |
| Full-text search (FTS4 with stemming, built) | Finds a note by its words | Cannot order by what happened or tell a plan from a deed | Keep as the fallback. FTS5 would mean bundling SQLite for a ranking gain only: no |
| Added search words from the filer (built) | Loose wording at no cost on the phone | Only for notes the model filed | Keep. Filed scorecard: B 24 to 39, M 24 to 11 (log) |
| Embeddings on the phone (cards 36 to 38, deferred) | A note found with no shared word, offline, for Private notes too | A model of roughly 25 to 100 MB, a runtime, tens of milliseconds a note on a mid-range phone. Candidates with usable licences exist (all-MiniLM-L6-v2 Apache-2.0, bge-small MIT; EmbeddingGemma has its own terms and needs review). No vector database needed below about 50,000 notes | Not now. Does not decide "last", does not repair mishearing |
| A language model on the phone for filing | No key, no sending | 1 GB or more; not on mid-range phones (D81); the built-in ones are flagship-only | No |
| A knowledge graph, or a table per kind of event | Nothing these questions need | Cannot be checked by code | No (agree with `KINDS_DESIGN.md` section 1) |
| The model reads the question only, the phone answers | Loose wording without sending notes; the phone writes the answer from its own dates | One small request per unrecognised question | Yes: card 61 |

What would change my mind: after real notes are filed, if the questions that fail are mostly ones the tables cannot express (how much, how often, for whom) or open summaries, lean on the assistant with the whole collection in one request rather than adding columns. If misses are mostly "different word, note never sent" (Private or no key), bring the embedding spike forward. If notes grow tenfold, revisit the in-memory walk.

## 5. The reminder case: what it would take

"Remember to get the mail when I go on my next errand."

| Piece | Today | Needed |
| --- | --- | --- |
| Recognise it | Rules: probably a to-do. Filer: to-do or reminder, no time, no place | A fixed, tested phrase list on the phone ("next errand", "next time I'm out", "when I go out"); the filer marks the same in `f5` |
| Store it | No field for an occasion | First slice, no database change: his words in `task.at_place_text`, and code treats the listed phrases as "any outing". A column of its own would be version 7 |
| Know he is out | Nothing | (a) A note that says he is at or heading to a shop: real notes do this on 8 of 31 days. (b) Opening Stash at a learned spot (D21's "you're here"; the learning half of card 54b; no background location). (c) Later, the car's Bluetooth (card 18, D62), the only signal that works without opening the app |
| Show it | To do list only | On the Saved screen and the main screen: "While you're out: get the mail. At Costco: milk", with Done |
| Not lose it | Stops after 45 days, silently | Said once in the weekly digest before it stops |

## 6. Weakest assumptions, ranked

| # | Assumption | Evidence against | Finding |
| --- | --- | --- | --- |
| 1 | Invented notes stand in for real speech | Length, lists, mishearing, "we", diary notes | F1 |
| 2 | Questions arrive in a few shapes | 11 of 44; 1 of 3 real | F4 |
| 3 | Mishearing is handled by the word list and fixing the note | 5 of 122 notes corrected; no merge | F9 |
| 4 | A reminder is a time | 0 timed in 45 days | F8 |
| 5 | A place not said in this note is a guess | The owner's own trip | F6 |
| 6 | 30 notes a day | 1 to 3 a day | F11 |
| 7 | The owner will tend the lists (kinds, corrections, changes) | 39 revisions in 45 days, mostly pictures and deletes | F9 |
| 8 | Location is needed to place a purchase | 9 of 10 shop notes name the shop | F12 |

## 7. Decisions to reopen

| Decision | Reopen how | New evidence |
| --- | --- | --- |
| D103, `KINDS_DESIGN.md` section 4, second guard | A place he said in a linked note minutes earlier may head an answer, labelled. Location guesses stay guesses | F6: probe; the real two-note trip |
| D103, section 5: at most 8 things | Raise to about 24 | F7 |
| Design 4.5 and card 50: no related items, file once only | Three-hour related items with `adds_to` only; "Sort again" allowed | F5, F11 |
| Card 11 "build only when the owner asks"; handoff Next 3 (exact reminders) | Stage 1 of card 11 comes forward; exact alarms wait | The owner's request tonight; F8 |
| `ASSISTANT_DESIGN.md` 8.3: real notes never used in testing | Real-shaped invented notes as a standing set; an optional rehearsal on a copy | The owner's approval of 2026-12-25; F1 |
| D101 (strict word check) | Not yet. Measure rejections by cause first | F10: 1 of 2 |
| D39 (names never merged silently) | Stays. Add the owner's own "Same as" | F9 |

## 8. Order of work

"PC tonight" means built and tested on the PC with nothing sent and no cost.

| # | Card | Goal | Scope | Depends on | Builder | Acceptance | PC tonight, or needs |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | **55 · Walk guards read the whole note** | No older "last" is stated when a newer filed note says the thing or place anywhere in its words | `Walk.kt` doubt checks use the note's words for filed rows too; `PARTLY_FILED` counts as doubt | 53 A | Opus | The F2 case gives "may change"; all of `WalksTest`; both gates; W stays 0 | PC tonight |
| 2 | **56 · A date to come is not last year** | "For the 17th", said on the 15th, gives no past day | `DateResolver.resolveHappened` and `resolveDay`; both rules and filer paths | none | Sonnet | Unit tests both ways across a year end; the 171 recorded requests still replay; both gates | PC tonight |
| 3 | **57 · More ways to ask (router r5)** | The appendix wordings reach a walk | "we"; "some of"; trailing "and when / and where"; "what did I get at X"; "last time I went to X"; "where did I last buy X"; "how long since"; order verbs; "my last X trip" | 53 B | Sonnet, Opus reviews near misses | At least 32 of the 44; every near miss in `WalksTest` still not a walk; scorecard totals not lower | PC tonight. Reuses existing sentences |
| 4 | **58 · Real-shaped test notes and the walks' scorecard group** | Tests that look like real speech | About 40 invented notes in the shapes of F1; about 15 questions; a hand-written stand-in for the filer (card 53's group). Written by someone who is not the builder | 55 to 57 | Fable or lead writes; Sonnet wires | Group floors from its first run, W at 0; existing bars unmoved | PC tonight. Measuring the filer on them: about 5 cents, owner's yes |
| 5 | **50 (revised) · Earlier notes** | The notes already there are sorted, keeping a shop said minutes before | As written, plus F5's three changes. The lead may now look at the ten | 49 | Sonnet; Opus for the pipeline | Card 50's checks; a continuation note gets its place; an old note closes nothing; "Sort again" shows a price | Build on PC tonight. Sends only on the owner's taps; new wording |
| 6 | **52b · Instruction f5 from real speech** | The filer copes with real shapes | Things limit 24, one item per shopping list; a time that belongs to something else; a place said twice (the last one); "reminder to", "X needs to remember"; the occasion mark for card 59 | 58 | Opus | Unit tests with hand replies; then the card 52 floors on the old 72 and the new set | Code on PC tonight. Paid runs about 16 cents (measure, then record the scorecard again): owner's yes |
| 7 | Rehearsal (a measurement, not a card) | Know how the filer does on real notes before the phone is changed | File a PC copy of the non-Private notes; ask the owner's questions against it; delete the copy | 55 to 57, 50 | Lead | Counts logged: things kept, places, days, questions answered | Owner's yes: sends real notes from the PC, about 10 cents |
| 8 | Install and switch on | The owner's question answered on the phone | Safety copy; cards 49, 50, 55 to 57; sort ten, then the rest | 1 to 5 | Lead | Counts before and after; the two questions, typed and spoken | `install ok`; wording of 49 and 50; the owner's taps |
| 9 | **62 · A place said minutes before counts** | The owner's example names the shop | F6 | 55 | Opus (small) | The probe case leads with the newer visit, labelled; a location guess still never leads | Owner's decision and one sentence of wording |
| 10 | **59 · Errands (card 11 stage 1, rewritten)** | A to-do for a shop or "next time I'm out" comes up when he says he is out | Section 5: phrase list, storing, the Saved and main screen card, "what do I need while I'm out", the digest line before it stops | 48 | Sonnet; Opus for the save hook | Unit: each phrase and near miss; shown once per outing; Private never shown; nothing nags | PC tonight; new wording; phone check |
| 11 | **53 C (changed) · Names screen with "Same as"** | Two heard spellings become one place | Card 53 C plus merge and its undo | 53 A | Sonnet | Asking by either spelling finds both; undo restores | PC; new wording |
| 12 | **61 · The question reader** | Any wording of a walk question is answered by the phone | The question alone goes to the model; a fixed reply names the lookup, thing, place, act; code checks each word is in the question; the phone answers | 57 | Opus | Recorded replies; a hostile question changes nothing; no note text in the request (a test scans it) | Owner's yes (a new kind of request, a few cents to measure); one line of wording |
| 13 | **60 · You're here** | Opening Stash at a known shop shows what was wanted there | Learning half of 54b; card 11 stage 1 item 2 | 59, 54a's week of counts | Opus | Section 6 learning rows of `KINDS_DESIGN.md`; no coordinate in any log | Phone, wording |
| 14 | **53 D (reduced)** | A rejected model answer falls back to the phone's walk | `search` gains place, thing, act; fallback | 61 | Opus | As card 53 D | Decide after 61 |
| 15 | Card 18, Bluetooth slice | "Heading out?" without opening the app | One signal, measured for a week (D62) | 59 | Sonnet | Card 18's checks | Phone, a permission, wording |

Change, split or drop:

- **54b**: split. The learning half moves to card 60. The guessing half waits for evidence that it is needed (F12).
- **Exact-reminder try-out, card 10 later passes, one-button capture**: after card 59. One-button capture has some support: 3 of 16 questions were notes put in the question box.
- **Cards 36 to 38** (meaning search): stay deferred, with section 4's conditions.
- **Do not hold the install for `f5`**: at 8 cents, sorting again later is cheaper than waiting.

## 9. What needs the owner

1. `install ok` for cards 49, 50 and the fixes, after a safety copy; the wording of cards 49 and 50.
2. Yes or no to the rehearsal on the PC (real notes sent from the PC, about 10 cents).
3. Yes to about 16 cents for instruction `f5` (measure, then record again).
4. Decision F6: may a shop you named minutes earlier be stated as the place.
5. Yes or no to the question reader (card 61): your question alone is sent, not your notes.
6. New wording as each card lists it.

## 10. What I did not check

- The phone. Nothing here was seen on it; no adb.
- The hosted model. No request was made, so how Haiku files long, garbled, real-shaped notes is unknown. That is the largest open question, and the rehearsal answers it.
- Why the model's answer of 2026-12-23 was rejected: the trace keeps the code, not the word.
- The held-out questions and notes (not read; only lengths were counted across `notes.jsonl`, and its first six probe notes were seen).
- The assistant loop, capture, transcription, pictures, backup, and the Private rules beyond what the walks use.
- Whether the filer would file a diary note's passing mention ("the fish we bought at X") as a purchase on the wrong day.
- Licences and sizes in section 4 are from memory, not looked up; check before any is adopted.
- My hand counts of real notes (purchases, to-dos, mishearings) are one reading and could be off by one or two.
- Card 56's effect on the saved scorecard recording.

## Appendix: the 44 wordings tried against `Router.walk` (r4)

Invented; "chicken" and "Costco" are the owner's own example. Two have the shape, not the words, of the owner's questions of 2026-12-23 ("some of the", "and when"). Y: reaches a walk shape.

| Y | Wording |
| --- | --- |
| Y | When was the last time I purchased chicken · when did I last buy chicken · When was the last time I bought chicken at Costco · When was I last at Costco? · What was the last thing I purchased at Costco? · what did I buy at Costco last time · when did I last go to the store · when did I last shop at Costco |
| Y, wrongly read | What were the last things I bought at Costco and when (place "costco and when") · when did I last buy chicken and where · when was the last time I purchased chicken and where did I get it (thing "chicken and where ...") |
| no | What were some of the last things I bought at Costco and when · what did I get at Costco · what did we buy at Costco last time · when did we last buy chicken · when's the last time I got chicken · when is the last time I bought chicken · last time I bought chicken · when did I buy chicken · did I buy chicken at Costco · have I bought chicken recently · where did I last buy chicken · where did I buy the chicken · how long ago did I buy chicken · how long has it been since I bought chicken · do we have chicken · what did I buy last Saturday · what have I bought at Costco this month · how often do I buy chicken · what did I get the last time I went to Costco · what did I pick up at Costco the last time I was there · tell me the last time I bought chicken · can you tell me when I last bought chicken · do you know when I last bought chicken · when was the last time we went to Costco · what was the last thing I ordered · when did I last order filters · what did I buy yesterday · what's the last thing I bought · when was my last Costco trip · what did I buy on my last Costco run |
| no (other routes may take them) | what do I need at Costco · what should I get on my next errand · what do I need to do while I'm out |

Some of the "no" wordings are answered by older routes or by search ("did I", "what do I need at"); they do not reach the filed items.

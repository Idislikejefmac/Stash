# Understanding and finding: a focused redesign

Written 2026-11-24. **Status: accepted by the owner 2026-11-24 (all nine choices as recommended). Cards 27 to 31 are built (PC tests; installed 2026-11-24, phone check open); cards 32 to 41 are not built. The audit figures below describe the code before them.** The decisions are D85 to D94 in [DECISIONS.md](DECISIONS.md). The cards that build it are [27](cards/27-understanding-scorecard.md) to [41](cards/41-spike-small-model-on-phone.md). Where the text below says "proposed", read it as accepted.

This page covers two things only: how Stash **understands** a note, and how it **finds and words an answer**. Capture, recordings, pictures, reminders, backup, the app lock and encryption are unchanged.

---

## Part 1. The one-page summary

### What you asked for

A memory augmenter. You say whatever is on your mind; Stash sorts it. Later you ask "What was that movie I said I should watch?" and get back your own words: *You said "I need to see the movie I Can See Everything because I hear it's great", 6 days ago.*

### Where the app is today

Sixty invented notes and sixty questions were put through the real code on 24 November.

- 32 of the 60 notes were filed as "other", meaning not understood. Opinions, things to watch, weather, sleep and most plain facts all land there.
- A note that held several things was never split.
- Of the 60 questions: 10 got a correct sentence, 26 got the right note at the top of a list, 15 got it lower down or only part of it, 5 found nothing, 2 hid the note because it had wrongly been marked Private, and **2 gave a confident wrong answer**.
- No model is called anywhere yet. Everything today is fixed sentence patterns and word matching.

### What this design changes

1. **More kinds of note are understood.** Two new kinds: *what I think of something* ("Black Doves is really good", "I didn't like Severance") and *something to watch, read or try someday*. Every note also gets a topic (movie, book, music, health, weather, car, person and so on).
2. **A note with several things in it becomes several entries.** "I fed the dog and I need to buy dog food and the leash is in the car" becomes three.
3. **Things to watch someday go on a list and never nag.** They are not to-dos.
4. **Search by meaning, on the phone.** A small model inside the app (about 25 MB) lets "What music have I found?" find "I discovered the band Liquid Mike". Nothing is sent for this.
5. **Misheard names are still found.** "Did I want to see Dune?" finds the note the phone wrote down as "doon part two".
6. **Every answer quotes your note with its date, or says there is no note.** It never guesses and never answers from general knowledge. The two confident wrong answers are fixed first, before anything else.
7. **One tap to re-file** a note the app got wrong. The app learns from that tap, on the phone.
8. **Lists that keep themselves**: to watch, to read, to listen to, liked and not liked, shopping, loans, gift ideas, facts about people.
9. **Two routes, as you decided.** With a key, ordinary notes are sorted by Anthropic's small model and hard questions are worded by it. Private notes, and anyone with no key, use only what is on the phone. The phone-only route gets most of the gains above by itself.
10. **A scorecard.** The 60 notes and 60 questions (grown to about 120 and 110) become a permanent test. A release is blocked if the score drops.

### What it costs

- **Money:** about 15 to 40 cents a month at 10 to 30 notes and 5 to 10 questions a day, on Anthropic's smallest current model (prices read on Anthropic's own page on 24 November; the number of words per request is an estimate until measured). Under a dollar a month either way.
- **App size:** about 25 MB more for the meaning-search model (to be measured).
- **Privacy:** less is sent than the earlier design planned. See decisions 1 to 4 below.

### Build order

Fifteen small cards. **The first twelve need no key.** Cards 27 to 31 fix the wrong answers and the worst search faults with no new model at all. Cards 32 to 35 add the new kinds, splitting, re-filing and lists. Cards 36 to 38 add meaning search. Cards 39 and 40 connect the online model. Card 41 is an optional experiment.

### What you decided (2026-11-24: all as recommended)

The "Recommendation" column is what was accepted.

| # | The choice | Recommendation |
| --- | --- | --- |
| 1 | **What is sent when a note is sorted online.** (a) Only the note's words and your word list. (b) Also the names of things you have mentioned before and the titles of your open to-dos, with every note. | **(a).** It is less, it is cheaper, and the phone can match names and close to-dos itself. Score both once with invented notes; widen to (b) only if the numbers say it is needed. |
| 2 | **What is sent when you ask a question.** (a) Nothing: the phone always answers alone. (b) Only when the phone cannot answer by itself: your question and up to eight matching notes, each with how long ago you said it. (c) Every question. | **(b).** Most questions will be answered on the phone. |
| 3 | **Long numbers.** Today any run of six digits makes a note Private, so a plumber's phone number is hidden from answers. (a) Leave it. (b) Phone numbers are no longer Private by themselves, and every number of six or more digits is blanked out of anything sent ("his number is [number 1]"), with the phone putting it back in the answer. | **(b).** The note is findable, and the digits still never leave. |
| 4 | **Topics that stay on the phone.** Health and money notes (sleep, a headache, weight, vitamins, what someone owes) will be common now. Should the phone sort those itself and never send them, without marking them Private (so they still remind and still show)? | **Yes, with Health and Money switched on to start.** Cost: those notes are sorted a little less cleverly. The phone's own topic guess will sometimes miss; say "private note" when it matters. |
| 5 | **"Someday" things never remind you.** A movie to watch goes on a list, not into "To handle". | **Yes.** A reminder to watch a film is a nag. |
| 6 | **Meaning search on the phone, now.** The earlier plan said "later". It adds a small model to the app (about 25 MB), runs only on the phone, and is switched off by one switch. | **Yes, if card 36's experiment meets its bars** (size, memory, speed on a mid-range estimate, and a clear gain on the scorecard). Bundle it in the app rather than adding it by hand. |
| 7 | **Which online model, and the limit.** | **Claude Haiku 5.5 for both jobs, monthly limit $2.** Run the scorecard once on Claude Sonnet 5.5 as well (about $1.50, once) and switch answers to it only if it is clearly better; that would be about $1 to $2 a month. |
| 8 | **A bigger model on the phone for Private notes** (400 MB to 1 GB, capable phones only, added by choice). | **Experiment only (card 41), later.** Not the default: it breaks the mid-range phone guide (D81). |
| 9 | **The bars that block a release** (section 12): no confident wrong answer, nothing Private in anything sent, nothing invented, and the scores never going down. | **Approve them as written**, then adjust the numbers once card 27 has measured today's baseline. |

One thing to know about the market (not checked by me): Google has said Gemini will remember where objects are. This design therefore leans on what that will not do: breadth beyond objects, your own words quoted back with a date, an honest "no note", and Private notes that stay on the phone.

---

## Part 2. The design

### 1. What was checked in the code

Everything below was read in the source on branch `card-26h` on 2026-11-24. The audit's raw output is `C:\jeffsource\stash-audit\probe-2026-11-24.txt`.

| Finding | Where | Checked |
| --- | --- | --- |
| One record per note | `model/rules/RulesExtractor.kt`: `parse` returns `listOf(decorate(rec, body))` | Yes |
| Short verb lists; no opinion, media, weather, sleep or health patterns; task patterns anchored at the start of a clause | Same file: `IMPERATIVE`, `EVENT_PAST`, `OBLIGE` (`^i…`), `PUT` (`^I …`) | Yes |
| Only eight question shapes | `ask/Router.kt`: `WHERE`, `LOAN_*`, `TASK_EXTRA`, `LAST_EVENT`, `ON_DATE`, `ABOUT`, plus cards 05 and 07 | Yes |
| Any single word qualifies a note | `ask/Lookups.kt` line 227: `.filter { it.second > 0 }` | Yes |
| Weak stop words; stemming only strips a final "s" | `domain/Search.kt`: `STOP`, `stem` | Yes |
| A date in a question is not used by the fallback search | `ask/AskEngine.kt`: `lookups.searchNotes(question, includeSensitive = false)` with no `on` | Yes |
| An empty place list is asserted as fact | Card 08 "what differs": "An empty task list is still answered by code"; probe: "I don't have anything for you to do at Home depot" | Yes |
| Any six-digit run marks a note Private | `domain/Sensitivity.kt`: `DIGIT_RUN`, `hasDigitRun` | Yes |
| Nothing calls a model | `data/Container.kt`: `hostedExtractors = NoHostedExtractor`; `AskEngine(... loop = null)` | Yes |
| The pipeline already runs rules first and lets a hosted result replace unpinned records | `pipeline/ExtractionPipeline.kt` `readOne`; `data/ExtractionRunner.kt` `store` | Yes |
| The hosted seam refuses Private text by type | `domain/Sensitivity.kt` `SendableText`, `Sensitivity.sendable` | Yes |
| Full-text index is FTS4 with the porter tokenizer, kept by the repositories | `data/Entities.kt` `SearchDocEntity`; `data/SearchIndex.kt` | Yes |
| ONNX Runtime is already in the app, inside the speech engine's library | `app/build.gradle.kts`; `docs/LICENSES.md` "Card 26d built" | Yes (register entry; the library file itself was not opened) |

The auditor's judgement is adopted: **no full redesign.** The capture, the raw-words-are-truth rule (D36), the extraction and projection chain, the pinned-record rule and the answer trace all stay. The changes are additive.

### 2. Kinds, topics and fields

#### 2.1 Kinds: eight become ten (proposed D85)

A kind exists only where code must behave differently (D38). Two new ones meet that test.

| Kind | Meaning | What code does with it | New? |
| --- | --- | --- | --- |
| `PLACED` | I put X in Y; where a thing is; where I parked | Latest wins per item | |
| `LOAN` | lent, borrowed, got back | Open loans; closed by a return | |
| `TASK` | something to do, with or without a date or place | Lifecycle and reminders | |
| `WISH` | something to watch, read, hear, try or visit someday; something recommended to me | **On a list. Never reminds, never expires.** Ticked off by a tap or by a later note about the same thing | **New** |
| `OPINION` | what I think of something: liked, did not like, mixed | Found by "what did I think of X", "what shows do I like"; shown on Liked and Didn't like lists | **New** |
| `READING` | measurements, prices | Rows; last, previous | |
| `EVENT` | something happened or I did something, including life logging (weather, sleep, a symptom, a discovery) | "When did I last…", "how have I been sleeping"; found by date and topic | |
| `REFERENCE` | a fact to look up (a size, a birthday, a name, a plate) | Search; facts about people | |
| `IDEA` | a thought with no commitment, including a gift idea | Search; Gift ideas list | |
| `OTHER` | could not tell | Search only; first in line for a re-read | |

**Task or wish?** A wish is a thing to consume or try with no date, no errand and no obligation ("I should watch…", "I need to see the movie…", "Sarah says I should read…"). A date, a shop, or something owed to someone makes it a task ("watch the game on Saturday", "buy the book at Costco", "I promised Tom…"). When unsure the extractor says `wish` only with a consume verb and a named work or place; otherwise `task`, because a missed to-do is worse than an unwanted one (card 04's targets stand).

`OPINION` and `WISH` share one side table, `opinion`, holding the **stance**:

| Stance | Example | Kind |
| --- | --- | --- |
| `LIKED` | "I really like Ted Lasso on Apple TV" | `OPINION` |
| `DISLIKED` | "I didn't like the show Severance, too slow" | `OPINION` |
| `MIXED` | "The first half was good" | `OPINION` |
| `WANT` | "I need to see the movie I Can See Everything" | `WISH` |
| `RECOMMENDED` | "Frank recommended the podcast Hardcore History" | `WISH` |

#### 2.2 Topic (`category`) on every record

A fixed list in code, stored as text, so adding one needs no migration. It drives lists, filters and the "stays on the phone" switch (decision 4). It is never the only way to find a note.

`movie`, `tv`, `book`, `music`, `podcast`, `game`, `food_drink`, `place`, `product`, `shopping`, `home`, `car`, `health`, `weather`, `person`, `gift`, `money`, `work`, `schedule`, `pet`, `other`.

#### 2.3 Fields added to the extraction shape (schema version 2)

Version 1 (`domain/Extraction.kt`) is kept; these are added. A version 1 reply still parses (the new fields read as absent).

| Field | Type | Meaning |
| --- | --- | --- |
| `kind` | adds `opinion`, `wish` | |
| `category` | one of the list above, or null | |
| `stance` | `liked`, `disliked`, `mixed`, `want`, `recommended`, or null | Required for `opinion` and `wish` |
| `source_person` | string or null | Who recommended it or said it |
| `reason` | string or null | His stated reason, in his words, copied from the note ("because I hear it's great", "too slow") |
| `corrects` | boolean or null | The note corrects something said before ("Actually…", "not Friday", "I moved…") |

Reused, not added: `subject` is the thing an opinion or wish is about ("I Can See Everything", "Thai restaurant on Main Street"), with a new subject type `WORK` for titles; `place` holds where it is found ("Netflix", "Costco"); `person` and `item` as today.

New checks in `ExtractionChecks`: an `opinion` or `wish` without a subject or a stance is downgraded to `reference` with `MISSING_FIELD`; `reason` must occur in the note's text (the same test as `quote`), otherwise it is dropped.

#### 2.4 How the named scenarios map

| You say | Kind, topic | Notes |
| --- | --- | --- |
| "I put my passport in the top drawer" | `PLACED` | as today |
| "I moved my passport to the safe" · "My wallet is not in the car, it's in my gym bag" | `PLACED`, `corrects` | replaces the earlier place |
| "I parked on level three, row G" | `PLACED`, `car`, item "car" | answers "where did I park"; goes stale in 2 days |
| "When I'm at Home Depot I need to get furnace filters" | `TASK`, `shopping`, at place | |
| "We're out of milk" | `TASK`, `shopping`, low confidence | shopping list |
| "I promised Tom I'd send the photos" | `TASK`, person Tom | "what did I promise" |
| "It is raining so hard today!" · "Got up at 3am, can't sleep" · "Bad headache this afternoon" | `EVENT`, `weather` / `health` | found by date and topic |
| "I started taking vitamin D this morning" | `EVENT`, `health` | "when did I start…" |
| "I discovered the band Liquid Mike today!" | `EVENT`, `music`, subject "Liquid Mike" | |
| "Black Doves is a really good show on Netflix" | `OPINION` `LIKED`, `tv`, place Netflix | |
| "I need to see the movie I Can See Everything because I hear it's great" | `WISH` `WANT`, `movie`, reason kept | the owner's example |
| "Sarah says I should read Project Hail Mary" | `WISH` `RECOMMENDED`, `book`, source Sarah | "who recommended…" |
| "Gift idea for Sarah: a telescope" | `IDEA`, `gift`, person Sarah | Gift ideas list |
| "Mom's birthday is March 3rd" · "The plumber's name is Rick, number 555 0142" | `REFERENCE`, `person` | People list |
| "The drill is under warranty until June" · "Return the boots by the 5th" | `REFERENCE`, `product` · `TASK` with a due date | |
| "I gave Tom twenty dollars for lunch" | `EVENT`, `money`, person Tom | found by "Tom owe"; not auto-filed as a loan |
| Pool test, tyre pressure, weight, olive oil price | `READING` | as today, with more loose shapes |

### 3. From a note to its records: two routes

The save path does not change: the words are on disk before anything looks at them (rule 3). What changes is what happens after.

```
capture saved
  └─ Corrector (word list)                      on the phone
  └─ Private check (card 31 narrows it)         on the phone, before any network code
  └─ ROUTE A, always, at once:  rules-3  (+ topic by meaning once card 38 is built)
        writes records; instant; works offline
  └─ may it be sent?  not Private · hosted switch on · key · under the monthly limit ·
                      topic not in "stays on the phone" · network
        no  → Route A's records stand. Done.
        yes → ROUTE B: one request to the hosted model (card 39)
                reply passes the schema and the checks → replaces Route A's unpinned records
                reply fails → Route A's records stand; retry by the existing back-off
  └─ always, on the phone: meaning vectors for the note and each record (card 37)
```

**Route A: on the phone (everyone; the only route for Private notes and for people with no key).**

- `rules-3` (card 33): splits a note into clauses and files each clause, up to eight records (D37), each with its quote; new patterns for opinions, wishes, weather, sleep, symptoms, parking, moved and "not in X" corrections, "when I'm at P I need…", "we're out of…", plain facts and birthdays, promises. It keeps the rule "never invent": a clause it does not recognise is `other`.
- Topic by meaning (card 38): the note's vector is compared with a small set of example sentences per topic that ship with the app, and with the notes the owner has re-filed. It may set the **topic** of any record. It may change the **kind** only from `other` to `event`, `opinion` or `wish`, and only when a word cue agrees. It may never create a task, a reading, a placement or a loan. That limit is what keeps a small model from nagging or inventing.
- Extractor name `rules-3`, or `local-1` when the meaning step ran.

**Route B: the hosted model (ordinary notes, with a key).** One request, one reply, no tools, no memory (D43 stands). Schema version 2, prompt `p2`. Model `claude-haiku-5-5`, `output_config.effort` low, structured output by JSON schema. Details and the exact outbound text are in section 9.

**How the two reconcile.** This is the existing machinery (`ExtractionRunner`, `replaceRecordsFor`), stated as rules:

1. Order of trust: the owner's own action, then the hosted model, then Route A. A record the owner touched (re-filed, ticked, edited, merged) is **pinned** and no extractor removes it.
2. One extraction is current per note. A hosted result replaces Route A's unpinned records in one transaction; Route A's raw output stays in the `extraction` table as `REPLACED`.
3. A new record whose quote overlaps a pinned record's quote by more than half is dropped in favour of the pinned one (card 34 checks this is true today and adds it if not).
4. Offline or over the limit: Route A stands and the note waits in `RETRY` for the hosted model, as today.
5. Made Private later: the note is never sent again. What was already sent cannot be unsent; the screen says so when the mark is set on a note that has a hosted extraction.
6. Made not-Private later: the note is queued for Route B.

**Re-running.** Everything derived is disposable (D36).

- The extractor name carries its version (`rules-3`, `local-1`, `anthropic:claude-haiku-5-5/p2`). A new version of the rules re-reads unpinned notes on the phone at no cost, in the background, 50 at a time.
- A new hosted prompt version re-reads only on the owner's tap, with the count and the cost shown, because it sends those notes again ("Re-read 412 notes with the newer version? About 15 cents. This sends their words to Anthropic again.").
- Fixing a note's words (card 26h) changes the text hash; the note is re-read and its vectors rebuilt.
- A new meaning model rebuilds every vector on the phone; the table records which model made each.

### 4. Storage changes

Two small migrations, each with its card and a migration test over a database that holds real shapes (the pattern of `MigrationV5Test`). The owner's notes must survive both; a safety copy is taken before each install.

**Version 6 (card 32).**

- `record.category` TEXT, nullable, indexed.
- New table `opinion`: `record_id` (primary key), `stance`, `source_person_text`, `source_person_subject_id`, `reason_text`, `done_at`, `done_how` (`TAP`, `SPOKEN`), `done_by_record_id`, `created_at`, `updated_at`.
- No DDL, enum values only (stored by name): `RecordKind.OPINION`, `RecordKind.WISH`; `SubjectType.WORK`; `RevisionKind.CATEGORY_CHANGED`, `STANCE_CHANGED`, `WISH_DONE`, `WISH_REOPENED`.
- `EXTRACTION_SCHEMA_VERSION` becomes 2.

**Version 7 (card 37).**

- New table `embedding`: `doc_id` (primary key; a record id or a capture id, the same documents as the full-text index), `doc_type`, `capture_id` (indexed), `model`, `dim`, `vec` (BLOB, 384 little-endian floats), `text_hash`, `created_at`.
- **Rebuildable, never backed up, never exported**, and deleted with its capture in the same transaction as a purge. A vector is made from the words, so it is treated as a copy of the words everywhere a rule says "words".

Not changed: the full-text table stays FTS4. FTS5 is not reliably present in Android's own SQLite (Room documents FTS3 and FTS4 only; checked by a web search on 2026-11-24, not on the phone), and ranking is done in Kotlin anyway. FTS5 becomes available with SQLCipher (card 14) and remains a contained change (D50).

Not added: a vector extension. `sqlite-vec` (Apache-2.0 or MIT, read on its page 2026-11-24) describes itself as "pre-v1, so expect breaking changes", and Android's own SQLite cannot load extensions. At the size in question it is not needed: 10,000 documents of 384 numbers is 15 MB and a full scan is a few million multiplications, which is milliseconds. Vectors are a plain BLOB column scanned in Kotlin. Revisit above about 50,000 documents.

### 5. Finding: keyword, meaning, sound, filters

One retriever, used by the fallback search, by the lists' search box and by the hosted answer step. It replaces the body of `Lookups.rank`; the typed lookups (`whereIs`, `loans`, `openTasks`, `readings`, `lastEvent`) stay as they are and are tried first.

**Step 1. Read the question (pure code, on the phone).**

- Content words: a proper stop list (question words, auxiliaries, "said", "that", "any", "been", "lately", "should", "need", "want"…) and Porter stemming in Kotlin, to match what the index does.
- A date range found **anywhere** in the question ("last Tuesday", "yesterday", "in October", "this week"); "recently" and "lately" mean the last 14 days as a boost, not a filter.
- Topic and stance hints from a small word table ("movie", "film", "watch" → `movie`, `tv`; "like", "love", "good" → `LIKED`; "should watch", "want to" → `WANT`; "recommend" → `RECOMMENDED`; "weather", "rain" → `weather`).
- Whether it asks for the latest, a list, or a yes or no.

**Step 2. Gather candidates from independent sources.**

| Source | What it finds | Needs |
| --- | --- | --- |
| Keyword | Notes sharing rare words with the question. Scored BM25-style in Kotlin: a rare word ("Severance") counts for much, a common one ("need") for little. A note qualifying on one common word no longer qualifies. | Card 28 |
| Meaning | The 20 nearest notes by vector | Cards 36 to 38 |
| Sound | Notes holding a word that **sounds like** a name in the question that the keyword source could not find ("Dune" → "doon") | Card 30 |
| Structure | Records whose topic, stance or kind match the hints | Card 32 |

**Step 3. Filter.** A date range, when the question gave one, is a hard filter on the day the note was made or the day it says something happened. Private notes are out unless the caller may see them (they are counted, as today). Superseded records are kept only as "before that".

**Step 4. Fuse.** Reciprocal rank fusion: each note scores the sum of 1 / (60 + its rank) over the sources that returned it. No score scales have to be compared, so a new source (or a new model) cannot upset the others. Then small fixed boosts: topic or stance agrees; subject or item match above title above quote; current above superseded; newer above older on a tie.

**Step 5. Decide whether anything was found.** A list is shown only if the top note has **either** a rare-word match **or** a meaning score above a threshold set from the scorecard (per model, stored beside the model name). Otherwise: "I don't have a note about that." Between the two there is a middle band: "I don't have a note that clearly answers that. Closest:" with up to three notes. The thresholds are tuned on the corpus's "no note" questions (section 12).

**Sound matching** (card 30) is a small phonetic key (a Metaphone-style reduction written in Kotlin, about 150 lines, no library) over the words of every note, held in memory and rebuilt when the index changes. It is used only for words in the question that look like names (capitalised, or not in a common-word list) and only when the keyword source found nothing for that word, and it ranks below an exact match. The same keys strengthen `SubjectResolver`'s near-miss check so that "Liquid Mike" and "liquid mic" are offered as one subject, never merged silently (D39).

**The typed lookups get two safety checks** (card 29), which are what remove the two confident wrong answers:

- *Newer mention.* Before "Top drawer of the desk. You said so 4 weeks ago." is given, the retriever is asked for newer notes that mention the same item. If there is one that is not already in the answer, the answer adds: "A newer note also mentions your passport: 'I moved my passport to the safe in the closet', 5 days ago."
- *Empty is not "none".* When a typed lookup finds nothing ("what do I need from Home Depot"), the app does not assert "nothing"; it runs the retriever and shows what mentions the place, or says it has no note.

### 6. Wording the answer

Three rules, in the owner's words and the market research's: **quote the note with its date, or say there is none; never guess; never answer from general knowledge.**

**On the phone (always available).** Every answer has the same shape:

> **I Can See Everything.** You said: "I need to see the movie I Can See Everything because I hear it's great" · 6 days ago, Wed 18 Nov
> Also on your list: "I should watch the movie doon part two" · 2 days ago, Sun 22 Nov

- The first line is built by code from fields when the record has them (a wish's subject, a place, a person, a reading). When it has none, the first line is simply the quote.
- The date is printed on the phone from the note's own time. Dates are shown, never sent.
- A list question ("what shows do I like") gives every matching record, each with its quote and date.
- A stale place still says "so it may have moved".
- "Why this answer?" and "That's not it" stay (card 08).

**With the hosted model (decision 2b), only when the phone has candidates but cannot make a sentence from fields.** One request, no tools (proposed D89): the question and up to eight notes the retriever chose. The reply is a small JSON object:

```
{ "status": "answered" | "no_note",
  "answer": "one to three short sentences",
  "quotes": [ { "note": "N3", "text": "words copied exactly from that note" } ] }
```

Code then checks it, and the model's sentence is shown only if all four pass:

1. every quote is in the note it names (`ExtractionChecks.quoteInText`);
2. there is at least one quote when the status is `answered`;
3. every number in the answer appears in a quoted note (`NumberWords`);
4. every content word of the answer that is not a common word appears in the question or in a note that was sent. This is the test for general knowledge: "Dune Part Two, directed by Denis Villeneuve" fails it.

On any failure the phone's own answer is shown instead (the quote lines, or the list) and the trace records which check failed. The quotes and dates under the sentence always come from the phone, not from the reply. `no_note` shows the honest line. Private matches are added by the phone and are never in the request.

The bounded tool loop of card 08 section D is **not built now**. It sends an open-ended series of look-ups; this sends a fixed, visible set. It stays the fallback idea if the scorecard's combining questions ("how has the chlorine been this month") fail with the single request.

### 7. Corrections and re-filing

**One tap** (card 34). On any note, "Not right?" opens one sheet with three rows of chips in plain words: what it is ("A thing to do", "Something for someday", "What I think of something", "Where something is", "A loan", "A measurement", "Something that happened", "A fact", "An idea"); the topic; and Private. One tap applies it, writes a revision (`KIND_CHANGED`, `CATEGORY_CHANGED`, `STANCE_CHANGED`), pins the record so no re-read undoes it, and moves side-table rows (a task turned into a wish drops its reminders).

**The app learns from the tap, on the phone.** The re-filed note joins the examples the topic-by-meaning step compares against (section 3). Nothing is sent. Removing the note removes the example.

**Spoken corrections.** A record marked `corrects` looks, on the phone, for the record it corrects: the same subject or item, or the nearest by meaning, among the last 60 days. One clear match: the older record is marked superseded (the existing `supersedes_record_id`) and the answer says "before that". Not clear: the attention list asks once (card 09). It never deletes.

**A wish closed by speaking.** "I watched Dune Part Two, loved it" makes an `OPINION`. If an open `WISH` has the same subject (exact, or by sound), it is ticked (`done_how = SPOKEN`). If only close, the attention list asks. This matching is done on the phone; wish titles are not sent to the model.

**Fixing misheard words** stays card 26h's job; a fix re-reads the note.

### 8. Lists

Lists are views over records; there is no list table (card 35). Each row shows the title, the quote and the date; a tap opens the note; a tick marks it done.

| List | Made from |
| --- | --- |
| To watch · To read · To listen to · To try | open `WISH` records by topic |
| Liked · Didn't like | `OPINION` records by topic |
| Shopping, by shop | open tasks tagged shopping |
| To do | the existing "To handle" list (unchanged) |
| Lent and borrowed | open loans |
| Gift ideas, by person | `IDEA` with topic `gift` |
| People | `REFERENCE` and others with a person subject |
| Where things are | the latest placement of each item |

Export of a list is card 10's (backup and export). Place reminders stay card 11.

### 9. Exactly what would be sent (for approval)

Nothing is sent today. This is the proposal. It is **less** than D45 and card 04 planned.

Common to every request, and not in Stash's control: Anthropic sees the internet address, the moment of arrival, and which key it came from.

**Never in any request:** audio or recordings; location; the date or time of a note; pictures; words read from pictures (unless card 16j is ever switched on); anything marked Private or about a Private subject; names taken from Private notes; a note whose topic is set to stay on the phone (decision 4); any number of six or more digits (decision 3); earlier notes "for context"; meaning vectors; device or install identifiers; usage figures.

#### Kind 1. Sorting one note (`EXTRACT_NOTE`)

Sent once per ordinary note, and again only if its words are fixed or the owner asks for a re-read.

```
system:   the fixed instruction, version p2 (the same for everyone; nothing personal)
schema:   the fixed answer shape, version 2 (nothing personal)
user:
  Word list: Allegrini, Valpolicella, Sid, …          ← your word list, at most 100 words
  Note: The plumber's name is Rick and his number is [number 1]
```

Recommended level (decision 1a): exactly that. The wider level (1b, as D45) adds two lines to every request:

```
  Known things: pool (pH, free chlorine); car; Frank; …    ← up to 60 names from non-Private notes
  Open to-dos: T1 Call the dentist; T2 Renew the car registration; …   ← up to 30 titles
```

What the narrower level gives up: the model cannot reuse your exact name for a thing or tell you finished a to-do. The phone does both itself (`SubjectResolver`, `TaskCloser`, sound matching), a little less well. Card 39 scores both levels on invented notes so the choice is made with numbers.

#### Kind 2. Wording an answer (`ANSWER_QUESTION`)

Sent only when you ask a question, the phone found notes, and it could not word the answer itself (decision 2b).

```
system:   the fixed instruction, version a2
schema:   the fixed reply shape
user:
  Question: What was that movie I said I should watch?
  Notes:
  N1 (wish, movie, 6 days ago): I need to see the movie I Can See Everything because I hear it's great
  N2 (wish, movie, 2 days ago): I should watch the movie doon part two
  … at most 8 notes, at most 400 characters each, newest first
```

Each line is the record's quote (or the whole note when it is short), its kind and topic, and its age in words. Long numbers are blanked in the question and in the notes.

One honest point: an age such as "6 days ago" together with the moment the request arrives tells Anthropic the **day** a note was made. D54 accepted ages in words for this reason and it stands, but the screen's sentence "never sent: the date and time of a note" is then not literally true. Proposed wording below. The alternative is to send no age at all and let the phone print the dates (it does that anyway); the model then cannot say "most recently". Recommended: keep the ages, fix the sentence.

#### Kind 3. Filing earlier notes, or re-reading with a newer version

The same request as kind 1, one note at a time, **only after a tap** that shows the count, the cost and the provider. It is a row on "What leaves my phone" while it runs (already in `docs/EXPLANATION_CARDS.md`).

#### Not requests at all

Meaning search, sound matching, the topic guess, lists, corrections and every on-phone answer send nothing. There is no row for them, for the same reason there is none for recordings.

#### Wording changes this needs (cards 39 and 40 make them; card 23 and 26k built the screens)

| Where | Today | Proposed |
| --- | --- | --- |
| `Outbound.EXTRACT_NOTE.sends`; row "Sorting a note" | "The words of one note and your word list…" | Unchanged at level 1a. Add: "Numbers of six or more digits are blanked first." At level 1b: add "the names of things you have mentioned and the titles of your open to-dos". |
| `Outbound.ANSWER_QUESTION.sends`; row "Answering a question" | "your question and the words of up to three matching notes" | "your question and the words of up to eight matching notes, each with how long ago you said it. Only when Stash cannot answer by itself." |
| "Never sent, whatever is switched on" | "… the date and time of a note …" | "… the date and time of a note (with a question, matching notes go with their age in words, such as '6 days ago') …" |
| Hosted card, "What it sends" | "The words of each note, your word list, the names of things… and the titles of your open to-dos" | Follows the level chosen in decision 1. Adds the topics that stay on the phone, by name. |
| Hosted card, "If it's off" | "Other notes are kept unsorted and marked 'needs a model'." | "The phone sorts every note itself and finds notes by their words and their meaning. Harder sentences are sorted less well, and some answers are a short list instead of a sentence." |
| New card, "Find notes by meaning" (`MEANING_SEARCH`, default on) | none | **What you get:** a question finds notes that mean the same even when the words differ. **What it sends:** Nothing leaves your phone. **If it's off:** notes are found by their words and by names that sound alike. **What it costs:** about 25 MB of the app's size, and a moment of work each time a note is saved. |
| New setting under the hosted card | none | "Topics that stay on this phone: Health · Money" with the line "Notes the phone takes to be about these are sorted on the phone and never sent. The phone's guess can miss; say 'private note' when it matters." |
| `docs/PRIVACY.md` "What does leave, and when", items 1 and 2 | D45's lists; "short excerpts of the notes the app looked up" | Rewritten to match kinds 1 and 2 above, in the same commit as the code. |

The unit test from card 23 (a capability without a card, or an outbound kind without a row, fails the build) covers the new capability and stays green without a new outbound kind.

### 10. What can run on the phone

All sizes and licences below were read on the named pages on 2026-11-24 unless marked. Speeds and memory are **estimates** until card 36 measures them; mid-range is taken as three times slower than the S25 Edge (D81, D84).

#### 10.1 Meaning model (small, for everyone)

| Model | Licence | Size | Notes |
| --- | --- | --- | --- |
| **all-MiniLM-L6-v2** | Apache-2.0 (model card, verified) | 22.7M parameters, 384 numbers per text; official ONNX files: 90.4 MB full, **23 MB 8-bit for arm64** (file listing, verified) | 6 layers, so the fastest; text cut at 256 word pieces; English. **First candidate.** |
| bge-small-en-v1.5 | MIT; card says "can be used for commercial purposes free of charge" (verified) | 33.4M parameters, 384; official ONNX 133 MB; an 8-bit file would be about 34 MB (assumed; we would make it) | 12 layers; usually more accurate, about twice the work. **Second candidate.** |
| gte-small | MIT (verified) | 33.4M, 384, "0.07 GB" | Alternative to bge |
| e5-small-v2 | MIT (verified) | 12 layers, 384 | Needs "query: " and "passage: " in front of every text |
| Google's embedding through ML Kit or Gemma-family models | Google terms / Gemma terms (not read) | n/a | "Ask first" under D78; flagship-leaning. Not proposed |

Expected on the phone (estimate): 50 to 100 MB of memory while loaded, 10 to 30 ms a sentence on the S25 Edge, so 30 to 90 ms on a mid-range phone. Loaded when a note is saved or a question asked and released afterwards, as the speech model is (D83). A note is one or two sentences, so even 100 ms is invisible after the save tone.

One caution for the lawyer review (Q48): these models were trained partly on public datasets (the MiniLM card lists MS MARCO among 27 sources) whose own terms differ from the model's licence. The weights are published under Apache-2.0 or MIT by their authors and are widely used commercially. This is recorded, not resolved.

**The runtime is the open question, which is why card 36 is a spike.** ONNX Runtime 1.28.2 (MIT) is already in the app inside the speech engine's library, but that library exposes speech functions only. Three ways to run a meaning model, in the order to try:

1. Add ONNX Runtime's own Android library (MIT) at the matching version and make both share the one native file. Risk: two copies of the same native file name in one app.
2. LiteRT (Apache-2.0) with a converted model. A second runtime, so more size.
3. Plain Kotlin: a 6-layer model over 20 words is about 300 million multiplications, feasible without any native code. Slowest, no dependency.

The word-piece tokenizer is written in Kotlin in every case (the vocabulary file ships with the model).

#### 10.2 A small language model (optional, capable phones only)

| Option | Licence | Size | Verdict |
| --- | --- | --- | --- |
| Qwen3-0.6B | Apache-2.0 (verified) | official 8-bit file 639 MB (verified); a 4-bit file about 400 MB (assumed) | Candidate for card 41 |
| Qwen3-1.7B | Apache-2.0 (verified) | official 8-bit file 1.83 GB (verified); 4-bit about 1.1 GB (assumed) | Too large for the mid-range guide; ceiling measurement only |
| Runner: llama.cpp | MIT (licence file, verified) | native library, a few MB | Candidate |
| Runner: LiteRT-LM | Apache-2.0; Kotlin API marked stable (repository page, verified) | | Candidate |
| Gemini Nano through ML Kit's Prompt API | Google terms | downloaded by Android; nothing in the app | Library is `genai-prompt:1.0.0-beta4`, "offered in beta… not subject to any SLA" (Google's page, verified); under 4,000 tokens in; device list and the foreground-only rule were **not** confirmed on the pages read. Card 12 stays the spike |

D81 already rules: a model of this size is never the default and never bundled. If card 41 passes, it would be an opt-in pack for Private notes on capable phones, delivered the way card 26l decides for the speech model. Until then Private notes get Route A, which after cards 33 and 38 is far better than today's.

### 11. Cost

Prices read on Anthropic's pricing page on 2026-11-24; model ids from the models overview the same day.

| Model | Id | Input, per million tokens | Output, per million tokens |
| --- | --- | --- | --- |
| Claude Haiku 5.5 (prompts up to 100,000 tokens) | `claude-haiku-5-5` | $0.10 | $0.50 |
| Claude Sonnet 5.5 | `claude-sonnet-5-5` | $2 | $10 |
| Claude Opus 5.5 | `claude-opus-5-5` | $4 | $20 |

The token counts are **estimates** (the current tokenizer counts about 30% more than older ones; the schema adds some input). Card 39 measures them.

| Request | Tokens in | Tokens out | Haiku 5.5 | Sonnet 5.5 |
| --- | --- | --- | --- | --- |
| Sort one note, level 1a | about 1,300 | about 450 | $0.00036 | $0.0071 |
| Sort one note, level 1b | about 1,700 | about 450 | $0.00040 | $0.0079 |
| Word one answer (8 notes) | about 1,200 | about 300 | $0.00027 | $0.0054 |

| A month | Requests | Haiku 5.5 | Haiku for notes, Sonnet for answers |
| --- | --- | --- | --- |
| Light: 10 notes and 5 questions a day, every question sent | 300 + 150 | about $0.15 | about $0.92 |
| Heavy: 30 notes and 10 questions a day, every question sent | 900 + 300 | about $0.40 | about $1.95 |

Under decision 2b fewer than half the questions are expected to be sent, so the real figure is lower. One-off costs: filing 500 earlier notes, about 18 cents; one full scorecard run on Haiku, about 7 cents, on Sonnet about $1.50. The app's own monthly limit (card 04's spend guard) stays, proposed at $2. Prompt caching is not used: the fixed part of each request is small and the saving would be hundredths of a cent.

### 12. The scorecard

**What it is** (card 27). Two committed files of invented text, `eval/notes.jsonl` and `eval/questions.jsonl` (here and below `eval/` is `app/src/test/resources/eval/`, so the unit tests can read it), grown from the 24 November probe (60 + 60) to about 120 notes and 110 questions by adding: the market scenarios (parking, "last time I did X", gift ideas, facts about people, receipts and return and warranty dates, medication and symptoms, who recommended what, promises); 15 questions about things never noted; 10 misheard names; 10 questions that share no word with their note; 5 Private cases. A third of it is a **held-out** file that rules are not tuned on. Real notes never join it (D53); a weekly look at real notes (Q23) is the true outside check.

Each note line gives the expected records (kind, topic, stance, the fields that matter). Each question line gives the notes that answer it, the facts the answer must contain, and whether "no note" is the right answer.

**How it is scored.** A JVM unit test runs every note through the real pipeline into an in-memory database and every question through the real `AskEngine`, and gives each question one mark:

| Mark | Meaning |
| --- | --- |
| A | a sentence that contains every expected fact and quotes the right note |
| B | a list with the right note first |
| C | the right note in the top three, or a partly complete answer |
| N | correctly said there is no note |
| P | Private handled correctly (counted, not shown, not sent) |
| M | missed: a note exists and was not offered |
| **W** | **confidently wrong**: a sentence without the expected fact, or "nothing" asserted when a note exists |
| **I** | **invented**: an answer containing a fact that is in no note |

It writes `build/reports/understanding/scorecard.md` (a table by group, and every W, I and M listed with its trace) and `scorecard.json`.

**The bars.** `eval/bars.json` holds the floor for each number. A card may raise a floor and may never lower one without a line in DECISIONS. The test fails, and the release gate with it, when a score is under its floor.

| Bar | Always | After cards 27 to 31 | After 32 to 35 | After 36 to 38 | Hosted route (39, 40) |
| --- | --- | --- | --- | --- | --- |
| W, confidently wrong | **0** | 0 | 0 | 0 | 0 |
| I, invented | **0** | 0 | 0 | 0 | 0 |
| Private words in any request body, answer or trace | **0** | 0 | 0 | 0 | 0 |
| "No note" questions answered N | | at least 80% | 85% | 90% | 95% |
| M, missed | | at most 6% | 5% | 3% | 2% |
| Right note first (A + B) | today 60% | 70% | 78% | 88% | 92% |
| Right note in the top three (A + B + C) | today 85% | 88% | 92% | 96% | 97% |
| A, a correct sentence | today 17% | 30% | 50% | 55% | 85% |
| Notes filed `other` | today 53% | no bar | at most 25% | 20% | 5% |
| Multi-part notes split correctly | today 0% | no bar | at least 75% | 75% | 90% |
| Topic right | | | at least 70% | 80% | 92% |
| Tasks found / false tasks (card 04's targets) | | | 90% / at most 5% | same | same |
| Reading numbers exact | | | 95% | 95% | 95% |

"Today" figures come from the 24 November probe; card 27's first job is to reproduce them and write the real baseline. The staged numbers are **proposals** to be reset from that baseline, with one rule fixed in advance: the three "always" rows are zero and are never relaxed.

**Scoring the hosted route without calling it from unit tests.**

1. A developer command (`./gradlew :app:scoreHosted`, a small JVM `main` in the test source set, never part of `testDebugUnitTest`) builds the app's real requests for the corpus, sends them with the key from the `STASH_ANTHROPIC_KEY` environment variable, and saves each full reply under `eval/recorded/<provider>/<model>/<prompt version>/`, one file per case, with a hash of the exact request beside it. Only invented text is ever sent this way. The key is read from the environment, never printed, never written to a file.
2. The ordinary unit tests **replay** those saved replies through the real parser, checks, projection and answer checks, and score them exactly as above. No network.
3. If the request builder, the prompt or the schema changes, the hashes no longer match and the replay reports "recordings are stale". The normal test run stays green; the **release gate** (`./gradlew :app:understandingGate`) fails until someone re-records. A hosted prompt can therefore never ship unscored.
4. Each recorded run's scores, tokens and cost go in `docs/EXPERIMENT_LOG.md`, one row per model and prompt version, so Haiku and Sonnet are compared on the same cases (decision 7).

### 13. Risks

| # | Risk | What limits it |
| --- | --- | --- |
| 1 | Rules written to pass the corpus, not the owner's speech | The held-out third; the weekly look at real notes; the phone-side "That's not it" and re-file counts as a live signal |
| 2 | Splitting a note makes things worse (half a sentence filed as a to-do) | Every record must quote the note; fewer than half the words covered marks it "partly filed"; the cap of eight; a split never creates a kind the unsplit rule would not |
| 3 | The meaning model does not fit the mid-range guide, or the runtime clashes with the speech engine's | Card 36 is a spike with pass bars before anything is wired in; without it the app still has keyword and sound search; one switch turns it off |
| 4 | Meaning search returns something for everything, so "no note" disappears | The two-part "was anything found" test and the 15 "no note" questions with their own bar |
| 5 | Sound matching finds the wrong name | Names only, only when the exact word found nothing, ranked last, and shown as a list unless a second source agrees |
| 6 | The hosted model words an answer from its own knowledge | The four checks; the invented bar at zero; the phone's own quotes shown under every sentence |
| 7 | Number blanking breaks a note the model could have filed (a serial number that is the point of the note) | The phone's rules still read the number; the note is filed by Route A for that part; measured in the corpus |
| 8 | "Stays on the phone" topics leak because the phone guessed the topic wrong | Said plainly beside the switch; "private note" remains the certain way; the corpus has health and money cases with a bar on how many are caught |
| 9 | More kinds, more confusion (opinion or event? wish or task?) | Only task, reading, placement and loan misfiles cost anything (D38's reasoning); those bars are unchanged; one-tap re-file for the rest |
| 10 | The licence of a model's training data is questioned | Recorded in section 10 for the lawyer review (Q48); the model sits behind one small interface and can be swapped, with vectors rebuilt on the phone |
| 11 | Two migrations on the owner's real notes | A safety copy before each; migration tests on realistic databases; the vector table is disposable |
| 12 | Vectors are a copy of the words on an unencrypted debug build | Same exposure as the words themselves today; treated as words by purge, backup and export rules; encrypted with everything else by card 14 |
| 13 | Google ships "where did I put it" inside Android | The design leans on breadth, quoted words with dates, honest "no note", and Private staying on the phone |
| 14 | The scope grows again before the last block has been used (RISKS.md R25) | Cards 27 to 31 change no schema and add no screen; they can be built and lived with for a week before 32 onward |

### 14. What happens to the existing cards and decisions

| Existing | What changes |
| --- | --- |
| **Card 04** (hosted extraction) | **Amended, not replaced.** Its client, provider seam, spend guard, "file earlier notes" and recording tools are built as written. Its section A (schema version 1, prompt `p1`, the known-things and open-task lines) is replaced by card 39's request. Its seed set is folded into card 27's corpus, and its scorer by card 27's test plus card 39's recording command. Build 04 and 39 as one piece of work. |
| **Card 08** (asking) | Pass 1 stands. Its router gains shapes in card 29; `Lookups.rank` is replaced by the retriever (cards 28, 30, 38). **Section D, the tool loop, is deferred**: card 40's single request plugs into the same `AskLoop` seam. Its "out of scope: embeddings" line is overtaken by cards 36 to 38. Read-aloud (item 18) is untouched. |
| **Card 12** (Gemini Nano spike) | Stays optional. It no longer needs card 04: it runs card 27's corpus. Its "out of scope: other on-device models, embeddings" is overtaken by cards 36 and 41. |
| Cards 05, 07 | Unchanged. Their question shapes still route first. |
| Cards 09, 10, 11, 02, 14 | Unchanged. Card 10 must leave the `embedding` table out of backups and delete it in "delete everything"; card 09 receives the "is this a correction of…" and "did this finish…" questions from card 34. |
| Cards 23, 26k | Built. Cards 37, 39 and 40 change their texts as section 9 lists; the hooks are `ExplanationTexts.of`, `ExplanationTexts.row` and the `Outbound` register. |
| D14, D38 and D75, D43, D45, D52 | Amended by proposed D86, D85, D89, D88, D92 respectively. D12, D13, D36, D37, D54, D68, D78, D81 are relied on unchanged. |

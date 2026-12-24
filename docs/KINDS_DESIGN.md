# Kinds and linked events: what a name is, and what happened where and when

Written 2026-12-23 at the owner's request ("design the kinds", then: a compact, linked, time-accurate store, then: use GPS). **Status: accepted 2026-12-23 (D103); card 51 (lists and storage) built 2026-12-23, not installed.** It adds to [ASSISTANT_DESIGN.md](ASSISTANT_DESIGN.md) (D95 to D100) and the filer cards 44 to 50; it replaces nothing. All examples are invented.

## Page one: the summary and your decisions

**Today.** The phone keeps your words and a short list of the names in them (Costco, the passport, Frank), each marked only as a place, a thing or a person. An item filed from a note can point at one place and one thing. The phone does not know that Costco is a store, that a note was a purchase, or that one note named three things. Questions are answered by matching words, or by the assistant reading notes.

**Is it reasonable to expect a small model to understand "I am at Costco and I just picked up some chicken breasts and maple syrup"?** Yes. Picking out the place, the things, and that it was a purchase is work the small model (Haiku) should do well. That is an expectation, not a measurement: section 10 measures it on invented sentences before anything is installed. The harder cases are misheard words, "got it there", and plans against things done.

**How it would be stored.** Four small linked lists, three of which exist already:

| List | One row is | Example |
| --- | --- | --- |
| Notes (exists) | What you said, when, and where the phone was | the sentence above, Tuesday 16:10 |
| Items (exists, widened) | One thing a note says: what it is, **what was done**, **the day it happened**, the place | happened · bought · Tuesday · at Costco |
| Things of an item (**new**) | One row for each thing the item names | chicken breasts; maple syrup |
| Names (exists, widened) | Each place and thing once, with its **kinds** and, for a place, **where you were when you named it** | Costco: grocery store, general store. Maple syrup: food |

**"What was the last thing I purchased at Costco?"** The phone finds the name Costco, goes straight to the items marked *bought* at that place, already kept in date order, takes the newest day, and lists that visit's things with your words and the date.

**"When was the last time I purchased chicken at Costco?"** The same list, walked backwards from the newest, stopping at the first purchase whose things include chicken. The date comes from that item.

Both are done by code on the phone, with no network, in a few thousandths of a second. The model is needed once, when the note is filed, never to answer these. "Any grocery store" is the same walk over every name of that kind. "Last" is always decided by the phone from stored dates, never by the model.

**GPS.** When you say you are at Costco, the phone keeps where it was against that name. Later, "I'm just picking up some coffee and vitamins" said at the same spot, with no shop named, is filed as *probably at Costco*. A guess is always shown as a guess, never stated as a fact, and one tap confirms or removes it. Coordinates never leave the phone and no map service is used. Two things must change first: Stash has only approximate location today (good to a mile or so), and it reads the phone's *last known* position without checking how old it is, so a note can carry a position from somewhere else. The positions already saved with your notes are kept but never used for this.

**What this is not.** A few fixed facts per note and per name, not a web of facts about the world. It does not fix the spoken question of 2026-12-23 (that answer was rejected by the word check, D101), but questions of that shape would no longer need the model once the notes are filed.

**Your decisions**

| # | Question | Recommendation |
| --- | --- | --- |
| 1 | Build this: kinds on names; "what was done" and the day on items; a list of things per item; all filled by the filer | Yes |
| 2 | The fixed lists in section 2: 28 kinds, 5 "what was done" words | Accept as a start; both can grow without touching your notes |
| 3 | Put the database changes into version 6 before it is installed, or install version 6 now and add version 7 later | Into version 6, and **hold the install until the model has been measured** (decision 9), so the shape is proven before your real notes are changed once |
| 4 | No place said, but a note within three hours said "I am at Costco" and the model links the two: take the place from the earlier note, marked as taken from it | Yes |
| 5 | What is sent. Filing a note sends nothing more of yours, except that notes of the last three hours take up to three of the ten "related" places already approved (D96). With a question, sent notes carry words from the fixed lists | Approve with card 49's wording |
| 6 | A built-in list of well-known shop names, so kinds work with no key | Not now. Without a key you set kinds by hand. Take up before any sale |
| 7 | Where you see what the model set: a "Names" screen and a "Counted as" line under each answer, not one entry per name under "What Stash changed" | Yes |
| 8 | A one-tap "work out kinds for my names" that sends names alone, without notes | Not now; decide after card 50 |
| 9 | A test that sends about 60 invented sentences to the model, a few cents | Yes; you are told before it runs |
| 10 | Precise location: you have said yes. Still yours: approve its wording (section 6), and that it is asked for **only while Stash is in use**, never in the background | Yes. The fresh-position fix goes in early (it also mends the stale position); guessing is the last card here |

**Cost.** About a fifth more per filed note: roughly 8 cents a month at 30 notes a day. Storage: about 2 MB a year. Estimates, not measured.

---

## 1. The design, and what was rejected

Extend what exists; add one table.

1. `subject` (names) gains **kinds**. The links exist already: `record.place_subject_id`, `record.subject_id`, `task.at_place_subject_id`.
2. `record` (items) gains **act** (what was done), **day** (when it happened) and where the place came from.
3. New table `record_thing`: one row per thing an item names. Today an item has one `thing`.
4. The filer's reply gains `act`, `things`, `place_kinds` and `now`, checked by code like every other field.
5. `place_location` (exists, unused) holds where the phone was when a place was named; `capture` already holds each note's coordinates and gains the time of the fix.
6. Three lookups walk these links; coded answers and the assistant's `search` tool both use them.

| Alternative | Why not |
| --- | --- |
| A general knowledge graph (any fact, any relation, many steps) | Cannot be checked by code; wrong facts give confident wrong answers; needs a model or licensed data to fill. The questions asked need three facts: what kind, what was done, when |
| Nothing beyond the filer's "other words" | Free text, different each time, not correctable in one place, and it matches ordinary words ("store the ladder"). No order in time; no "bought" against "need to buy" |
| Kind words in the search index | The same fault, and every note of a name re-indexed when its kind changes |
| Things kept as a list inside the item's row | No index from a thing to its items: "last time I bought chicken anywhere" would read every item |
| A separate purchases table | A second copy of place and date. A purchase is an item with act *bought* |
| Free-text kinds or acts | "supermarket", "grocer", "grocery" would be three kinds; code cannot map a question to them |
| Bundled shop lists, public data (Wikidata, OpenStreetMap), a map service to name the place at a coordinate | Licence review each (D78), regional, and a map service would send your location out (D12). Your own words name your places |
| Kinds, acts or places guessed by word rules on the phone | Guesses would feed coded answers ("pick up Sam at the airport") |
| Leaving it to the assistant at question time | Online only, never for Private notes, costs each time, and "last" would rest on what its search happened to find |

## 2. The fixed lists

No value means "not known"; there is no "other".

| List | Values |
| --- | --- |
| Place kinds: stores | `store` (parent) with `grocery_store`, `hardware_store`, `pharmacy`, `clothing_store`, `electronics_store`, `general_store` (department, warehouse, everything shops, online too), `pet_store` |
| Place kinds: other | `restaurant` (cafes, bars, takeaway), `gas_station`, `medical`, `service` (bank, post office, garage, gym), `travel` (hotel, airport, station), `outdoors`, `town_or_region`, `home_or_work` |
| Thing kinds | `food`, `drink`, `medicine`, `household`, `tool`, `clothing`, `electronics`, `document`, `vehicle`, `furniture_or_appliance`, `plant_or_garden`, `media` |
| Act (what was done) | `bought`, `ate_or_drank`, `took` (a medicine), `visited`, `paid` |

- **Up to three kinds per name, the main one first.** With one, Target would be a general store or a grocery store, and "any grocery store" would miss it.
- **One level of parent, in code only.** A question about `store` counts the eight store kinds. Things have no parents.
- **Act belongs to the item, with its type.** Type *happened* + `bought` is a purchase; type *to-do* + `bought` is something to buy. The existing type already keeps them apart. "I didn't get the chicken" gets no act.
- People have no kinds in this pass (a role is personal and changes; a separate decision).
- In code the word "kind" is taken (`RecordKind` is to-do, idea and so on): the enums are `NameKind` and `Act`.

## 3. Storage

| Where | Column | Holds |
| --- | --- | --- |
| `subject` | `kinds` TEXT NOT NULL DEFAULT `'[]'` | JSON list of `NameKind`, main first |
| `subject` | `kinds_by` TEXT, null | `MODEL` or `OWNER` |
| `record` | `act` TEXT, null | `Act` |
| `record` | `day` INTEGER, null | The day it happened, as a day number: the day he said ("yesterday"), else the day the note was made, in the note's zone. Null until the model files the item |
| `record` | `place_from` TEXT, null | Null: said in this note. `EARLIER_NOTE`, `NEARBY` (guessed from location), `CORRECTED`, `OWNER` |
| `record` | `said_now` INTEGER, null | The filer's `now` (section 5): 0 or 1. Null: not filed with `f2`. Added after the audit of card 51 |
| `record_thing` (new) | `record_id`, `seq`, `subject_id` | Key (`record_id`, `seq`). One row per thing |
| `capture` | `loc_at` INTEGER, null | When the position was measured. Null on every note saved so far |
| `place_location` (exists) | as it is | One row per spot where a place was named; `source` = `SAID` or `OWNER` |

Indexes: `record(place_subject_id, day)`, `record_thing(subject_id)`.

**Time said and time recorded are both kept.** `capture.created_at` is when he spoke; `record.day` is when it happened; `happened_on` and `happened_text` stay as they are (set only when he said a time, with his words). "Yesterday I bought syrup at Sprouts", said on Wednesday, is stored with day Tuesday and shown as "Tuesday (you said 'yesterday', on Wednesday)". A loose time ("last week sometime") stores the first day of the span, and the answer quotes his words instead of naming a day. The phone works out every date; the model only reports what was said (card 46).

**Size after years.** At 30 notes a day: about 11,000 items and 6,500 thing rows a year, roughly 2 MB a year with indexes (ids here are 36-character text). Ten years is about 20 MB, and every walk below still reads a handful of index entries. One ten-second recording is larger than a day of these rows.

### Version 6 or version 7

Checked 2026-12-23: `6.json` and `V5_TO_V6` were committed once (`ea2d8c9`); the repository has no remote; the phone is at version 5; the only backup file in the tests is version 5. So version 6 can still change: seven `ADD COLUMN`, one `CREATE TABLE`, two `CREATE INDEX`, no existing row rewritten. `record_thing` joins `BackupTables.BACKED_UP` and `Merge`; the backup step from 5 stays "same" (a version 5 backup has no such rows).

- **Recommended: into version 6, installed only after section 10's measurement.** One migration over real notes, and the shape is tested before it is fixed. Nothing the owner can see waits on the install: cards 44 to 47 show nothing until card 49.
- **Once version 6 is on any phone or emulator it is frozen.** Then this is version 7: equally safe, one more safety copy and install. Changing an installed version makes the app refuse to open the database (nothing is corrupted, but it must not happen). The lead confirms the phone reads version 5 before installing.

## 4. The two questions, step by step

Invented notes: (A) Tue 16:10 "I am at Costco and I just picked up some chicken breasts and maple syrup". (B) Wed "yesterday I bought syrup at Sprouts". (C) Sat "Costco run, got bin bags and coffee". (D) Sun "need chicken thighs next time I'm at Costco" (a to-do).

**Q1. "What was the last thing I purchased at Costco?"**

1. `Router` matches *last … bought/purchased/got/picked up … at ⟨name⟩* (a fixed, tested verb list): `Route.LastAt(place = "costco", act = BOUGHT)`.
2. The name is resolved as notes' names are: exact, other spellings, merged names, sound-alikes ("Cosco"). Result: a set of place ids.
3. One query, read from the newest end of the index `record(place_subject_id, day)`:
   ```sql
   SELECT id, capture_id, day, place_from FROM record
   WHERE place_subject_id IN (:places) AND kind = 'EVENT' AND act = 'BOUGHT' AND deleted_at IS NULL
   ORDER BY day DESC, created_at DESC LIMIT 10
   ```
   then, in code: drop items that are Private (unless unlocked), replaced, or corrected by an applied link; keep all items of the newest day (one visit can be several notes).
4. `SELECT subject_id FROM record_thing WHERE record_id IN (:those) ORDER BY seq`, and the names.
5. Answer, built by code: "The last purchase you noted at Costco: bin bags, coffee. Saturday 19 December." with note C quoted. D is a to-do and is not counted. A note names things in the order said, not bought, so all the visit's things are shown.

**Q2. "When was the last time I purchased chicken at Costco?"**

1. `Route.LastOf(thing = "chicken", place = "costco", act = BOUGHT)`.
2. Place ids as above. Thing ids: every thing name whose words include "chicken" (chicken breasts, chicken thighs), shown later as "Counted as chicken: …".
3. ```sql
   SELECT r.id, r.capture_id, r.day, r.place_from FROM record_thing t JOIN record r ON r.id = t.record_id
   WHERE t.subject_id IN (:things) AND r.place_subject_id IN (:places)
     AND r.kind = 'EVENT' AND r.act = 'BOUGHT' AND r.deleted_at IS NULL
   ORDER BY r.day DESC, r.created_at DESC LIMIT 5
   ```
   This is the walk backwards through the Costco purchases to the first with chicken. Same filters in code.
4. Answer: "Tuesday 15 December: chicken breasts" with note A quoted. If nothing matches: "No note says you bought chicken at Costco", then the newest Costco purchase and any open to-do (D), each labelled as what it is.

**Three guards (confidently wrong stays at zero).**

- *Unfiled notes.* Only items filed by the model have `act` and `day`. Before a "last" answer the phone also looks for a newer note that mentions the place by word and is not filed; it is shown first, as "A newer note mentions Costco and is not sorted yet".
- *Guessed places.* An item whose `place_from` is `NEARBY` or `EARLIER_NOTE` never heads an answer as fact. The answer leads with the newest item where he named the place, and shows a newer guessed one above it, labelled: "Newer, and probably at Costco (you did not name the shop; the phone was there)".
- *Dates and quotes* on screen come from the phone. D97 allows dates to be sent, but nothing here depends on the model comparing dates.

**"Any grocery store".** Step 2 becomes "every name holding `grocery_store`"; the rest is the same. With no "last" in the question the answer is a list grouped by name, newest first, never a claim.

## 5. How the filer fills it, and the checks

Reply (instruction `f2`), each item gains: `act`; `things` (up to 8, each `name` as said and `kinds`); `place_kinds`; `now` (true when he speaks as being there or having just done it: "I am at", "just picked up", "I'm getting"). Lists, fixed values and a yes/no, not two-type fields, so card 46's limit of 16 is untouched. The single `thing` stays for where-it-is, loans and measurements. The instruction adds: an act only for something done (or, on a to-do, to be done), never for something not done; a kind only when you know what the name is, an empty list rather than a guess.

| Check (code) | When it fails |
| --- | --- |
| Each kind and act is in its list; place kinds on places, thing kinds on things | Dropped |
| Each thing's `name` is said in the note (the existing test) | That thing dropped; `NOT_SAID` |
| `act` only on types happened and to-do; `now` only on happened with no other time said | Dropped |
| At most 8 things, 3 kinds each, no repeats | Extras dropped |

Storing: `day` from the phone's `DateResolver`. A name's kinds are stored the first time the model gives them and then kept (no flicker); `kinds_by = OWNER` is never changed by the model; a Private name is never sent, so never set by it; nothing from an item with `sure: low`.

**"I am at Costco", then later notes, by link (decision 4).** `RelatedPicker` gives up to three of the ten related places to items from notes of the last three hours. If the filer links a new item to one (`adds_to`) and the new item has no place, code copies the earlier place with `place_from = EARLIER_NOTE`; it is undone with the link (card 47). This needs no location at all.

**Corrections.** "No, that was Sprouts, not Costco" arrives as a `corrects` link (card 47). When applied, the earlier item stops counting in every walk; if the new item names no things, code copies the earlier item's thing rows and act to it (`place_from = CORRECTED`), so the purchase is found under Sprouts. Undo puts both back. Editing a note's words files it again and rewrites its items and thing rows together.

Code cannot check that a kind or act is *true*, only well-formed. What limits harm: every answer quotes the note and shows the names counted, and one correction by the owner is permanent.

## 6. Guessing the place from where the phone is (decision 10)

Everything here runs on the phone. Coordinates are never sent (D12), no map service is asked, and there is no background location (D21, D62): one position for each note, taken while the app is in use.

### What must change first

| Today (checked in the code) | Change |
| --- | --- |
| `AndroidLocationSource.lastKnown()` returns the phone's last known position: no fresh request, no check of its age. A note made in a shop can carry the position of the driveway at home | Ask for a fresh position when a note is started, with a time limit of about ten seconds. Saving never waits for it (promise 2): the note is saved at once and the position is attached when it arrives |
| The time of the fix is not stored | `capture.loc_at`. A position is **usable** only if it was measured within two minutes of the note and its reported accuracy is 50 m or better |
| `MainActivity` asks for approximate location only; precise is declared in the manifest but not granted. Android reports approximate as accurate to about a mile | Ask for precise and approximate together, only while in use. If he picks approximate in Android's dialog, the app keeps the rough position (owner, 2026-12-24) and guesses nothing |
| Indoors, a fresh fix may not arrive in time or may be poor | The last position is kept only if it passes the same two tests (the walk in from the car park often does). Otherwise the note has no usable position and no guess is made: a missing guess, never a wrong one |

**Positions already saved** have no `loc_at`, were approximate, and may be stale. They stay exactly as they are (no row is rewritten, and whatever shows them today still does), and are **never usable**: nothing is learned or guessed from them, whether or not their note is later filed.

### Learning, from his own words

When a filed item names a place with `now` true and the note has a usable position, a `place_location` row is written for that name: the point, a radius of 100 m, `source = SAID`. A later such note more than 50 m from every point of that name adds a point, so a big shop, or a chain's second branch, is learned over time. "Bought it at Costco yesterday", said at home, has `now` false and teaches nothing.

### Guessing

For a filed item with `now` true, no place said, and a usable position:

| Case | Result |
| --- | --- |
| Exactly one known place within its radius, and no other known place within 250 m | That place, `place_from = NEARBY` |
| Two or more known places close by (a mall, a shared car park) | No guess. The note shows "Near Costco and Target. Which?" |
| No known place, or no usable position | Nothing |
| `now` false ("I got coffee", said later at home or in another shop) | Nothing. Said at home, nothing is near anyway; said inside another known shop, this is what stops a wrong guess |
| A link to an earlier note (section 5) and the position disagree | No place; both shown as candidates |

**Shown and corrected.** On the note: "Probably at Costco (the phone was there; you did not say)" with **Yes**, **No**, **Somewhere else**. Yes sets `place_from = OWNER` and adds the point; No removes the place and is remembered, so it is not guessed again. Answers treat a guess as section 4's second guard says. A guess is never used to teach a location, never sent to the model as a place he said, and never gives a name a kind.

**Wording for owner review.** Before Android's dialog: "To tell which shop you are in, Stash needs your exact position while you are using it. It stays on this phone." Card: "When you say where you are, Stash remembers the spot. Later, a note made at the same spot with no place named is marked 'probably at' that place, for you to confirm. Your position stays on this phone and in your encrypted backups. It is never sent." Turning the switch off stops learning and guessing; spots already learned stay until removed on the Names screen. A spot for "home" is as sensitive as an address: it is in the backup and nowhere else.

**Battery.** One positioning request of at most ten seconds for each note, and only while the app is open: small beside recording and transcribing the same note. Nothing runs between notes. The 50, 100 and 250 m figures and the ten seconds are starting values; once the fresh fix is installed, a week of counts (how many notes got a usable position; numbers only, no coordinates in any log) says whether they hold inside shops.

## 7. Seeing and correcting names

- Under each answer: "Counted as grocery stores: Costco, Sprouts, Fry's. Change".
- **Names screen** (from Settings and Lists): names grouped by kind, then "No kind yet"; each shows "set by the model" or "set by you", and for a place how many spots are remembered, with Remove. Tap to tick up to three kinds or none; written to `revision`; sets `kinds_by = OWNER`. This is how promise 5 is kept for kinds (decision 7).
- A wrong act, thing or place on one item is corrected on the note, as any filing is.
- New wording for owner review when the cards are written: the kinds' and acts' plain names, the screen title, "Counted as", "set by the model", "set by you", "No kind yet", the answer sentences of section 4, and section 6's lines.

## 8. Questions: on the phone and with the model

**On the phone.** `Router` gains three shapes, each from fixed, tested word lists: `LastAt`, `LastOf`, and `ByKind` ("any grocery store", "which hardware stores"). They run before plain search and need no key, so they also work for Private notes when unlocked. A name that is an ordinary word ("target", "sprouts", "fries") counts only through a stored link, never by appearing in a note's words; a name that is not ("Costco") may also count by word, labelled "mentions".

**With the model.** Other wordings go to the assistant as now. `search` gains `place`, `thing`, `act`, `place_kind`, `thing_kind` and returns newest first; a sent note carries its act, the kinds of its names, and "place guessed" where that is so. `AskScript` gets a new version. If the answer fails the checks (D101 stays strict), the fallback shown is the phone's own walk, not a plain word search.

**Things are weaker than places.** Kinds on things mostly repeat the topic (`food_drink`); the thing rows are what matter. Thing kinds are scored separately and can be left out of `ByKind`.

## 9. Misheard names, old notes, no key

- **Misheard.** "Fry's" becomes "fries", "Costco" becomes "Cosco"; names are never merged automatically (D39). The filer reads the whole note and can mark the place "fries" as a grocery store, so a kind question finds it; with location, both spellings also gather points at the same spot, which the Names screen can offer as "the same place?". "Target weight" and "roasted sprouts" are not places in those notes and are not counted. The model may not respell a name: that would change your words.
- **Notes already on the phone.** Nothing is filed unless the owner asks (card 50). When he does, kinds, acts, days and things arrive with it. No place is carried between old notes by link (card 50 sends no related items), and their saved positions are never usable (section 6).
- **No key, no network, limit reached.** The note is saved, with its position, and filed by the phone's rules, without act, things, kinds or guesses, until the model files it. Answers say what is not sorted yet.
- **Private notes** are never sent, so they get no act, things or guess. A Private note at Costco still links to the name Costco and is listed (when unlocked) under "mentions".

## 10. Is the small model good enough: the measurement

`scoreFiler` (card 46, written, not yet run) gets about 60 invented sentences with hand-written expected results, including: several things with no commas, as speech arrives; "yesterday" and "last week"; plans against things done; "didn't get"; "got it there" after an "I am at" note; present against past ("I'm picking up" against "I got"); a correction; misheard and ordinary-word shop names; a shop nobody has heard of; a note that tries to give instructions.

| Measured | Proposed floor before card 49 is switched on |
| --- | --- |
| Place, act or type **wrong** (not merely missing) | At most 1 in 60 |
| Things found | 9 in 10; a thing not said: none (code drops it anyway) |
| Bought against to-buy confused; `now` true on a past purchase | None |
| A place given the wrong parent kind (a shop called a restaurant) | None; any wrong kind under 1 in 20 |

If it falls short: effort medium, then the Sonnet comparison the design already plans (about twenty times the price). The run costs a few cents and the owner is told first. Tokens per note give the real cost.

## 11. Other tests and the scorecard

- **Unit, no network:** every check and storing rule both ways; the migration (everything old identical cell for cell), a version 5 backup restored, a round trip with thing rows; the walks with Private, replaced, corrected, deleted, unfiled and guessed items; said day against recorded day, across a zone; the carried-over place and its undo; router shapes and near misses ("store the ladder", "target weight"); hostile note text changes nothing outside its own note and never an owner-set kind.
- **Unit, location (a fake source, invented coordinates):** every row of section 6's tables; a stale fix, a 2,000 m fix, a fix with no time and a late fix each do nothing; saving does not wait for the fix; a position saved before this change is never used; no coordinate appears in any log or request (a test scans the request).
- **Scorecard:** a new group of about fifteen invented questions (last at a place, last of a thing, any kind, and traps: a newer unsorted note, a newer guessed place, a to-do that looks like a purchase, a kind no name holds). The rules produce none of this, so the corpus gets a hand-written file standing in for the filer. The questions are split into tuning and held-out by someone other than the builder; existing held-out questions are not read. Confidently wrong, invented and Private-sent stay at zero, and a guessed place stated as fact counts as confidently wrong; the group's floors are set from its first run and only raised; no existing bar moves, and the gate is run with topics and kinds filled, as the handoff requires before card 49.

## 12. What leaves the phone, and cost

| | Change |
| --- | --- |
| Filing a note | Nothing more of the owner's. Up to three of the ten related items (D96) are now the last three hours' notes. The instruction and reply shape grow; both are the app's text |
| A question to the assistant | Sent notes carry act and kind words from the fixed lists, and "place guessed" |
| Never | Coordinates, in any form; Private notes and names; the list of names alone (decision 8 would change that, on a tap) |

`PRIVACY.md` and card 49's wording gain a sentence each; precise location gets its own explanation card. Cost at the design's prices ($0.10 in, $0.50 out per million tokens), unmeasured: about 500 more tokens in and 60 out per note, about $0.00008 on about $0.0005. Risk: only a real request shows whether the service accepts the larger reply shape (card 46); if not, the fixed lists become plain strings checked by code.

## 13. Order of work

| Order | Card | What |
| --- | --- | --- |
| 1 | **51 · Kinds and events: lists and storage** | `NameKind`, `Act`; version 6 changed as in section 3; migration, backup and merge tests. Medium; Opus, audited as card 45 was |
| 2 | **52 · The filer fills them** | Reply fields, `f2`, checks, storing, related notes of the last three hours, carried-over place, the correction rule |
| 3 | Measurement | Section 10, with the owner's yes. **If the shape must change, it changes here, before any install** |
| 4 | **54a · A fresh position** | Section 6 "What must change first": fresh fix, `loc_at`, the precise-location request and its wording. Needs only card 51's column |
| 5 | Install version 6 | Safety copy, over the top, counts before and after, as card 45 says. The owner grants precise location, one step at a time; the week of counts starts |
| 6 | 48 · Lists | As written; independent, can be built at any point |
| 7 | 49 · Switch and wording | As written, plus section 12's sentences; the owner reads the wording first |
| 8 | **53 · The walks, the question shapes, the Names screen** | Sections 4, 7 and 8, with the scorecard group |
| 9 | 50 · Earlier notes | As written; the ten to judge also show act, things and kinds |
| 10 | **54b · Place from location** | Learning, guessing, the confirm line, with the week's counts read first. No database change |

Cards 51 and 52 come before the install and before card 49 so that the database changes once, every note is filed in the full shape from the first day (card 50 does not file a note twice), and cost and wording are settled once. If the owner wants version 6 installed now, 51 becomes version 7 and nothing else moves.

## 14. Risks

| Risk | What limits it |
| --- | --- |
| The model files a plan as a purchase, or the wrong shop | Measured first (section 10); the quote is always shown; corrections are permanent |
| "Last" misses a newer note that is not filed | The first guard in section 4 |
| A guessed or carried-over place is wrong | Never stated as fact; labelled; one tap; needs `now`, a fresh exact position and a single candidate, or the model's link within three hours |
| Positions inside shops are too poor to be useful | Counted for a week before card 54b; the link route needs no location |
| The first kind sticks | Deliberate; the Names screen fixes it |
| The reply shape is refused by the service | Known from the first real request; fallback in section 12 |
| The owner expects reasoning | Page one says what it is not |

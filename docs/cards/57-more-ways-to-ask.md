# 57 · More ways to ask a "last time" question (router r5)

**Status: written and built on the PC 2026-12-25 (see the end), not installed.** From [DESIGN_AUDIT_2026-12-25.md](../DESIGN_AUDIT_2026-12-25.md), finding F4 and its appendix. Read [00-READ-FIRST.md](00-READ-FIRST.md) and card [53](53-walks-questions-names.md) first.

| | |
| --- | --- |
| Size | Small to medium |
| Suggested builder | Sonnet; Opus reads the near misses before it is committed |
| Depends on | 53 B |
| Needs the phone | No |
| Sends anything | No |

## Goal

The ways the owner really words "what did I last buy there" and "when did I last buy that" reach the walks of card 53. Today 11 of 44 tried wordings do, three of them with the place or thing read wrongly.

## Scope

Only `Router.walk` and its patterns and helpers in `ask/Router.kt`, and `Router.VERSION` = `"r5"`. `Router.route`, `Walk.kt`, `WalkWords.kt`, `Lookups` (`matching`, ranking, search) are not touched. The walks, their guards and their sentences stay as they are: a wording either becomes one of the existing `Walk` values or stays out.

Each change below applies to the walk shapes only.

1. **"we" for "I"**: "we" is read as "I", and "were we" as "was I".
2. **A tail is dropped** before the place or thing is taken: "and when", "and where", each with anything after it ("and where did I get it"). Today it ends up inside the name ("costco and when").
3. **"some of" and "few"**: "what were some of the last things ...", "the last few things ...".
4. **"is" for "was"**: "when is the last time ...", "when's ...".
5. **Bare and asked-about forms**: "(the) last time I bought X (at Y)"; "tell me", "can you tell me", "do you know", "do you remember", "any idea" before "when I last bought X (at Y)", "what I last bought at Y", or "the last time I bought X".
6. **"Where"**: "where did I last buy X" is `LastOf` with no place; the sentence already ends ", at Costco".
7. **"How long"**: "how long ago did I buy X (at Y)", "how long (has it been) since I bought X (at Y)", for every verb of `VERBS`; "how long since I was (last) at Y" is a visit.
8. **No "last", for buy and purchase only**: "when did I buy X (at Y)", "where did I buy X". Never for get, have, take, eat, drink, order ("when did I get home"). Not a walk when the thing or place holds a time phrase ("last week", "yesterday", "in November", "on Friday", "recently").
9. **"went to" and "was there"**: "what did I get the last time I went to Y"; "what did I pick up at Y the last time I was there".
10. **"order", "ordered"** join `VERBS` as `BOUGHT`, `plain = false`.
11. **"my last Y trip / run / visit"** and "my last trip to Y": "when was ..." is a visit; "what did I buy on ..." is a purchase there.

## Out of scope

"What is the last thing I bought" with no place (no such walk; it needs a new sentence). "What did I get at Costco" with no "last" (a list, left to search, as the existing near-miss test says). Questions with a date range. "Did I", "have I" (the older route's). Errand questions (card 59). Any wording the model would have to read (card 61).

## Acceptance checks

In `WalksTest`, with its helpers `at(place, act = BOUGHT)` and `of(thing, place = null, act = BOUGHT, plain = true)`.

**`theShapes` gains these rows** (every existing row stays):

| Question | `Router.walk` gives |
| --- | --- |
| What were the last things I bought at Costco and when | `at("costco")` |
| What were some of the last things I bought at Costco and when | `at("costco")` |
| What were the last few things I got at Costco | `at("costco")` |
| When did I last buy chicken and where | `of("chicken")` |
| When was the last time I purchased chicken and where did I get it | `of("chicken")` |
| What did we buy at Costco last time | `at("costco")` |
| When did we last buy chicken | `of("chicken")` |
| When was the last time we went to Costco | `at("costco", Act.VISITED)` |
| When were we last at Costco | `at("costco", Act.VISITED)` |
| When's the last time I got chicken | `of("chicken", plain = false)` |
| When is the last time I bought chicken | `of("chicken")` |
| Last time I bought chicken | `of("chicken")` |
| The last time I bought chicken at Costco | `of("chicken", "costco")` |
| Tell me the last time I bought chicken | `of("chicken")` |
| Can you tell me when I last bought chicken | `of("chicken")` |
| Do you know when I last bought chicken at Costco | `of("chicken", "costco")` |
| Do you remember what I last bought at Costco | `at("costco")` |
| Where did I last buy chicken | `of("chicken")` |
| Where did I buy the chicken | `of("chicken")` |
| When did I buy chicken | `of("chicken")` |
| When did I buy chicken at Costco | `of("chicken", "costco")` |
| How long ago did I buy chicken | `of("chicken")` |
| How long has it been since I bought chicken | `of("chicken")` |
| How long since I bought chicken at Costco | `of("chicken", "costco")` |
| How long ago did I take ibuprofen | `of("ibuprofen", act = Act.TOOK, plain = false)` |
| How long since I was last at Costco | `at("costco", Act.VISITED)` |
| What did I get the last time I went to Costco | `at("costco")` |
| What did I pick up at Costco the last time I was there | `at("costco")` |
| When did I last order filters | `of("filters", plain = false)` |
| What did I last order from Amazon | `at("amazon")` |
| When was my last Costco trip | `at("costco", Act.VISITED)` |
| When was my last trip to Costco | `at("costco", Act.VISITED)` |
| What did I buy on my last Costco run | `at("costco")` |

**`nearMisses` gains these** (each must give null; the 14 there now stay): What did I get at Costco · What did we buy at Costco · What did I buy yesterday · What did I buy last Saturday · What have I bought at Costco this month · When did I buy chicken last week · When did I buy chicken at Costco in November · How often do I buy chicken · Do we have chicken · Did I buy chicken at Costco · Have I bought chicken recently · What's the last thing I bought · What was the last thing I ordered · When did I get home · When did I have the flu · When did I take the car in · Where did I put the chicken · Where did I get the idea · How long ago did I call the plumber · When was my last oil change · When did we last talk to Sam · What should I get on my next errand · What do I need to do while I'm out · Tell me about Costco.

**Through `ask`, on the `design()` notes**, one of each family, with the existing sentences:

- "What were some of the last things I bought at Costco and when" gives "The last purchase you noted at Costco: bin bags, coffee. Saturday 19 December."
- "When did we last buy chicken" and "Where did I buy the chicken" give "The last time you noted buying chicken: Tuesday 15 December: chicken breasts, at Costco."
- "How long ago did I buy syrup" gives the syrup sentence of `theLastOfAThingWalksBackToTheVisitThatHadIt`.
- "When was my last Costco trip" gives "The last time you noted being at Costco: Saturday 19 December."
- With nothing filed, each new wording is answered as before this card (extend `withNothingFiledEveryShapeIsAnsweredAsBefore`).

Any test that expects `"r4"` now expects `"r5"`. `AskRouterTest` must pass unchanged otherwise: the older routes are not touched.

Then: all unit tests; `:app:understandingGate` (its corpus files nothing, so its totals should be the same); and `:app:understandingGate -Pfiled=app/src/test/resources/filer/scorecard-replies-20261225.json`, where answers may move: totals not lower, W and I at 0, no `recording` failure. If a total drops, narrow the shape that caused it; do not read a held-out question to find it (a failing gate prints ids: read the totals only), and report what was narrowed.

## New wording (OWNER REVIEW)

No new sentence. One thing for the owner to know: "how long ago did I buy chicken" is answered with the day ("The last time you noted buying chicken: Tuesday 15 December ..."), not with a length of time; the note under it shows how long ago.

## Risks

- A looser shape takes a question from the model or from search and answers it from filed items. With nothing filed, or nothing safe to say, the walk still gives null and the question goes on as before, so the cost of a wrong match is a walk that finds nothing. Rule 8 is the loosest: keep it to buy and purchase.
- "Order" at a restaurant is filed as eating, not buying, so "what did I last order at the cafe" finds no purchase and goes on as before.
- 31 of the audit's 44 wordings reach a walk after this card, one fewer than the audit asked for: "what did I get at Costco" stays a list question. The other 12 are not "last" questions over filed items, or have no place.

## What was built, and what differs

Built 2026-12-25, in `ask/Router.kt` only: new patterns for `Router.walk`, a rewording step before them ("we", the "and when/where" tail, the bare and asked-about forms), a time-phrase check for the no-"last" forms, `order` and `ordered` in the verbs, and `VERSION` `r5`. `Router.route` and `normalise` are as before.

All 33 wordings in the card reach their walk, and every near miss is still none. Readings taken where the card was not explicit, each the narrower one:

- The bare and asked-about forms take "bought" and "purchased" only, not the other verbs.
- "Where did I (last) buy X" takes buy and purchase only, and is not a walk when X holds "at" or "from".
- "How long since I last bought X" (with "last") was not listed and is not a walk.
- A time phrase is: yesterday, today, tonight, recently, lately, ago, last, weekend, "other day", a weekday, this or next with a part of the day, week, month or year, and in, on, during, since, before or after with a month, "the 3rd", a season or a year.

Tests: `WalksTest` has the card's rows and near misses, a new test of the sentences through `ask`, and the nothing-filed test covers every new wording. `AskRouterTest` and `AskEngineTest` now expect `r5`.

1482 unit tests, 0 failed, 2 skipped. Gate, whole corpus: A 39, B 24, C 13, N 5, P 7, M 24, W 0, I 0. With the saved filing recording: A 44, B 39, C 6, N 5, P 7, M 11, W 0, I 0, 0 requests not recorded. No shape was narrowed for the gate.

# 35 · Lists that keep themselves

**Status: accepted 2026-11-24, not built.** Design: [UNDERSTANDING_DESIGN.md](../UNDERSTANDING_DESIGN.md) section 8. Read [00-READ-FIRST.md](00-READ-FIRST.md) first.

| | |
| --- | --- |
| Size | Medium (two days) |
| Suggested builder | Sonnet |
| Depends on | 32, 33, 34 |
| Needs the phone | Yes, over a week of use |
| Needs an API key | No |

## Goal

The owner opens Stash and sees what he said he wanted to watch, read and hear, what he liked, what he is out of, who has his things, and what he knows about people, without having filed any of it. Nothing on these lists reminds him.

## Scope

1. A **Lists** tab (debug title `[Lists]`). Lists are queries over records; there is no list table and nothing to keep in step.

   | List | Query |
   | --- | --- |
   | To watch | open `WISH`, topic `movie` or `tv` |
   | To read | open `WISH`, topic `book` |
   | To listen to | open `WISH`, topic `music` or `podcast` |
   | To try | open `WISH`, topic `food_drink`, `place`, `game`, `product`, or none |
   | Liked · Didn't like | `OPINION` by stance, grouped by topic |
   | Shopping | open tasks tagged shopping, grouped by shop ("Anywhere" last) |
   | Lent and borrowed | open loans (`Lookups.loans`) |
   | Gift ideas | `IDEA` with topic `gift`, grouped by person |
   | People | records with a person subject, grouped by person, facts first |
   | Where things are | the latest placement per item, stale ones marked |

2. A list with nothing in it is not shown. The tab's first screen is the names with counts; Private items are not counted or shown (the same rule as answers, until card 02).
3. A row: the title (the subject for wishes and opinions), the quote, the age and date, who recommended it, a picture mark. Tap → the note. Long press or the row's menu → **Not right?** (card 34).
4. Wishes have a tick: `done_at`, `done_how = TAP`, `WISH_DONE` revision, pinned, five-second undo. "Show done" at the foot of the list.
5. Shopping rows tick through the existing task "done" action (card 05); nothing new.
6. A search box on the tab uses the retriever with the list's filters.
7. `Router`: "show me my (watch|reading|shopping) list", "what's on my (watch|reading) list" → the list as an answer, each item quoted.
8. **Wishes never nag.** They are not tasks: no digest line, no reminder, no expiry, no count in "You have N things". A unit test asserts no code path in `reminders/` or `domain/Nudge*` reads the `opinion` table.
9. Capability: none (lists send nothing and need no permission). No row on "What leaves my phone".

## Out of scope

Editing a list item's words (that is fixing the note). Sharing or exporting a list (card 10). Manual lists. Reordering. A widget (D30: nothing outside the app lock shows note content).

## Acceptance checks

- **Unit:** each list's query against a seeded database, including done, superseded, deleted and Private rows.
- **Unit:** the no-nag test in item 8.
- **Unit (Robolectric):** the tab with empty, short and long lists at 200% text; tick and undo; "Not right?" reachable.
- **Unit:** the two list questions answer with every open item quoted.
- **Scorecard:** "What do I want to watch?", "What shows do I like?", "What's on my shopping list?" are A; no bar falls.
- **Real phone, over a week:** the owner adds wishes and opinions by voice as they occur. After a week, write in the log: how many appeared on the right list, how many needed "Not right?", and whether he opened the tab unprompted.

## Notes and risks

- The week of use is the real check of cards 32 to 35 together; this is a good place to stop and look before meaning search.
- Keep the first screen to names and counts. A wall of everything is a journal, which this is not.

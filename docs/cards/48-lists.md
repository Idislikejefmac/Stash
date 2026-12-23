# 48 · Lists: to do, reminders, ideas, musings, someday

**Status: written 2026-12-23, not built.** Step 2, slice 5 (list in [44](44-filer-reply-shape.md)). Design sections 4.1, 8.2. Replaces card 35 (its opinion, shopping, people and gift lists are not built here).

| | |
| --- | --- |
| Size | Small to medium |
| Suggested builder | Sonnet |
| Depends on | 45 (47 for "replaced" items) |
| Needs the phone | Later, for the screen |
| Sends anything | No. It reads the database only |

## Goal

One screen where the owner sees what he said he would do, be reminded of, thought of, mused on and might do someday, without having filed any of it. Nothing on it nags.

## Scope

1. **`Lookups.listOf(kind, topic?, includeSensitive)`** (no default for the last) over the existing source. A list is a query; there is no list table. Left out: Private notes (not counted either), notes in the bin, and an item replaced by a later one (`supersedes_record_id` points at it).

   | List | Query | Order |
   | --- | --- | --- |
   | To do | open or snoozed tasks with `remind = 0` | opens the existing To handle screen; this row shows only its count |
   | Reminders | open or snoozed tasks with `remind = 1` | soonest first; no date last |
   | Ideas | `IDEA` | newest first |
   | Musings | `MUSING` | newest first |
   | Someday | `SOMEDAY` | newest first |

2. **Screen** (`ui/ListsScreen.kt`, debug title `[Lists]`, reached from `MainActivity` only, so the locked-phone rule holds). First view: the list names with counts; a list with nothing in it is not drawn; with none at all, one sentence. A list: rows of title, the quoted words, age and date, and the topic's plain name when it has one. Above the rows, one chip per topic present (shown when there are two or more); a chip filters. Tap a row to open the note.
3. **Reminders** rows show what he said about time and the day it resolved to, and the time when `remind_at` is set. Under the list's title, one line says that the time is approximate for now (exact alarms are step 3). Ticking, snoozing and dropping use card 05's existing actions; nothing new.
4. **Never nags.** Ideas, musings and someday have no tick, no badge, no notification. The test from card 45 (nothing in `reminders/` or the nudge code reads these kinds) stays green.
5. **The assistant's tools.** `list` and `search` accept the three new kinds and `reminder` (a task with `remind = 1`). The tool descriptions change, so `AskScript` becomes version `a2` and its stored request file is renewed. What a question sends does not widen: the same notes, under more names. Say so in the hand-back.
6. Minimum touch target 56 dp; works at 200% text and with TalkBack; `Dbg` logs counts only.

## Out of scope

Ticking a someday item, re-filing ("Not right?"), a search box on the screen, new router shapes ("show me my ideas": the assistant answers those), opinions and the lists of card 35 that need them.

## What the owner sees before card 49

The phone's rules already make to-dos and ideas, so **To do** and **Ideas** have rows as soon as this is installed. Reminders, Musings and Someday stay hidden until the model files notes.

## Acceptance checks

- Unit: each list's query with a seeded database: Private left out and not counted, binned left out, a replaced item left out, order, the topic filter.
- Unit, screen (Robolectric): empty lists are not drawn; the all-empty sentence; chips appear at two topics; a row opens its note; the reminders line.
- Unit: the `list` tool with each new kind; the renewed request file; a Private note in none of them.
- All existing tests; the scorecard gate; `:app:scoreAssistant` is **not** run.

## New wording (OWNER REVIEW)

| Where | Words |
| --- | --- |
| Main screen entry, title | "Lists" |
| List names | "To do" · "Reminders" · "Ideas" · "Musings" · "Someday" |
| Nothing anywhere | "Nothing here yet. Lists fill themselves from what you say." |
| Under Reminders | "For now a reminder comes at about the right time, not to the minute." |
| Topic names (chips) | Movies · TV · Books · Music · Podcasts · Games · Food and drink · Places · Products · Shopping · Home · Car · Health · Weather · People · Gifts · Money · Work · Schedule · Pets · Other |

## Risks

- The phone's rules call some things ideas that are not; the Ideas list will show that on the owner's real notes from the first day. That is information, not a fault of this card.
- Two ways to reach to-dos (this screen and To handle) may confuse; folding them into one is the owner's choice later.

# Stash as a memory assistant: how it works and how it is built

Written 2026-12-23, revised the same day after an independent audit (Fable). **Status: accepted by the owner 2026-12-23 (D95 to D100).** Nothing here is built yet. It builds on the working app and on [UNDERSTANDING_DESIGN.md](UNDERSTANDING_DESIGN.md) (cards 27 to 31 built); where the two differ, this page is the one to follow.

## 1. What it is

You say whatever is on your mind. Stash keeps your words, works out what they are, and keeps track. Later you ask in your own loose words, and an assistant on the phone looks through your notes and answers, showing the words you said and when.

Five promises, in order of importance:

1. **A note is never lost.** It is saved on the phone before anything reads it.
2. **Capture never waits.** No network, model or question stands between you and "saved".
3. **Answers come from your notes.** Each answer shows the notes it rests on, or says there is none.
4. **Private stays on the phone.**
5. **Nothing changes behind your back.** Whatever the model changes, including while filing a note, is listed where you can see and undo it.

## 2. What using it looks like

| You say or ask | What happens |
| --- | --- |
| "Need to get furnace filters next time I'm at Home Depot" | To-do, shopping, Home Depot |
| "Remind me to call the dentist Thursday at 3" | Reminder at 3 on Thursday (step 3; today's reminders are only approximate) |
| "Funny how the garden looks better when I ignore it" | Musing. Never nags |
| "Idea: a shelf over the washer" | Idea, home |
| "Passport's in the safe now" | Where it is; the older place becomes history |
| "What was that show Frank said I should watch?" | The assistant searches, finds it, answers with your words and date |
| "What have I been meaning to do around the house?" | Gathers several open to-dos and ideas about the house |
| "I did the filters" | Ticks the to-do and lists that under "What Stash changed", with Undo (decision 5) |
| "No, that was the car, not the truck" | Corrects the last note it filed or showed |

## 3. The parts

```
 capture (built) ──► saved words + recording (built)
                        │
                        ├─ Private check, on the phone (built)
                        │
                        ├─ phone rules, instantly (built)          ◄─ offline, Private, no key
                        │
                        └─ FILER: one request per note ──► items, types, links ──► database
                                                                                      ▲
 question (Ask screen) ──► coded answers for simple ones (built)                      │
                        └─ ASSISTANT: a short loop on the phone ── tools ─────────────┘
                                 │
                                 └─► answer + your quoted notes, proposed actions
```

There are two model jobs, both called from the phone with your key. There is no server of ours and nothing running at Anthropic between requests.

- **The filer** runs once after each note. One request, a fixed reply shape, no tools.
- **The assistant** runs when you ask something the phone cannot answer by itself. It may call tools several times before answering.

Code on the phone owns the database. The model only ever returns a request to look something up or a proposal; code checks it and carries it out.

## 4. The filer

### 4.1 What it decides

One note can hold several things, so it returns up to eight **items**, each with:

| Field | Notes |
| --- | --- |
| type | to-do, reminder, idea, musing, where-it-is, fact, happened, measurement, loan, opinion, someday, unsure |
| title | A short line for lists |
| quote | The exact words it came from; checked by code |
| topic | One of a fixed list (home, car, health, money, movie, book, person, and so on) |
| tags | Free words, for finding. Nothing behaves differently because of a tag |
| people, place, thing | Names as said |
| when | What you said about time ("Thursday at 3"), turned into a date by the phone |
| other words | Words you might later search with ("dog lead" for "leash", "film" for "movie") |
| links | "finishes", "corrects" or "adds to" an earlier item, by its short number |

A **type** exists only where the app behaves differently: a reminder sounds, a to-do stays open, where-it-is keeps the latest, a musing and an idea are kept and never nag, someday goes on a list.

The "other words" field is the cheapest way to make loose questions work: the phone's own word search then finds the note even offline.

### 4.2 Related notes

To know that "I did the filters" finishes something, the filer needs to see it. The phone picks up to ten related items and open to-dos by its own search and sends them with the note, without Private ones. This is wider than the earlier approval (D88, words and word list only) and is decision 2 below.

### 4.3 Changes the filer makes

"Finishes" and "corrects" change older items, sometimes hours after the note, when the network returns. So:

- A clear match is applied and listed under **What Stash changed** (on the main screen, with a count), each with Undo.
- An unclear match changes nothing; it is listed there as a question.
- This changes D43 ("the model never writes to the database or schedules anything"): the model proposes and code applies without asking first. Decision 5.

### 4.4 When it cannot run

The phone rules file the note at once, as today. The note waits and is filed properly when the network, key and monthly limit allow. Anything you have touched is kept as you left it.

### 4.5 Earlier notes

The notes already on the phone are filed only when you ask. It starts with **ten, shown to you to judge**, then offers the rest with the count and estimated cost. Private notes are left out and counted on screen. Some older notes may still be marked Private only because they hold a phone number (the rule before D90); the existing review screen covers those.

## 5. The assistant

### 5.1 The loop

Hand-written in Kotlin against the Messages API (no agent library). The request starts with your recent notes (about 30 days) and open items, so many questions need no search at all (decision 1). Limits: at most 5 model turns, 10 tool calls and 30 seconds; then it answers with what it has or falls back to the phone's own list. A follow-up question continues the same exchange for a few minutes; the exchange is held in memory only.

### 5.2 Tools that read

| Tool | Returns |
| --- | --- |
| `search(words[], type?, topic?, person?, from?, to?, status?)` | Up to 15 items: short number, type, date, quote. Several wordings in one call |
| `open_note(number)` | The whole note |
| `list(type, topic?, status?)` | All open to-dos, ideas, someday items and so on, capped |
| `history(thing)` | Where something has been; readings over time |

Every tool runs on the phone, leaves out Private notes by construction, blanks long numbers, and returns short numbers in place of database ids. What any tool returned is listed under "Why this answer?".

### 5.3 Tools that change things

`add_note`, `mark_done`, `set_reminder`, `refile`, `correct`, `make_private`.

- Only for something you asked for in this exchange.
- Not offered at all once an exchange has read shared or web text, so such text cannot plant or alter a note.
- Shown as a line with **Undo**. Making something not Private, and deleting, are not tools at all.
- Each change is written down (the existing `revision` table) and pins the item.

A note's text is data. Shared text can contain sentences that look like instructions; the assistant is told to ignore them, it has no tool that sends anything anywhere, and the worst it can do is a change you can undo.

### 5.4 The answer

The reply has a fixed shape: a few sentences, plus the numbers of the notes used and exact words from each. Before showing it, code checks that:

- every quote is really in the note it names;
- every number, name and content word in the sentence appears in a cited note or the question, apart from a tested list of ordinary words and word endings (as D89 requires);
- an answer that claims something cites at least one note.

The third check will sometimes reject a good summary that uses a word your notes do not. Loosening it would be your decision, made from measured rejections.

A failure shows the phone's own result and records why. The dates and quotes on screen come from the phone, never from the reply. These checks do not prove a summary is right; the quotes underneath are there so you can see.

### 5.5 Model settings

`claude-haiku-5-5`, effort medium for the assistant (Anthropic's guide says that at low this model is more likely to skip a search or stop early; low is compared on the scorecard) and low for the filer, tool choice automatic, strict tool shapes. Thinking is on by default and its blocks are passed back unchanged within an exchange. A refusal or a cut-off reply counts as a failure and falls back to the phone (this model has no server-side fallback). The instructions and tool list stay identical within an exchange. "Why this answer?" is built from the phone's own record of the exchange, never by asking the model to explain itself. Request shapes are confirmed against the live documentation when built.

## 6. What leaves the phone

| Sent | When |
| --- | --- |
| The note's words, your word list, up to ten related items | Filing a note |
| Recent notes (about 30 days) and open items | Asking something the phone cannot answer (decision 1) |
| Your question, then whatever the assistant's searches return | Asking something the phone cannot answer |
| Dates of notes and today's date (decision 3) | With the above |

**Never sent:** audio, pictures, words read from pictures, location, anything Private, numbers of six or more digits, the database itself.

**The last-door guard has to change.** Today the app refuses any request body that looks like it holds a long number. A date such as 2026-12-23, or a list of note numbers, trips that rule, so the assistant would be refused. The guard will check each piece of text taken from your notes and question, not the whole request, with a test that a long number inside a tool result is still refused.

Anthropic deletes API inputs and outputs within 30 days by default and does not train on them without permission; flagged content can be kept up to 2 years (their published policy, read 2026-12-23).

The honest difference from the earlier design: a question can now send more than eight notes, because the assistant chooses what to look up. "What leaves my phone" shows the count per request.

## 7. Cost

Estimates, not measured. Haiku 5.5: $0.10 in and $0.50 out per million tokens.

| | Each | 30 notes and 10 questions a day |
| --- | --- | --- |
| Filing a note | about $0.0005 | about $0.45 a month |
| A question, a few turns | about $0.002 to $0.02 | about $0.60 to $6 a month at the worst |
| Filing 500 earlier notes, once | | about $0.25 |

The top of the question range is a long search with thinking, every time; typical use should be near the bottom. Spend is counted from the token figures in every reply, failed ones too. The app keeps its own monthly limit ($2 to start) and stops asking the model when it is reached. Sonnet 5.6 costs about twenty times more; it is run once on the test questions to see whether it is worth it.

## 8. How it is built

### 8.1 Kept as it is

Capture, recording, transcription, pictures, the word list, the Private check, number blanking, phone search (cards 28 to 31), the answer trace, the key store.

### 8.2 New or changed

| Piece | Where |
| --- | --- |
| Model client: messages, tools, errors, retries, token counts. Today's stub waits 15 seconds, discards error details and caps replies at 200 to 300 tokens | `model/hosted/anthropic/` |
| Outbound guard and register: per-field number check; new wording for what is sent (today it says "up to three matching notes"), explanation cards and PRIVACY.md, for your approval | `model/hosted/`, `domain/` |
| Spoken questions on the Ask screen, using the existing recorder and transcriber | `ui/`, `speech/` |
| "What Stash changed" list with Undo | `ui/` |
| Spend guard and monthly limit | new, pure Kotlin |
| Filer: request builder, reply checks | `model/hosted/`, plugs into the existing extraction pipeline |
| Assistant loop and tools | `ask/`, plugs into the existing `AskLoop` seam |
| Database version 6: new types, topic, other words, links, reminder time | `data/`, with a migration test |
| Lists screen: to do, reminders, ideas, musings, someday | `ui/` |
| Timed reminders | Today's alarms are inexact and can be late. Exact ones need a permission you grant in Android settings (the automatic kind is limited by Google Play to alarm and calendar apps). Tried on your phone early, since Samsung may still delay them |
| Backup and restore | card 10, brought forward |

The loop, tools and checks are plain Kotlin with no Android imports, so they are tested on the PC with recorded replies and no network.

### 8.3 Testing

- The invented-note scorecard gains a "loose words" group, multi-note questions, action requests and hostile note text. The bars for confidently wrong, invented and Private-sent stay at zero.
- A developer command records real model replies for the invented notes only; ordinary tests replay them.
- Compare four ways of answering on the same questions: phone only; search only; recent notes plus search; and the whole non-private collection in one request. The last is the measure of what searching misses.
- Your real notes are never read by developers or used in tests. Your own judgement in use ("That's not it") is the outside check.

### 8.4 Order of work

Each step ends with something you can use.

| Step | You get | Needs the key |
| --- | --- | --- |
| 0. Safety | A copy of your notes on the PC now; then backup and restore you can run; a try-out of exact reminders on your phone | No |
| 1. Ask | Type or speak a question; the assistant answers over the notes already there, reading only | Yes |
| 2. File | New notes sorted into types and topics; lists; "What Stash changed"; ten earlier notes to judge, then the rest | Yes |
| 3. Act | "Mark it done", corrections, reminders at a time | Yes |
| 4. Less friction | One button for notes and questions (when unsure, it is saved as a note); spoken replies; side key or widget, if the phone allows | Partly |
| 5. Later | Meaning search on the phone, app lock, encryption, digest of the week | No |

## 9. Without a key or a network

Capture, recordings, to-dos, approximate reminders, lists from phone rules, coded answers and word search all work. The screen says when something is waiting for the model. Private notes always live in this mode.

## 10. Risks

| Risk | What limits it |
| --- | --- |
| The assistant misses a note because its search words differ | Several wordings per call; "other words" stored at filing; the whole-collection comparison in testing |
| A confident wrong summary | Quote and number checks; quotes always shown |
| Wrong action | Only on request, shown, undoable, no delete |
| Cost runs away | Turn, call and time limits; monthly limit |
| Misheard words | Word list sent with requests; recording kept; fix on the note |
| Phone rules and the model disagree, items flicker | One current result per note; anything you touched is fixed |
| A migration harms real notes | Safety copy, migration test, install over the top |

## 11. Considered and not proposed

- **Agent hosted by Anthropic (Managed Agents):** keeps session history on their side and needs the notes there.
- **A model on the phone:** too large and weak for mid-range phones (D81).
- **Sending all notes with every question:** best at finding and cheap at your size. After filing, each non-private note has been sent once anyway, so the extra exposure is repetition. The real limits come with growth: Haiku's price rises fivefold above 100,000 tokens per request. It is the test yardstick and could be chosen for now.
- **Selling it:** needing your own API key will put off ordinary buyers. To be solved before any sale, not now.
- **One request with eight notes (card 40):** less is sent, but it cannot look again when the first search misses.

## 12. What the owner decided (2026-12-23)

| # | Question | Decided |
| --- | --- | --- |
| 1 | What a question may send | The last 30 days and open items, plus whatever the assistant searches for (D95) |
| 2 | Related items with a filed note | Up to ten (D96) |
| 3 | Dates | Sent (D97) |
| 4 | Health and money | Sent like any other note. Only Private is held back. A much stricter audit of storage and sharing comes before anyone else uses the app (D98) |
| 5 | Changes by the model | Done, listed, with Undo; removing a reminder asks first (D99) |
| 6 | Model and limit | Haiku 5.5, $2 a month (D100) |

So there is **no held-back-topic switch and no topic guess before sending**. Where sections above speak of held-back notes, D98 overrides them.

## 13. What happens to the old cards

Cards 04, 39 and 40 are replaced by steps 1 and 2. Card 32 is widened (musing, reminder time, links) and is step 2's migration. Cards 34 and 35 are absorbed into steps 2 and 3. Card 33 (better phone rules), 36 to 38 (meaning search) and 41 are put off to step 5. Card 10 moves to step 0. Nothing already built is thrown away.

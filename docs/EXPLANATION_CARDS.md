# Explanation cards, and the "What leaves my phone" screen

Revision 3, 2026-11-11. The wording the app shows wherever the user makes a choice. The design goal, in the owner's words: people are more comfortable when each change shows what it benefits and what it costs.

Built by [card 23](cards/23-explanation-cards.md). The facts behind the wording are in [PRIVACY.md](PRIVACY.md) and [PROVIDERS.md](PROVIDERS.md); if either changes, this page changes with it.

## The shape of a card

Every card has the same five lines, in the same order, so that they can be compared at a glance. A line that does not apply says "Nothing", not blank.

| Line | Answers |
| --- | --- |
| **Title and switch** | What is this, and is it on? |
| **What you get** | One sentence on the benefit |
| **What it sends** | Exactly what leaves the phone, and to whom. "Nothing leaves your phone" when true |
| **If it's off** | What stops working, and what still works |
| **What it costs** | Money, battery, a permission, storage. "Nothing" when true |

Rules for the wording: no "may", "might" or "we" where a plain fact will do; name the company; name the permission as Android names it; never say "secure" or "anonymous". Where a number is an estimate, say "about".

Text in `<angle brackets>` is filled in live.

## The cards

### Voice notes

- **What you get:** Speak a note instead of typing it, from the lock screen too.
- **What it sends:** Nothing leaves your phone. *(When "Keep the recording" is off or has no speech model:)* Your voice is turned into words by the phone's own speech recogniser and the sound is not kept. *(When it is on:)* Your voice is recorded and turned into words by Stash itself, on the phone; see "Keep the recording". *(Shown only until the aeroplane-mode test in the experiment log is recorded as passed: "We have not yet confirmed this on your phone model.")*
- **If it's off:** You can still type notes.
- **What it costs:** The Microphone permission. The microphone is used only while the "Listening" or "Recording" screen is showing.

### Keep the recording *(added 2026-11-12, D77, D82; built by cards 26g and 26k)*

Switch: **Keep a recording of each voice note.** On unless you turn it off; it takes effect once the speech model has been added.

- **What you get:** Every voice note keeps its sound. If a word was written down wrong, you can listen, fix it, and have the note written out again. A long note with pauses is written out whole.
- **What it sends:** Nothing leaves your phone. Recordings are kept inside Stash, encrypted, where no other app can open them. They are never sent to a model and never appear in notifications. Stash's own speech model writes them out on the phone.
- **If it's off:** Voice notes still work. The phone writes down your words as you speak and no sound is kept. You can't listen again or have a note written out again.
- **What it costs:** About <size per minute, measured: 170 KB> of storage a minute of speech, kept until you delete the note or the recording; so far <count> recordings, <size>. The speech model, <model size> on the phone. You do not see your words while you speak; they appear a moment after the note is saved. Whoever is nearby hears a recording if you play it aloud.

Variants, shown only when they are true:

> *(no speech model on the phone)* **On, but no speech model is added.** Voice notes are written down by the phone as you speak and nothing is recorded. · **Add the speech model**

> *(only if the lock-screen check failed, card 26a)* Added to "What it costs": **From a locked phone, a note is written down by the phone as you speak and is not recorded.** Unlock first to keep a recording.

> *(added by card 26k, for the owner to review: the same case when "When the phone is locked" is "Ask me to unlock first")* Added to "What it costs": **From a locked phone, Stash asks you to unlock first to keep a recording.** A quick note instead is written down by the phone and not recorded.

> *(state line, card 26k)* **On · 214 recordings, 34 MB · Moonshine base**; with none yet, **On · no recordings yet · Moonshine base** (added by card 26k, for the owner to review); **Off**.

> *(only if recordings are not written out with the screen off, card 26f)* Added to "What it costs": **A note recorded while the phone is locked is sometimes not written out until you next open Stash or charge the phone.** It is saved and can be played meanwhile.

When he removes recordings:

> **Remove this recording? The words stay. It can't be brought back.** · **Remove** · **Keep**

> **Delete <N> recordings (<size>)? The words of those notes stay. The recordings can't be brought back.** · **Delete <N> recordings** · **Cancel**

### Download the speech model *(not built; only if card 26l is ever scheduled)*

- **What you get:** Stash can keep a recording of each voice note and write it out itself.
- **What it sends:** Nothing about you or your notes. It fetches one file of about <size> from **<host>**, which will see your internet address and that a copy of Stash asked for it.
- **If you don't:** Voice notes are written down by the phone as you speak and no recording is kept.
- **What it costs:** About <size> of download, once, and <size> of storage.

### A model to answer your questions

*Rewritten 2026-12-23 (card 42). Sorting notes has its own card, below (card 49).*

- **What you get:** When the phone cannot answer a question by itself, a model reads your notes and answers in a few sentences, with your own words and their dates underneath. It only reads: it cannot change a note.
- **What it sends:** For each question the phone cannot answer: the question, today's date, your notes of the last 30 days, your open to-dos, and any older notes the model searches for, each with its date. They go to **<provider>**, under that company's terms (<link>). It deletes them within 30 days, or keeps them for up to 2 years if it flags them as breaking its rules. Notes about health and money are sent like any other unless you mark them Private. Numbers of six or more digits are taken out first. Never your voice, your location, pictures or the words in them, or anything marked Private.
- **If it's off:** Nothing is sent. The phone still answers what it can by itself, such as where you put something or what is on your list. For other questions it shows the notes that match.
- **What it costs:** You pay <provider> with your own API key; your chat subscription does not cover this. Stash stops asking the model for the rest of the month once questions and note sorting together have cost $2.

Under it, when a provider is being chosen:

> **<Provider name>**: <model>. About <price> per 1,000 notes. Says it <does not train / may train> on what you send and keeps it for <period>. <One-line caveat, e.g. "On the free plan Google may use what you send to improve its products.">  Checked <date>.

### Let the model sort new notes *(card 49, for the owner to review)*

Its own switch, off until turned on. It needs the switch above and a key.

- **What you get:** Each new note is sorted into to-dos, reminders, ideas, musings and more, with a topic, and with extra words so that loose questions find it. A note that finishes or corrects an older one is linked to it.
- **What it sends:** The words of each new note, the day you made it, your word list, and up to ten of your earlier notes that look related (your words and their dates). An earlier note goes the same way only when you ask for earlier notes to be sorted, with up to three notes from the three hours before it. Never a Private note, never audio, pictures or your location. Numbers of six or more digits are blanked first. They go to **<provider>**, under that company's terms (<link>). It deletes them within 30 days, or keeps them for up to 2 years if it flags them as breaking its rules.
- **If it's off:** Notes are still saved and sorted by the phone. Nothing is sent when you add a note.
- **What it costs:** About a fifteenth of a cent a note, from your own key. It shares the $2 monthly limit with questions.

State line, one of: **Off.** · **On. 14 notes sorted this month.** · **On, but the model switch is off, so nothing is sent.** · **On, but there is no key, so nothing is sent.** · **This month's limit is reached. New notes are sorted by the phone until next month.**

Waiting line on the Ask and Notes screens, only when some note is waiting: **3 notes are waiting for the model (no network).** · **(this month's limit is reached).** · **(the key was refused).** · **(it will try again).** One note: **1 note is waiting…**

#### Sort earlier notes *(card 50, for the owner to review)*

Under the switch above, only while it is on with the model switch on and a key saved. Numbers are examples.

- Before the first tap: "Your earlier notes were sorted by the phone. The model can sort them again. Start with the newest few and see what you think. This sends those 12 notes." (one: "This sends that 1 note.") · **Sort 12 notes**
- Nothing to sort: "There are no earlier notes to sort."
- The first batch, each note: "The phone had: …" · "The model has: …" · **Put it back**, then "Put back." A note changed since: "You have changed this one, so it stays as it is." Kinds are named: where it is, loan, to-do, measurement, happened, fact, idea, musing, opinion, someday, other; a place shows as ", at <place>".
- The offer: "480 more notes can be sorted. About $0.25. You have about $1.60 left this month." · "Left out: 12 Private notes, and 30 notes you have changed, which stay as they are." (or either count alone) · **Sort the rest** / **Not now** · "Earlier notes are sorted oldest first. A note made within three hours of another can take its place from it, as new notes do. Sorting them does not tick off or correct other notes."
- Over the limit: "This is more than is left this month. Sorting will stop at the limit; you can carry on next month."
- Running: "Sorted 120 of 480." · "Sorted 120 of 480. Waiting (no network)." (or card 49's other three reasons) · **Stop**
- Done or stopped: "Done. 480 notes sorted for about $0.22. 3 put back." · "Stopped. 120 notes sorted for about $0.06."
- Phone numbers: "Some notes are Private only because they hold a phone number. Review them"
- Sort again: "The way notes are sorted has changed. 118 notes the model sorted before can be sorted again. About $0.08. You have about $1.60 left this month." · "Left out: 6 notes you have changed, which stay as they are." · **Sort again** / **Not now** · "Sorted again 40 of 118." · "Done. 118 notes sorted again for about $0.08." · "Stopped. 40 notes sorted again for about $0.03."

### A model on this phone *(shown only if card 12's spike passed and the phone supports it)*

- **What you get:** Better sorting than the built-in rules, with nothing sent anywhere.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** The built-in rules, or the hosted model if you have turned that on.
- **What it costs:** A one-time download by Android of about <size>. It works only while Stash is open on screen, so a note is sorted a moment after you save it or next time you open the app.

### Private notes

Shown beside the Private toggle on a note, and in Settings.

- **What you get:** A note, picture or scan marked Private is never sent anywhere, needs your fingerprint again to open even when the app is already unlocked, and is left out of reminders, suggestions, search previews and diagnostic reports.
- **What it sends:** Nothing, ever.
- **If it's off for a note:** The note is treated like any other.
- **What it costs:** A private to-do will **not** remind you; you will see it only when you open your private notes. A private note is sorted by the built-in rules only. Say "private note" before speaking to mark one as you make it.

When the app suggests it:

> **This looks like a <health / money> note. Keep it private?** Private notes are never sent and need your fingerprint to open. · **Make private** · **No**

When the app turned it on by default:

> **Marked private because it looks like a <password or code / long number that is not a phone number / boarding pass / ticket>.** · **Keep private** · **It isn't**

Once, for notes marked private before card 31 only because they hold a phone number (a tick per note, none ticked to start):

> **These <N> notes were marked private because they hold a long number. They look like phone numbers. Make them ordinary notes?** An ordinary note shows in answers, and may be sent to a hosted model if you switch one on. Nothing changes unless you tick a note. If you made one private yourself, leave it unticked. · **Make the ticked notes ordinary** · **Keep them all private** · **Not now**

### Where you were

- **What you get:** Each note remembers where you made it, so the app can answer "what was that bottle at Total Wine?", build your outings from your notes, and show your shopping list when you are at the shop.
*Card 54a, 2026-12-23, owner review needed:* before Android's dialog the app shows this card with one sentence above it: "To remember where you made a note, Stash asks for your exact position while you are using it. It stays with your notes, on this phone and in backups you make."

- **What it sends:** Nothing leaves your phone. Positions are stored with your notes and in backups you make, and never go to a model.
- **If it's off:** Notes have no place unless you say one ("at Costco"). Outings are pieced together from the place names you speak.
- **What it costs:** The Location permission "while using the app", set to Precise. When you make a note, Stash asks the phone where it is, for up to ten seconds; saving does not wait, and it does not follow you. A position more than two minutes from the note is not kept, so some notes have none. A rough one is kept too; with Approximate every position is rough.

### Reminders

- **What you get:** "You have 3 things you wanted to do", once on a day when there is something to say.
- **What it sends:** Nothing leaves your phone. On the lock screen a reminder shows a count, not your words.
- **If it's off:** Your list is still there when you open the app or ask "what should I handle?".
- **What it costs:** The Notifications permission. Never more than two scheduled reminders a day, none at night, and it backs off if you ignore it.

### Pictures

- **What you get:** A photo or screenshot kept with a note. The app reads any printed words in it so you can find it by them later.
- **What it sends:** Nothing leaves your phone. Pictures are kept inside Stash, not in your gallery, so your photo backup does not pick them up. They never appear in notifications.
- **If it's off:** Notes are words only.
- **What it costs:** About 250 KB of storage a picture. The Camera permission if you take pictures inside Stash; none if you share them in from another app. A picture you share in from your gallery is still in your gallery too.

### The camera in Stash *(from card 16k; added here by card 23, 2026-11-24)*

- **What you get:** Take a photo straight into a note. It never goes into your gallery.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** Share pictures in from another app, or pick them from your gallery.
- **What it costs:** The Camera permission. The camera is used only while the camera screen is showing.

### Read the words in pictures *(from card 16k; added here by card 23, 2026-11-24)*

- **What you get:** Find a picture later by the words printed on it, such as a label or a headline.
- **What it sends:** Your pictures and their words are not sent. The reader is made by Google and sends Google figures about how it is used and how it performs. Stash cannot switch that part off while this is on.
- **If it's off:** Pictures are found by what you said, the place and the date.
- **What it costs:** About 4 MB of the app's size. Nothing in money.

### Add a note from the lock screen *(added by card 23, 2026-11-24, for the owner to review: this switch had no card)*

- **What you get:** A notification with an "Add a note" button stays in place, so you can start a note from the lock screen.
- **What it sends:** Nothing leaves your phone. The notification shows no words from your notes.
- **If it's off:** You can still use the Quick Settings tile and the button in the app.
- **What it costs:** The Notifications permission. The notification stays in your notification list while this is on.

### Offer my latest screenshot

- **What you get:** When you start a note just after taking a screenshot, Stash offers to include it.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** Share the screenshot to Stash yourself (two taps).
- **What it costs:** Permission to see **all** your photos and videos. Stash looks only at the newest few minutes, only while it is open.

### Send the words in a picture to the model

- **What you get:** The model can use a label's printed text ("Valpolicella Classico, Allegrini, 2022") to sort the note, without you reading it out.
- **What it sends:** The **text** the phone read from the picture, with the note, to <provider>. Not the picture. Never for Private notes.
- **If it's off:** The printed text is still searchable on your phone. The note is sorted from what you said.
- **What it costs:** A screenshot's text can include other people's names and words. Nothing extra in money.

### Send a picture to the model *(asked per picture; never a switch)*

> **Send this picture to <provider> to describe it?** The phone could not read it well. The picture itself will be sent, under <provider>'s terms, and kept by them for up to <period>. Do not send pictures of other people, documents, or anything intimate: providers' rules often forbid sexual content, and sending it can get an account closed. · **Send this one** · **No**

Never offered for a Private note or picture.

### Scanning codes

- **What you get:** Scan a barcode or QR code into a note. Scan it again later and Stash tells you when and where you noted it.
- **What it sends:** Nothing leaves your phone. A link in a code is shown as text and is never opened unless you tap it. Wi-Fi and payment codes are stored as text and never acted on.
- **If it's off:** No scanning.
- **What it costs:** The Camera permission. Boarding passes, tickets and loyalty cards hold your name and numbers, so Stash marks them Private unless you say otherwise.

### Look up products by barcode

- **What you get:** A product's name filled in from its barcode.
- **What it sends:** The barcode number to **<lookup service>**, which will see it together with your internet address. That tells them what you were looking at.
- **If it's off:** The number is stored and you name the product yourself. This is usually enough.
- **What it costs:** Nothing in money. Off unless you turn it on; asks the first time.

### Outings

- **What you get:** An answer to "when did I last go out?" and a record of where you stopped and what you noted there, built from your notes.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** Your notes are unchanged; they are just not grouped into outings.
- **What it costs:** Nothing extra. It only knows about outings on which you made a note, unless you turn on one of the two below.

### Notice when I leave: my car's Bluetooth

- **What you get:** An outing starts when your phone connects to your car, and your leaving list ("wallet, keys, glasses") appears then. It also records which car.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** Say or tap "Start a trip" to get your leaving list.
- **What it costs:** The Nearby devices permission. For this to work reliably, Stash's battery setting must be "Unrestricted".

### Notice when I leave: home Wi-Fi

- **What you get:** Outings are recorded even when you make no note and take no car.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** Outings come from your notes and your car.
- **What it costs:** The Location permission (Android requires it to tell one Wi-Fi network from another). It notices after you have left, so it is too late for the leaving list.

### Tell me when I arrive

- **What you get:** "A reminder for where you are" when you reach a shop you have a list for.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** The list shows when you open Stash at the shop.
- **What it costs:** The Location permission "all the time". A little battery. It can be a few minutes late.

### Watches

- **What you get:** Stash checks the web for you on a schedule ("is Saves the Day playing near Phoenix?") and tells you only when the answer is yes.
- **What it sends:** For each watch, the exact words shown on that watch, to the service named on it, as often as it says. Whoever receives it learns that someone at your internet address is interested in that, in that place.
- **If it's off:** No watch runs. Notes that ask for one wait as suggestions.
- **What it costs:** About <cents> cents a check with the model's web search; nothing with the events listing. At most 20 checks a month. Each watch stops after a year unless you renew it.

### Read answers aloud

- **What you get:** Answers spoken, for when you are driving.
- **What it sends:** Nothing leaves your phone.
- **If it's off:** Answers are shown.
- **What it costs:** Whoever is nearby hears the answer. Private notes are never spoken.

### Backups

- **What you get:** If the phone is lost, your notes are not.
- **What it sends:** One encrypted file to the folder you choose. Stash itself sends nothing; your cloud drive or sync app moves the file. Whoever stores it sees its size and date and nothing else.
- **If it's off:** Lose the phone or uninstall the app and the notes are gone.
- **What it costs:** You must keep the recovery code. Without it nobody can open the backup, including you.

### Diagnostic report *(product stage)*

- **What you get:** A file you can send to support when something goes wrong.
- **What it sends:** Nothing by itself. It makes a file and shows it to you; you choose where it goes. It holds settings, counts, timings and error codes, with every word from your notes replaced by a label like "Item 2". No pictures. No recordings. Nothing private.
- **If you don't:** Support can only guess.
- **What it costs:** A report is about you even without your words. Send it only to someone you would tell that you use the app.

## The "What leaves my phone" screen

Settings → **What leaves my phone**. Drawn from one register in the code (card 13): a kind of request that is not in the register cannot be made, so the list cannot fall behind the app.

At the top, one of:

> **Nothing leaves your phone.** Every option that sends anything is off.

> **<N> things can leave your phone.** They are listed first.

Then every kind of outbound request the app is able to make, on or off, each as one row that opens its explanation card:

| Row | Goes to | Sent | State (examples) |
| --- | --- | --- | --- |
| Sorting a note | <provider> | the words of each new note, the day you made it, your word list, and up to ten related earlier notes; an earlier note only when you ask, with up to three from the three hours before it (the card's "What it sends") | **On** · 212 this month · last today 9:14 |
| Answering a question | <provider> | your question, today's date, your notes of the last 30 days, your open to-dos, and older notes the model searches for, with their dates | **On** · 6 this month |
| Words read from a picture | <provider> | printed text from a picture, with its note | **Off** |
| A picture | <provider> | one picture, each time you agree | **Never without asking** · 0 so far |
| Watch: Saves the Day | Ticketmaster | "Saves the Day", "Phoenix, AZ" | **On** · monthly · last 3 Nov |
| Product lookup | <lookup service> | a barcode number | **Off** |
| Backups | a folder you chose | one encrypted file (moved by your drive app, not by Stash); it holds your recordings too unless you leave them out | **On** · last Sunday |

There is **no row for recordings or for writing them out**: neither sends anything (cards 26a to 26k add no outbound kind). A row "Speech model download" would exist only if card 26l were built.

Under the table, always:

> **Never sent, whatever is switched on:** your voice and any recording of it · your location · the time of day of a note · anything marked Private · pictures (unless you agree to one) · usage statistics or crash reports (there are none).
>
> **Sent with any request and not in Stash's control:** the receiving company sees your internet address and the moment the request arrives, and knows which key (so which account) it came from.
>
> **Stash has no server.** There is no Stash account and nobody at Stash to send anything to.

A button: **Turn everything off.** Sets every sending capability off in one tap; the app keeps working at the "phone only" level.

## How to keep this page honest

- A unit test (card 23) fails if a capability exists without a card, or an outbound kind without a row.
- The provider line's facts (training, retention, price) come from one table in the code with a "checked on" date; a date older than a year shows "Check <provider>'s current terms" beside it.
- When the experiment log contradicts a sentence here (for example, speech turns out to need the network), the sentence is changed in the same commit as the log entry.

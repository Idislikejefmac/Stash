# 43 · Spoken questions go to the assistant

**Status: built and installed 2026-12-23; not yet tried on the phone.** Decision D102. Follows [42](42-assistant-ask.md). No database change.

## What changed
- A spoken question takes the same path as a typed one: the phone's own answer first, then the model when it may be used, then search. The `useModel` / `spoken` switch is gone.
- The screen now says why whenever the model was not asked, including when the phone answered from its own records (card 42 said nothing then).
- Wording about what is sent now says spoken questions are sent as heard.

## New or changed wording (OWNER REVIEW)
- Under an answer: "The model was not asked: the phone answered this from your records."
- Model card, "sends": adds "A spoken question is sent as the phone heard it, before you have seen it."
- "What leaves my phone" and the register: "your question (typed, or spoken as the phone heard it), ..."
- Settings, beside the key: "... a question the phone cannot answer, typed or spoken, goes to a model ..."
- `docs/PRIVACY.md` "What does leave": adds that a misheard Private name may not be recognised (Private notes are still never sent).

## Not checked
A spoken question on the phone, and Cancel while one is being sent.

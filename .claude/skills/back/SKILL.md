---
name: back
description: Stash restart after a clear. The owner types /back, optionally with a first instruction, instead of pasting the restart text.
disable-model-invocation: true
---

(a) You have just been cleared or started. You are the development session for Stash. Check your working folder and
branch (git rev-parse --abbrev-ref HEAD). Your folder is C:\jeffsource\PersonalAssistant. If the folder is not yours,
say so in one line and stop.

(b) What the owner typed after /back, all of it their first instruction: $ARGUMENTS
(If you were sent here by the /back skill in the user folder, use the text at the end of that skill instead.)

(c) Read your restart note first if it exists: C:\jeffsource\PersonalAssistant\LANE_TASKS\restart-stash.txt. It is your
own newest instruction and wins over the steps below where they differ. If it is missing, or older than the newest
handoff it names, carry on and say so in your first reply.

(d) CLAUDE.md and docs\HANDOFF.md are already loaded. Read docs\LANE_RULES.md and do the restart steps in its section 1.

(e) Then act on the first instruction, if there is one; otherwise on the handoff's next action.

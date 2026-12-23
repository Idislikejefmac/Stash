"""Print the size of this project's newest session history, in thousands of tokens. Reads usage numbers only."""
import glob
import json
import os

folder = os.path.join(os.path.expanduser("~"), ".claude", "projects", "C--jeffsource-PersonalAssistant")
latest = max(glob.glob(os.path.join(folder, "*.jsonl")), key=os.path.getmtime)
usage = None
with open(latest, encoding="utf-8", errors="replace") as lines:
    for line in lines:
        try:
            found = (json.loads(line).get("message") or {}).get("usage")
            if found and found.get("cache_read_input_tokens", 0) + found.get("input_tokens", 0) > 0:
                usage = found
        except Exception:
            pass
if usage is None:
    print("unknown: no usage figures found; run /context")
else:
    total = sum(usage.get(k, 0) for k in ("input_tokens", "cache_read_input_tokens", "cache_creation_input_tokens"))
    print(f"{round(total / 1000)}k")

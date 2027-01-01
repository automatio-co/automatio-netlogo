"""Reads what the stand-in got and the table of BehaviorSpace."""
import json
import sys

rows = [json.loads(line) for line in open("sent.jsonl", encoding="utf-8")]
goals = [row["goal"].split("\n")[0] for row in rows]
table = [line for line in open("table.csv", encoding="utf-8").read().splitlines() if line.startswith('"') and line.split(",")[0].strip('"').isdigit()]
checks = {
    "the question came whole": rows[0]["goal"].startswith('Where is "coffee" in K\u00f6ln?\n\nAnswer in the language'),
    "the columns too": '["river", "length in km"]' in next(row["goal"] for row in rows if "length in km" in row["goal"]),
    "a known question is not sent again": goals.count('Where is "coffee" in K\u00f6ln?') == 1 and goals.count("Rivers") == 6,
    "no question beyond the limit": "OVER" not in goals,
    "every question has a number of its own": len({row["idempotencyKey"] for row in rows}) == len(rows),
    "40 runs in BehaviorSpace, 4 at a time, have the answer": len(table) == 40 and len({line.split(",")[-1] for line in table}) == 1,
    "and asked once": goals.count("PARALLEL") == 1,
}
for name, good in checks.items():
    print("ok   " if good else "FAIL ", name)
print(goals)
sys.exit(not all(checks.values()))

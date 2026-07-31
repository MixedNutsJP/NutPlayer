"""Print the review summary for a plan, hiding the purely mechanical rows.

    python tools/review_plan.py            # all but category G
    python tools/review_plan.py G          # only the given categories
"""
import csv
import sys
from pathlib import Path

wanted = set(sys.argv[1].split(",")) if len(sys.argv) > 1 else None
path = sorted((Path(__file__).resolve().parent.parent / "fixes")
              .glob("plan_*_summary.csv"))[-1]
rows = list(csv.DictReader(path.open(encoding="utf-8-sig")))
shown = [r for r in rows if (r["category"] in wanted) if wanted] if wanted else \
        [r for r in rows if r["category"] != "G"]

print(f"{path.name}: {len(rows)} 行中 {len(shown)} 行を表示\n")
for r in shown:
    print(f"[{r['category']:4}] x{r['count']:<4} {r['field']}")
    print(f"        {r['current']!r}")
    print(f"     -> {r['proposed']!r}")
    print(f"        {r['reason']}  |  {r['example_file']}")
if not wanted:
    n = sum(1 for r in rows if r["category"] == "G")
    print(f"\n(カテゴリ G の機械的な形式正規化 {n} 種類は非表示)")

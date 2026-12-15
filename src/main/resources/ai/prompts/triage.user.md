{{count}} test(s) failed in environment "{{environment}}". Failures with the same signature are grouped.
The heuristic pre-classification is a hint, not a fact.

{{failures}}

Write:
1. "## Summary": 2-4 sentences on what is going on overall and what to look at first.
2. "## Failures": one "### <test name>" section per group with **Category**, **Likely root cause**, **Evidence** (quote the decisive line or status), and **Suggested fix** (concrete: code change, data change, or ticket for the API team).
3. "## Next steps": a short prioritised checklist.

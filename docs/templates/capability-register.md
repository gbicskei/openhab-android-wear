---
type: register
status: draft                        # trial practice (model A): capability register
checked_against: "{{repo}}@{{commit}} ({{YYYY-MM-DD}})"   # oldest row stamp, or per row below
---

# Capability register (trial, model A)

The only place a capability's status lives. Every other page links to a row by ID and never
copies the status. Only code evidence moves a row (an independent reading at a merged
commit); a ticket, a fix report or a sign-off does not. Cite this register only for what a
row holds.

**Status:** `LIVE` wired end to end, code-checked · `LIMITED` works, narrower than a reader
would assume (state the limit) · `PROTOTYPE` code exists, not reachable (not persisted, no
UI) · `AT-RISK` claimed somewhere and observed defective (highest priority) · `GAP` specified,
not built · `EXCLUDED` a permanent boundary. **Commitment:** `none` · `by-evaluation` ·
`implementation-project`. **Target:** a date or `unscheduled`.

| ID | Capability | Status | Limit / note | Commitment | Target | Checked against | Gap page |
|---|---|---|---|---|---|---|---|
| {{ID_PREFIX}}-{{AREA}}-01 | {{title}} | {{status}} | {{limit}} | none | unscheduled | `{{repo}}@{{commit}}` ({{YYYY-MM-DD}}) | [gap](../gaps/{{file}}.md) |

Check that this table renders (a table that shows as loose text is not an authority).

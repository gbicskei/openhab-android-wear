---
type: test
id: "T-{{AREA}}-{{nn}}"
covers: ["{{ID_PREFIX}}-{{AREA}}-{{nn}}"]  # capability IDs; every test names its spec
status: draft                        # draft until a person reviewed it (generated output is a candidate)
checked_against: "{{repo}}@{{commit}} ({{YYYY-MM-DD}})"
depends_on:
  - "wiki/spec/{{area}}.md"
---

# T-{{AREA}}-{{nn}}: {{scenario title}}

> Capability status: {{LIVE / not working yet: say so, so nobody hands this to an evaluator by accident}}.
> Test data: fictional only.

**Platform:** {{browser / device / API}} · **Preconditions:** {{setup, fictional data set}}

| # | Step | Expected result |
|---|---|---|
| 1 | {{action, with the exact UI label or call}} | {{observable result}} |

**Covers the seam:** {{which hand-off between components this exercises}}
**Reviewed:** {{by whom (role), date, effort}} · update expected results in the same change as a fix.

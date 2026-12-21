---
type: inconsistency
id: "INC-{{nn}}"                       # never reused
status: REPORTED                     # same vocabulary as gaps
checked_against: "{{repo}}@{{commit}} ({{YYYY-MM-DD}})"
depends_on:
  - "{{repo}}:{{path}}"
jira: []
---

# INC-{{nn}}: {{what disagrees with what}}

A defect that is not a missing capability: wrong data, documentation vs code, one component
vs another.

- **Side A:** {{statement}} ({{location}}, rung {{n}})
- **Side B:** {{statement}} ({{location}}, rung {{n}})
- **Which one the code supports:** {{reading at the commit above, or "not yet read"}}
- **Impact:** {{who or what is affected}}
- **Proposed routing:** {{ticket / doc fix / owner decision}}; the owner decides.

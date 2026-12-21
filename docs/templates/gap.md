---
type: gap
id: "{{ID_PREFIX}}-{{AREA}}-{{nn}}"    # the capability's ID; no separate gap number
area: "{{AREA}}"
status: REPORTED                     # REPORTED | CONFIRMED | ACCEPTED | NOT-A-GAP | WONTFIX | HANDED-OVER | FIX-IN-REVIEW | CLOSED
checked_against: "{{repo}}@{{commit}} ({{YYYY-MM-DD}})"   # empty until read in code; CLOSED = the merge commit
depends_on:
  - "{{repo}}:{{path/to/File.ext}}"
  - "wiki/spec/{{area}}.md"
jira: []                             # e.g. [PROJ-123] once raised
---

# GAP FILE · {{ID_PREFIX}}-{{AREA}}-{{nn}}: {{short symptom}}

The title names the document type, not a status. Developer hand-over: the ticket is a copy of
this page's current requirement; the history stays here.

## Symptom
{{What a user or tester sees. Rung: {{1-4}}; if reported, by whom (role, not name).}}

## Root cause
{{What the code does, read at the commit below; "read, not observed" if not run.}}

## Evidence
- `{{repo}}@{{commit}}:{{path}}#L{{line}}`: {{what it shows}}
- `evidence/{{yyyy-mm-dd}}-{{topic}}/`: {{runtime evidence, if any}}

## Expected behaviour
See [{{ID_PREFIX}}-{{AREA}}-{{nn}}](../spec/{{area}}.md#{{ID_PREFIX}}-{{AREA}}-{{nn}}). {{One-line summary.}}

## Suggested fix
{{Where and how, as a suggestion; the developers decide.}}

## Acceptance criteria
- [ ] {{checkable criterion, including the seam between the two sides, not only each end}}
- [ ] {{test scenario T-{{AREA}}-{{nn}} passes}}

## Validation
<!-- Filled after the fix is merged, by a reader who did not write the code. -->
- {{YYYY-MM-DD}}: read at merge commit `{{repo}}@{{commit}}`; criteria met: {{all / partly: which}}.

## History
- {{YYYY-MM-DD}}: {{status change and why, with the commit}}

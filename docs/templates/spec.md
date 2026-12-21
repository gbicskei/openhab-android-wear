---
type: spec
area: "{{AREA}}"
status: draft                        # draft | stable | deprecated (trial lifecycle field)
checked_against: "{{repo}}@{{commit}} ({{YYYY-MM-DD}})"   # written by Claude: the commit the code was read at
depends_on:                          # code paths read (file-level) and vault pages repeated
  - "{{repo}}:{{path/to/File.ext}}"
  - "wiki/spec/{{other-area}}.md"
jira: []                             # keys of tickets raised from this page
# verified: { by: "human:{{name}}", at: {{YYYY-MM-DD}}, how: "source-check | code@<commit> | runtime" }   # only a person writes this
---

# {{Area name}}: specification

Target state: how this area **should** work, whether or not it is built. Status lives in the
[capability register](../register/capability-register.md) (model A) or in each gap page;
this page never restates it.

## {{ID_PREFIX}}-{{AREA}}-01
**{{Capability title}}**

- **Purpose:** {{why it exists}}
- **Actors and preconditions:** {{who, when}}
- **Behaviour:** {{what it does, step by step}}
- **Business rules and edge cases:** {{rules}}
- **Current state:** see [{{ID_PREFIX}}-{{AREA}}-01 gap](../gaps/{{ID_PREFIX}}-{{AREA}}-01-{{slug}}.md) or the register row.
  Checked against `{{repo}}@{{commit}}` ({{YYYY-MM-DD}}): {{what was checked}}. Rung: {{1-4}}.
- **Open questions:** {{what neither code nor a recorded decision answers}}

## {{ID_PREFIX}}-{{AREA}}-90
**{{Permanent boundary: what the product deliberately does not do}}**

{{Why. 90 to 99 are reserved for boundaries, so this is never read as a missing feature.}}

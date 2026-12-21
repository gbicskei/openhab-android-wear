---
type: handoff
updated: "{{YYYY-MM-DD}}"
stale_after: "{{YYYY-MM-DD}}"          # an outdated handoff is worse than none
---

# Handoff: where we are ({{YYYY-MM-DD}})

Read when resuming, then `index.md`. Rewrite (never append) at the end of every session and
before clearing the context. History goes to `log.md`.

## State
- Tracked commits: {{repo}}@{{commit}} ({{date}}); see `wiki/sources/manifest.md`
- Branches: {{branch}}: head {{commit}}, {{what it holds}}
- Worktrees and local runtime: {{none open / which, and the data state}}

## In progress
1. {{step}}: Done {{date}} ({{commits}}) / In progress {{date}}. **Next:** {{step and how}}

## Open
- **Raised, not assigned:** {{PROJ-123}} ([gap](wiki/gaps/{{file}}.md))
- **Found, not raised:** {{finding}} (waiting for the owner)
- **With the owner:** {{decisions pending}}

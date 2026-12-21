---
type: live-snapshot
system: "{{which environment: shared test server / deployed build / development database}}"
captured: "{{YYYY-MM-DD HH:MM}}"       # read from the system clock, never estimated
access: read-only                    # read-only user / look-only; anything else needs the owner first
compared_with: "{{repo}}@{{commit}}"
---

# Live snapshot {{YYYY-MM-DD}}: {{topic}}

Saved as `evidence/{{yyyy-mm-dd}}-{{topic}}/README.md` (or a dated file in `sources/`) and
never edited after capture. Differences go to `wiki/live-vs-code.md`.

## How it was taken
- Query or screens: {{SELECT / catalog queries, or the screens opened}}
- Side effects: write events before {{n}}, after {{n}}{{; restore and diff if any}}
- Redaction: {{none needed / redacted, verify scan clean}}; no client names, no row-level values

## What it shows
- {{structural fact or observed behaviour}} (rung 1, runtime, {{date}})

## Differs from the code
- {{difference}}: code at `{{repo}}@{{commit}}` says {{x}}; the live system shows {{y}}.

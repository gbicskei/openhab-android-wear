---
type: handoff
title: "H20 Verify remote push registration"
id: H20
status: open
priority: P2
area: watch / notifications
tags: [handoff, investigation]
---
# H20 Verify remote push registration

## Goal
Find out whether FCM config acquisition and token registration work when the watch is away from home (cloud relay only), then make the code and docs match.

## Context
See [Notifications: Token registration](../features/Notifications.md#token-registration) and [MobileAudio Binding: Endpoints used by wearOH](../project/MobileAudio%20Binding.md#endpoints-used-by-wearoh). The watch calls `/mobileaudio/fcm-config` and `/mobileaudio/register` on whichever server `ServerSelector` picks. Away from home that's myopenhab.org. A code comment assumes the cloud forwards `/mobileaudio/*` to the local instance; `binding/README.md` says it isn't proxied. If the README is right, a watch that's first set up away from home never gets push, and the failures are silent.

## Part 1: investigate (no code changes)
1. Read `FcmConfigWorker`, `FcmRegistrationWorker` and the comment mentioning the cloud proxy.
2. With the user's permission and credentials (ask; don't read secret files), test from a shell:
   ```bash
   curl -s -o /dev/null -w "%{http_code}\n" -u '<user>:<pass>' https://myopenhab.org/mobileaudio/fcm-config
   ```
   Also test against the local URL. Never paste credentials into files or reports.
3. Also check whether openHAB Cloud only proxies `/rest`, `/icon`, `/static` and similar prefixes. Check the openHAB Cloud docs or source, and cite the source.
4. Report: proxied yes/no, with evidence.

## Part 2: if not proxied
1. In both workers, when the local server isn't the active one, skip the call with `Result.success()` and log "waiting for home network", instead of failing or retrying against the cloud. Re-attempt happens through `scheduleIfNeeded` (app resume, tile enter).
2. Add a `ConnectivityManager` network callback trigger only if it's cheap. Otherwise leave it out and say so.
3. Show the state somewhere visible: watch Settings → Notifications subtitle "Registers on home network" while the token isn't registered.
4. Fix the misleading code comment.

## Part 2 alternative: if proxied
Fix `binding/README.md` and the two vault notes. No code change.

## Acceptance criteria
- [ ] Investigation result with evidence in the report
- [ ] Code (if changed) doesn't retry-loop against an endpoint that can't work
- [ ] Build and unit tests pass

## Tests
- Unit test of the "should attempt registration" decision (local active / cloud active / binding not installed), if extracted as a function

## Out of scope
- Changes to the binding itself (separate repo)

## Docs to update
- [Notifications: Token registration](../features/Notifications.md#token-registration), [Notifications: Registration fails remotely](../features/Notifications.md#registration-fails-remotely), [MobileAudio Binding: Endpoints used by wearOH](../project/MobileAudio%20Binding.md#endpoints-used-by-wearoh)

---
type: handoff
title: "H35 Translation script and 40 languages"
id: H35
status: in-progress
priority: P2
area: scripts, watch, phone
tags: [handoff, i18n]
---
# H35 Translation script and 40 languages

## Goal
A repeatable script translates the English string resources of the watch and phone apps into 40 languages with the Google Cloud Translation API, keeps placeholders and product names intact, flags translations that are too long, and the generated `values-xx/strings.xml` files are committed.

## Context
Owner decisions (2026-12-25): 40 left-to-right languages (list in [H33](H33%20Watch%20app%20translations%20and%20language%20setting.md#context)), machine translation, shipped unreviewed, "do your best, mind the text length". Last package on `feat/translations`, after H33 and H34, so the English source is final.

Translation runs at development time, never in the app. Expected volume: a few hundred strings × ~30 characters × 40 languages ≈ 0.5 million characters, around the API's monthly free tier.

## Evidence
- After H33/H34: `watch/src/main/res/values/strings.xml`, `phone/src/main/res/values/strings.xml`, each string with a `<!-- where -->` comment, `translatable="false"` where needed, `<plurals>` for counts.
- Existing scripts are Bash or stdlib Python in `scripts/` (e.g. `scripts/check-release-notes.sh` embeds Python).

## Required changes
1. **`scripts/translate-strings.py`** (stdlib only: `urllib`, `json`, `xml.etree`). API key from the environment variable `GOOGLE_TRANSLATE_API_KEY`; never print it, never write it to a file. Endpoint `https://translation.googleapis.com/language/translate/v2`, `format=html`, source `en`, batches of up to 100 strings.
2. **Language map** (Android folder → Google code): `in`→`id`, `nb`→`no`, `tl`→`tl`, `pt`→`pt-PT`, `pt-rBR`→`pt`, `zh-rTW`→`zh-TW`, `zh-rCN`→`zh-CN`, others identical.
3. **Protect before sending, restore after:** placeholders (`%s`, `%d`, `%1$s`, `%.1f`, `%%`), `\n`, Android escapes (`\'`, `\"`, `\@`), XML tags inside strings, and the names openHAB, myopenHAB, wearOH, Wear OS, Google — wrap each in `<span translate="no">…</span>`. Unescape HTML entities in the result and re-escape for Android (`'` → `\'`, leading `@`/`?`).
4. **Plurals:** translate the `other` form (and `one`); fill every quantity the target language needs (`zero`, `two`, `few`, `many`) from `other`.
5. **Incremental and edit-safe:** keep `res/values/translation-source.json` per module (English text per key at the time of the last translation). Translate a key only when it is missing in `values-xx` or its English text changed. Existing translations, including hand fixes, are kept. Remove keys that no longer exist in English.
6. **Length check:** for each translation, flag it when it is longer than the English by more than 30 % (watch) or 50 % (phone) and at least 8 characters. Write `build/reports/translations-length.md` (module, language, key, English, translation, ratio). Then shorten flagged watch strings by hand in the `values-xx` file (same meaning, shorter words or abbreviations common in that language), and re-run the check.
7. **Run it** for both modules and all 40 languages; commit the generated `values-*/strings.xml` and `translation-source.json` (one commit per module).
8. **Lint:** `MissingTranslation` and `ExtraTranslation` produce no errors for these resources.

## Acceptance criteria
- [ ] `GOOGLE_TRANSLATE_API_KEY=… ./scripts/translate-strings.py` translates only missing or changed strings; a second run makes no API call and no file change.
- [ ] 40 `values-*` folders per module, each with every translatable key; placeholders identical in count and order to English (script check, exits non-zero otherwise).
- [ ] No product name translated; no `&amp;`-style entities or unescaped apostrophes left (resources compile).
- [ ] The length report has no watch entry over 1.5× English left, and the remaining flagged ones are listed in the Resolution.
- [ ] `./gradlew :watch:assembleDebug :phone:assembleDebug` and `./gradlew :watch:testDebugUnitTest :phone:testDebugUnitTest` pass.

## Tests
- Unit-style self test in the script (`--self-test`): placeholder protection round trip, Android escaping, plural filling, the language map.
- Manual checks (owner): watch and phone in German, Finnish, Japanese and Hindi (long, CJK, Devanagari); tile, complication, settings, tile designer.

## Out of scope
- Human review of translations. Right-to-left languages. Play Store listing and release notes. A CI job that calls the API (no API key in CI).

## Docs to update
- [Development](../development/Development.md): "Translations" (when and how to run the script, the env variable, the length report, hand fixes are kept).
- [User Guide](../features/User%20Guide.md): the language list.
## Resolution
- `scripts/translate-strings.py` added (stdlib only, `--check`, `--dry-run`, `--module`, `--lang`, `--self-test`). Generated `values-*/strings.xml` for 40 languages in `watch` and `phone`.
- Deviations: `translation-source.json` lives in the module folder (`watch/`, `phone/`) because the Android resource merger rejects non-XML files in `res/values/`. `\'`, `\"`, `\@`, `\?` are sent as the plain character and escaped again afterwards, because wrapping them split words such as "server's" and the API garbled the result.
- Length: no watch entry is over 1.5× English. 466 watch entries (65 keys) were shortened by hand. 164 watch entries between 1.3× and 1.5× remain flagged; see `build/reports/translations-length.md` (not committed).
- Known weakness: machine translation without context reads wrong for a few short words (for example "About" in German). Fix them by hand in `values-xx`; the script keeps them.

Review:
- Independent check of all 80 files (keys equal to English, placeholders, product names, entities, apostrophes): no findings. `--self-test` passes; `--dry-run` with no key finds nothing to translate (the second run makes no API call). The key is sent in the `X-goog-api-key` header, never in the URL or output.
- Builds: debug and release of both apps; lint shows no errors and no `MissingTranslation` / `StringFormat` findings. The generated locale config lists `en-US` plus the 40 languages (release without the pseudo-locales).
- Spot-checked German and Hungarian watch strings: correct and short. One hand fix: Hungarian "System default" was the cut-off "Rendszer alapért." and is now "Rendszernyelv".
- `scripts/__pycache__/` removed and `__pycache__/` added to the root `.gitignore`.

Manual checks pending (owner): watch and phone in German, Finnish, Japanese and Hindi; tile, complications, settings, tile designer.

Status moves to `done` when `feat/translations` is merged into `develop`.

#!/usr/bin/env python3
"""Translate the English string resources of the watch and phone apps.

Uses the Google Cloud Translation API (v2, basic) and only the Python
standard library. The API key comes from GOOGLE_TRANSLATE_API_KEY and is sent
in a request header; it is never printed or written to a file.

Usage:
  GOOGLE_TRANSLATE_API_KEY=... scripts/translate-strings.py [--module watch|phone]
                                                             [--lang de,fi] [--dry-run]
  scripts/translate-strings.py --check        # placeholders + length report, no API
  scripts/translate-strings.py --self-test

Only strings that are missing in values-xx/strings.xml, or whose English text
changed since the last run (<module>/translation-source.json), are translated.
Existing translations, including hand fixes, are kept. See
docs/development/Development.md ("Translations").
"""
import argparse
import html
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODULES = ("watch", "phone")
ENDPOINT = "https://translation.googleapis.com/language/translate/v2"
BATCH_SIZE = 100
BATCH_CHARS = 20000
# Longer than English by more than this share (and by at least MIN_EXTRA characters) is flagged.
LENGTH_LIMIT = {"watch": 0.30, "phone": 0.50}
MIN_EXTRA = 8
WATCH_HARD_RATIO = 1.5

# Android resource folder qualifier -> Google Translate code (others are identical).
LANGUAGES = ("af bg ca cs da de el es et fi fr hi hr hu in is it ja ko lb lt lv nb nl pl "
             "pt pt-rBR ro ru sk sl sr sv th tl tr uk vi zh-rTW zh-rCN").split()
GOOGLE_CODE = {"in": "id", "nb": "no", "tl": "tl", "pt": "pt-PT", "pt-rBR": "pt",
               "zh-rTW": "zh-TW", "zh-rCN": "zh-CN"}

# CLDR plural categories used by Android per language (besides "other", listed too).
PLURALS = {
    "af": "one other", "bg": "one other", "ca": "one many other",
    "cs": "one few many other", "da": "one other", "de": "one other",
    "el": "one other", "es": "one many other", "et": "one other",
    "fi": "one other", "fr": "one many other", "hi": "one other",
    "hr": "one few other", "hu": "one other", "in": "other", "is": "one other",
    "it": "one many other", "ja": "other", "ko": "other", "lb": "one other",
    "lt": "one few many other", "lv": "zero one other", "nb": "one other",
    "nl": "one other", "pl": "one few many other", "pt": "one many other",
    "pt-rBR": "one many other", "ro": "one few other", "ru": "one few many other",
    "sk": "one few many other", "sl": "one two few other", "sr": "one few other",
    "sv": "one other", "th": "other", "tl": "one other", "tr": "one other",
    "uk": "one few many other", "vi": "other", "zh-rTW": "other", "zh-rCN": "other",
}
QUANTITY_ORDER = ["zero", "one", "two", "few", "many", "other"]

# ---------------------------------------------------------------- protection

NAMES = r"myopenhab\.org|myopenHAB|openHAB|wearOH|Wear OS|Google"
TOKEN_RE = re.compile(
    r"</?[A-Za-z][^<>]*>"                                  # XML tags inside a string
    r"|%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[sdfxXbc%]"        # format placeholders, %%
    r"|\\(?:u[0-9a-fA-F]{4}|[nt\\])"                         # \n, \t, \\, \uXXXX
    r"|https?://[^\s<>\"]+"
    r"|(?<![\w])(?:" + NAMES + r")(?![\w])")
PLACEHOLDER_RE = re.compile(r"%(?:\d+\$)?[-#+0,(]*\d*(?:\.\d+)?[sdfxXbc%]")
SPAN_RE = re.compile(r'<span translate="no">(.*?)</span>', re.S)
SENTINEL_RE = re.compile("\x00(\\d+)\x00")


def protect(text):
    """Wrap everything that must not be translated in <span translate="no">.

    \\' \\" \\@ \\? are sent as the plain character: wrapping them splits words
    ("server\\'s") and the API garbles the result. restore() escapes them again.
    """
    text = re.sub(r"\\(['\"@?])", r"\1", text)
    return TOKEN_RE.sub(
        lambda m: '<span translate="no">' + html.escape(m.group(0), quote=False) + "</span>",
        text)


def xml_escape_text(text):
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def android_escape(text):
    """Escape a plain (unescaped) translated fragment for an Android string resource."""
    return xml_escape_text(text).replace("'", "\\'").replace('"', '\\"')


def restore(translated):
    """Undo protect() on an API result; returns the inner XML for the resource file."""
    tokens = []

    def to_sentinel(m):
        tokens.append(html.unescape(m.group(1)))
        return "\x00%d\x00" % (len(tokens) - 1)

    plain = html.unescape(SPAN_RE.sub(to_sentinel, translated)).strip()
    plain = android_escape(plain)
    if plain[:1] in "@?":
        plain = "\\" + plain
    return SENTINEL_RE.sub(lambda m: tokens[int(m.group(1))], plain)


def tidy(english, text):
    """Undo habits of the API: spaces added around protected tokens and a final period.

    A space next to a token is removed only when English has the token directly
    next to the same character (for example "v%1$d" or "(HTTP %1$d)").
    """
    flags = {}
    for m in TOKEN_RE.finditer(english):
        before = english[m.start() - 1] if m.start() > 0 else None
        after = english[m.end()] if m.end() < len(english) else None
        flags.setdefault(m.group(0), []).append((before, after))
    seen, out, pos = {}, [], 0
    for m in TOKEN_RE.finditer(text):
        n = seen.get(m.group(0), 0)
        seen[m.group(0)] = n + 1
        lst = flags.get(m.group(0), [])
        before, after = lst[n] if n < len(lst) else (None, None)
        head = text[pos:m.start()]
        stripped = head.rstrip(" ")
        if before and not before.isspace() and stripped != head and stripped[-1:] == before:
            head = stripped
        out.append(head)
        out.append(m.group(0))
        pos = m.end()
        end = pos
        while text[end:end + 1] == " ":
            end += 1
        if after and not after.isspace() and end > pos and text[end:end + 1] == after:
            pos = end
    out.append(text[pos:])
    text = re.sub(r" *(\\n) *", r"\1", "".join(out))
    if not english.endswith((".", "。")) and text.endswith((".", "。")):
        text = text[:-1]
    return text


def placeholders(text):
    return PLACEHOLDER_RE.findall(text)


def placeholders_match(english, translated):
    a, b = placeholders(english), placeholders(translated)
    if a == b:
        return True
    # Positional placeholders may be reordered by the language's word order.
    return sorted(a) == sorted(b) and all(re.match(r"%\d+\$", p) for p in a)


def visible(text):
    """Approximate on-screen text: escapes and entities resolved."""
    return html.unescape(re.sub(r"\\(.)", lambda m: "\n" if m.group(1) == "n" else m.group(1), text))


# ---------------------------------------------------------------- resources


def inner_xml(el):
    out = xml_escape_text(el.text or "")
    for child in el:
        out += ET.tostring(child, encoding="unicode")
    return out


def read_units(path, translatable_only=False):
    """Return (ordered list of entries, dict unit -> inner XML).

    Entry: ("string", name) or ("plurals", name). Unit keys: name, or name#quantity.
    """
    entries, units = [], {}
    if not path.exists():
        return entries, units
    for el in ET.parse(path).getroot():
        name = el.get("name")
        if translatable_only and el.get("translatable") == "false":
            continue
        if el.tag == "string":
            entries.append(("string", name))
            units[name] = inner_xml(el)
        elif el.tag == "plurals":
            entries.append(("plurals", name))
            for item in el.findall("item"):
                units["%s#%s" % (name, item.get("quantity"))] = inner_xml(item)
    return entries, units


def needed_units(entries, lang):
    """Units to translate for this language (plurals: other, plus one if the language has it)."""
    cats = PLURALS[lang].split()
    out = []
    for kind, name in entries:
        if kind == "string":
            out.append(name)
        else:
            out.append(name + "#other")
            if "one" in cats:
                out.append(name + "#one")
    return out


def fill_plurals(name, lang, units):
    """Quantities the language needs: translated one/other, rest copied from other."""
    result = []
    for q in QUANTITY_ORDER:
        if q not in PLURALS[lang].split():
            continue
        key = "%s#%s" % (name, q)
        result.append((q, units.get(key, units[name + "#other"])))
    return result


def render(entries, units, lang):
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    for kind, name in entries:
        if kind == "string":
            lines.append('    <string name="%s">%s</string>' % (name, units[name]))
        else:
            lines.append('    <plurals name="%s">' % name)
            for q, text in fill_plurals(name, lang, units):
                lines.append('        <item quantity="%s">%s</item>' % (q, text))
            lines.append("    </plurals>")
    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def res_dir(module):
    return ROOT / module / "src" / "main" / "res"


# ---------------------------------------------------------------- API


def api_translate(texts, target, key):
    body = json.dumps({"q": texts, "source": "en", "target": target, "format": "html"}).encode()
    req = urllib.request.Request(ENDPOINT, data=body, method="POST", headers={
        "Content-Type": "application/json", "X-goog-api-key": key})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                data = json.load(resp)
            return [t["translatedText"] for t in data["data"]["translations"]]
        except urllib.error.HTTPError as e:
            detail = e.read().decode("utf-8", "replace")[:300]
            if e.code in (429, 500, 502, 503) and attempt < 4:
                time.sleep(2 ** attempt)
                continue
            raise RuntimeError("Translation API error %d for %s: %s" % (e.code, target, detail))
        except urllib.error.URLError as e:
            if attempt < 4:
                time.sleep(2 ** attempt)
                continue
            raise RuntimeError("Translation API unreachable: %s" % e.reason)


def translate_batch(items, lang, key):
    """items: list of (unit, english inner XML). Returns dict unit -> inner XML; raises on mismatch."""
    out, errors = {}, []
    batch, size = [], 0
    batches = []
    for item in items:
        n = len(item[1])
        if batch and (len(batch) >= BATCH_SIZE or size + n > BATCH_CHARS):
            batches.append(batch)
            batch, size = [], 0
        batch.append(item)
        size += n
    if batch:
        batches.append(batch)
    for b in batches:
        results = api_translate([protect(t) for _, t in b], GOOGLE_CODE.get(lang, lang), key)
        for (unit, english), res in zip(b, results):
            text = tidy(english, restore(res))
            if not placeholders_match(english, text) or SPAN_RE.search(res) is None and TOKEN_RE.search(english):
                errors.append("%s [%s]: placeholders or protected parts differ: %r -> %r"
                              % (unit, lang, english, text))
            else:
                out[unit] = text
    return out, errors


# ---------------------------------------------------------------- length report


def length_findings(module, lang, en_units, tr_units):
    limit = LENGTH_LIMIT[module]
    found = []
    for unit, text in tr_units.items():
        en = en_units.get(unit)
        if en is None:
            en = en_units.get(unit.split("#")[0] + "#other")
        if en is None:
            continue
        le, lt = len(visible(en)), len(visible(text))
        if lt > le * (1 + limit) and lt - le >= MIN_EXTRA:
            found.append((module, lang, unit, visible(en), visible(text), lt / le))
    return found


def write_report(findings):
    path = ROOT / "build" / "reports" / "translations-length.md"
    path.parent.mkdir(parents=True, exist_ok=True)
    lines = ["# Translation length report", "",
             "Flagged: longer than English by more than %d %% (watch) or %d %% (phone) and at least %d characters."
             % (LENGTH_LIMIT["watch"] * 100, LENGTH_LIMIT["phone"] * 100, MIN_EXTRA), ""]
    watch_hard = [f for f in findings if f[0] == "watch" and f[5] > WATCH_HARD_RATIO]
    lines += ["Entries: %d (watch %d, phone %d). Watch entries over %.1f×: %d."
              % (len(findings), sum(f[0] == "watch" for f in findings),
                 sum(f[0] == "phone" for f in findings), WATCH_HARD_RATIO, len(watch_hard)), "",
              "| Module | Language | Key | English | Translation | Ratio |", "|---|---|---|---|---|---|"]
    for m, lang, unit, en, tr, ratio in sorted(findings, key=lambda f: (f[0], f[1], f[2])):
        cell = lambda s: s.replace("|", "\\|").replace("\n", "↵")
        lines.append("| %s | %s | %s | %s | %s | %.2f |" % (m, lang, unit, cell(en), cell(tr), ratio))
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return path, watch_hard


# ---------------------------------------------------------------- main run


def run(modules, langs, dry_run, check_only):
    key = os.environ.get("GOOGLE_TRANSLATE_API_KEY", "")
    errors, findings, calls = [], [], 0
    for module in modules:
        rd = res_dir(module)
        entries, en_all = read_units(rd / "values" / "strings.xml", translatable_only=True)
        en_units = {u: t for u, t in en_all.items()}
        src_path = ROOT / module / "translation-source.json"
        old_src = json.loads(src_path.read_text(encoding="utf-8")) if src_path.exists() else {}
        module_ok = True
        for lang in langs:
            path = rd / ("values-" + lang) / "strings.xml"
            _, existing = read_units(path)
            wanted = needed_units(entries, lang)
            todo = [u for u in wanted
                    if u not in existing or (u in old_src and old_src[u] != en_units[u])]
            if todo and not check_only:
                if dry_run:
                    print("%s %s: would translate %d strings" % (module, lang, len(todo)))
                else:
                    if not key:
                        sys.exit("GOOGLE_TRANSLATE_API_KEY is not set")
                    new, errs = translate_batch([(u, en_units[u]) for u in todo], lang, key)
                    calls += 1
                    errors += errs
                    existing.update(new)
                    print("%s %s: translated %d strings" % (module, lang, len(new)))
            # Drop removed keys, keep order of the English file.
            units = {u: existing[u] for u in wanted if u in existing}
            if len(units) < len(wanted):
                module_ok = False
                if not dry_run and not check_only:
                    errors.append("%s %s: %d strings missing after translation" % (module, lang, len(wanted) - len(units)))
                elif check_only:
                    errors.append("%s %s: %d translatable strings missing" % (module, lang, len(wanted) - len(units)))
                continue
            for u in wanted:
                if not placeholders_match(en_units[u], units[u]):
                    errors.append("%s %s %s: placeholders differ: %r vs %r" % (module, lang, u, en_units[u], units[u]))
            # Keep extra plural quantities a human added; render() decides what is written.
            for kind, name in entries:
                if kind == "plurals":
                    for q in QUANTITY_ORDER:
                        k = "%s#%s" % (name, q)
                        if k in existing:
                            units[k] = existing[k]
            content = render(entries, units, lang)
            if not (dry_run or check_only) and (not path.exists() or path.read_text(encoding="utf-8") != content):
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content, encoding="utf-8")
            findings += length_findings(module, lang, en_units, {u: units[u] for u in wanted})
        if not (dry_run or check_only) and module_ok and not errors:
            new_src = {u: en_units[u] for u in en_units}
            text = json.dumps(new_src, ensure_ascii=False, indent=2, sort_keys=False) + "\n"
            if not src_path.exists() or src_path.read_text(encoding="utf-8") != text:
                src_path.write_text(text, encoding="utf-8")
    report, hard = write_report(findings)
    print("Length report: %s (%d flagged, %d watch entries over %.1f×)"
          % (report.relative_to(ROOT), len(findings), len(hard), WATCH_HARD_RATIO))
    if calls == 0 and not dry_run and not check_only:
        print("No API calls were needed.")
    for e in errors:
        print("ERROR " + e, file=sys.stderr)
    return 1 if errors else 0


# ---------------------------------------------------------------- self test


def self_test():
    # Placeholder protection round trip
    src = "Delete \\\"%1$s\\\" from openHAB? Used %.1f%% of Wear OS.\\nDone\\'s <b>ok</b> & myopenhab.org"
    prot = protect(src)
    assert prot.count('translate="no"') == 9, prot
    assert restore(prot).count("%1$s") == 1 and "<b>ok</b>" in restore(prot)
    # Names stay, round trip identical for plain protected text
    assert restore(protect("openHAB and wearOH, Google")) == "openHAB and wearOH, Google"
    # Android escaping of an API answer
    got = restore('Can&#39;t open &quot;x&quot; &amp; <span translate="no">%1$s</span>')
    assert got == "Can\\'t open \\\"x\\\" &amp; %1$s", got
    assert restore("@home") == "\\@home" and restore("?x") == "\\?x"
    assert restore('<span translate="no">\\n</span>Zeile') == "\\nZeile"
    assert tidy("(HTTP %1$d)", "(HTTP %1$d )") == "(HTTP %1$d)"
    assert tidy("Config: v%1$d", "Konfiguration: v %1$d") == "Konfiguration: v%1$d"
    assert tidy("A\\nB", "A \\n B") == "A\\nB"
    assert tidy("No data", "Keine Daten.") == "Keine Daten"
    # Placeholders
    assert placeholders("%s %d %1$s %.1f %%") == ["%s", "%d", "%1$s", "%.1f", "%%"]
    assert placeholders_match("%1$s of %2$d", "%2$d von %1$s")
    assert not placeholders_match("%s of %d", "%d von %s")
    assert not placeholders_match("%s", "")
    # Plural filling
    units = {"n#one": "1 Stück", "n#other": "%1$d Stück"}
    q = dict(fill_plurals("n", "pl", units))
    assert list(q) == ["one", "few", "many", "other"] and q["few"] == q["many"] == "%1$d Stück"
    assert [x for x, _ in fill_plurals("n", "ja", units)] == ["other"]
    assert [x for x, _ in fill_plurals("n", "lv", units)] == ["zero", "one", "other"]
    # Language map
    assert len(LANGUAGES) == 40 and set(PLURALS) == set(LANGUAGES)
    assert [GOOGLE_CODE.get(x, x) for x in ("in", "nb", "tl", "pt", "pt-rBR", "zh-rTW", "zh-rCN", "de")] == \
        ["id", "no", "tl", "pt-PT", "pt", "zh-TW", "zh-CN", "de"]
    assert length_findings("watch", "de", {"a": "Retry"}, {"a": "Wiederholen"}) == []
    assert length_findings("watch", "de", {"a": "On"}, {"a": "Eingeschaltet"})
    print("self-test OK")
    return 0


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--module", choices=MODULES, action="append")
    p.add_argument("--lang", help="comma separated Android folder qualifiers (default: all 40)")
    p.add_argument("--dry-run", action="store_true", help="list what would be translated")
    p.add_argument("--check", action="store_true", help="validate existing files and write the length report")
    p.add_argument("--self-test", action="store_true")
    a = p.parse_args()
    if a.self_test:
        return self_test()
    langs = a.lang.split(",") if a.lang else LANGUAGES
    for lang in langs:
        if lang not in LANGUAGES:
            sys.exit("Unknown language: " + lang)
    return run(a.module or MODULES, langs, a.dry_run, a.check)


if __name__ == "__main__":
    sys.exit(main())

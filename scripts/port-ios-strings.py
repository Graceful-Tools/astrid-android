#!/usr/bin/env python3
"""Port translations from astrid-ios into res/values-<lang>/ (AATD-23).

Each English string in app/src/main/res/values/{strings,core_keys}.xml is matched to an iOS key —
by name first (auth_tagline <-> "auth.tagline", core_repeating_weekly <-> "repeating.weekly"),
then by identical English text in en.lproj — and that key's translation is written for every
language iOS ships. Unmatched strings fall back to English at runtime, which Android does by itself.
Re-runnable; the generated files carry a header saying so. Usage: scripts/port-ios-strings.py [--ios ../astrid-ios]

--check (AATD-96) writes nothing: it fails when a committed values-<lang>/strings.xml is not what the
current astrid-ios (and astrid-windows, for the core keys) would give, or when a translatable string
has no translation in a locale, from either the port or that locale's strings_extra.xml.
"""
import html, os, re, sys

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
check = '--check' in sys.argv
ios = sys.argv[sys.argv.index('--ios') + 1] if '--ios' in sys.argv else os.path.join(root, '..', 'astrid-ios')
loc = os.path.join(ios, 'Astrid App', 'Resources', 'Localizations')
res = os.path.join(root, 'app', 'src', 'main', 'res')
# iOS folder -> Android resource qualifier
LANGS = {'de': 'de', 'es': 'es', 'fr': 'fr', 'it': 'it', 'ja': 'ja', 'ko': 'ko', 'nl': 'nl',
         'pt': 'pt', 'ru': 'ru', 'zh-Hans': 'b+zh+Hans', 'zh-Hant': 'b+zh+Hant'}

def read_strings(path):
    out = {}
    text = open(path, encoding='utf-8').read()
    for key, value in re.findall(r'^\s*"((?:[^"\\]|\\.)+)"\s*=\s*"((?:[^"\\]|\\.)*)"\s*;', text, re.M):
        out[key] = value.encode().decode('unicode_escape').encode('latin-1').decode('utf-8')
    return out

def android_strings(path):
    text = open(path, encoding='utf-8').read()
    return re.findall(r'<string name="([a-z0-9_]+)"([^>]*)>(.*?)</string>', text, re.S)

def unescape(v):
    return html.unescape(v).replace("\\'", "'").replace('\\"', '"')

def ios_to_android(v):
    # Already positional (%1$@, %2$d): only the object specifier changes, %1$@ -> %1$s.
    v = re.sub(r'%(\d+)\$@', r'%\1$s', v)
    v = re.sub(r'%(\d+)\$l{1,2}d', r'%\1$d', v)
    # %@ / %d -> positional %1$s / %1$d, in order
    n = [0]
    def pos(m):
        n[0] += 1
        return '%%%d$%s' % (n[0], 's' if m.group(1) == '@' else m.group(1))
    v = re.sub(r'%(@|d|ld|lld|s)', lambda m: pos(type('m', (), {'group': lambda self, i: {'ld': 'd', 'lld': 'd'}.get(m.group(1), m.group(1))})()), v)
    v = html.escape(v, quote=False).replace("'", "\\'").replace('"', '\\"')
    return v

en = read_strings(os.path.join(loc, 'en.lproj', 'Localizable.strings'))

def comparable(text):
    """English as compared across the two apps: string placeholders (%@, %1$@, %s) alike, numbers (%d, %ld) alike."""
    return re.sub(r'%(\d+\$)?(@|s|d|ld|lld)',
                  lambda m: '%d' if m.group(2).endswith('d') else '%s', text.strip())


def kinds(text):
    """The placeholders' types in order — a translation must take the same arguments as the English."""
    return re.findall(r'%[sd]', comparable(text))

by_text = {}
for k, v in en.items():
    by_text.setdefault(comparable(v), k)

entries = []
for fname in ('strings.xml', 'core_keys.xml'):
    for name, attrs, value in android_strings(os.path.join(res, 'values', fname)):
        if name == 'app_name' or 'translatable="false"' in attrs:
            continue
        base = name[5:] if name.startswith('core_') else name
        candidates = [base.replace('_', '.', 1), base.replace('_', '.')]
        # A key whose first part has an underscore itself (decision_composer.options, ADEV-241):
        # the dot at any later underscore, so it matches by name before falling back to English text.
        candidates += [base[:i] + '.' + base[i + 1:] for i, ch in enumerate(base) if ch == '_']
        key = next((c for c in candidates if c in en), None) or by_text.get(comparable(unescape(value)))
        if key and kinds(en[key]) != kinds(unescape(value)):
            key = None  # e.g. iOS "Complete %d" against Android's "Complete %1$s"
        entries.append((name, attrs, value, key))

matched = sum(1 for e in entries if e[3])
stale, missing = [], {}
for ios_lang, qualifier in LANGS.items():
    path = os.path.join(loc, f'{ios_lang}.lproj', 'Localizable.strings')
    if not os.path.exists(path):
        continue
    tr = read_strings(path)
    # The core's label keys are translated in astrid-windows (German so far): take those too.
    windows = {}
    resw = os.path.join(root, '..', 'astrid-windows', 'app', 'Astrid.App', 'Strings', f'{ios_lang}-DE' if ios_lang == 'de' else ios_lang, 'Resources.resw')
    if os.path.exists(resw):
        for wname, wvalue in re.findall(r'<data name="([a-z0-9_]+)"[^>]*>\s*<value>([^<]*)</value>', open(resw, encoding='utf-8').read()):
            windows['core_' + wname] = re.sub(r'\{(\d)\}', lambda m: '%%%d$s' % (int(m.group(1)) + 1), html.unescape(wvalue))
    lines = ['<?xml version="1.0" encoding="utf-8"?>',
             f'<!-- GENERATED by scripts/port-ios-strings.py from astrid-ios {ios_lang}.lproj. Re-run; do not hand-edit. -->',
             '<resources>']
    count = 0
    # Strings iOS does not have, translated by hand in strings_extra.xml (AATD-65): theirs wins,
    # and listing them here as well would be a duplicate resource.
    extra_path = os.path.join(res, f'values-{qualifier}', 'strings_extra.xml')
    hand = set(re.findall(r'<string name="([a-z0-9_]+)"', open(extra_path, encoding='utf-8').read())) if os.path.exists(extra_path) else set()
    for name, attrs, value, key in entries:
        if name in hand:
            count += 1
            continue
        before = count
        fmt = ' formatted="false"' if 'formatted="false"' in attrs else ''
        if name in windows and windows[name].strip():
            text = html.escape(windows[name], quote=False).replace("'", "\\'")
            lines.append(f'    <string name="{name}"{fmt}>{text}</string>')
            count += 1
        elif key and key in tr and tr[key].strip():
            lines.append(f'    <string name="{name}"{fmt}>{ios_to_android(tr[key])}</string>')
            count += 1
        if count == before:
            missing.setdefault(f'values-{qualifier}', []).append(name)
    lines.append('</resources>')
    out_dir = os.path.join(res, f'values-{qualifier}')
    out_path = os.path.join(out_dir, 'strings.xml')
    text = '\n'.join(lines) + '\n'
    if check:
        current = open(out_path, encoding='utf-8').read() if os.path.exists(out_path) else None
        if current != text:
            stale.append(f'values-{qualifier}/strings.xml')
        continue
    os.makedirs(out_dir, exist_ok=True)
    # LF on every host (ADEV-427): the repo stores LF, and Windows' default would write CRLF.
    open(out_path, 'w', encoding='utf-8', newline='\n').write(text)
    print(f'{ios_lang:8} {count}/{len(entries)}')
if check:
    for path in stale:
        print(f'stale: {path} is not what astrid-ios gives now', file=sys.stderr)
    for qualifier, names in missing.items():
        print(f'untranslated in {qualifier}: {", ".join(names)}', file=sys.stderr)
    if stale or missing:
        print('Re-run scripts/port-ios-strings.py and commit what it writes; translate Android-only strings '
              'in values-<lang>/strings_extra.xml.', file=sys.stderr)
        sys.exit(1)
    print(f'translations are current with astrid-ios: {len(entries)} strings, every locale complete')
    sys.exit(0)
print(f'matched to an iOS key: {matched}/{len(entries)}')
print('unmatched:', ', '.join(n for n, _, _, k in entries if not k))

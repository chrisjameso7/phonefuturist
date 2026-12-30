"""Lists user-facing English strings in the app and which ones have no translation yet.
The app translates text at display time (ui/I18n.kt) using app/src/main/assets/i18n/<lang>.json,
keyed by the English text, with {0}, {1}... standing for values. Run: python3 tools/i18n_extract.py
"""
import re, sys, json, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
files = [f for f in (root/'app/src/main/java').rglob('*.kt') if f.name not in ('I18n.kt', 'CrashReports.kt', 'GpuPhotoTest.kt')] + [root/'shared/src/commonMain/kotlin/com/phonefuturist/labs/shared/Capability.kt', root/'shared/src/commonMain/kotlin/com/phonefuturist/labs/shared/BenchScoring.kt']
lit = re.compile(r'"((?:[^"\\$]|\\.|\$\{(?:[^{}]|\{[^{}]*\})*\}|\$[A-Za-z_][A-Za-z0-9_.]*(?:\(\))?|\$)*)"')
keys = {}
skip_line = re.compile(r'^\s*(import|package)\b|label = "|Log\.|getString\(|optString\(|JSONObject|put\("|System\.getenv|loadLibrary|registerReceiver|"/sys/|Regex\(|SITE|contentType|header|Intent\.ACTION|"application/|startsWith\(|endsWith\(|split\(|getSystemService')
for f in files:
    for ln, line in enumerate(f.read_text().splitlines()):
        if skip_line.search(line) or line.strip().startswith(('//', '*', '/*')): continue
        line = re.sub(r'\s//\s.*$', '', line)  # trailing comments
        for m in lit.finditer(line):
            s = m.group(1)
            n = [0]
            def ph(mm):
                v = '{%d}' % n[0]; n[0] += 1; return v
            t = re.sub(r'\$\{(?:[^{}]|\{[^{}]*\})*\}|\$[A-Za-z_][A-Za-z0-9_.]*(?:\(\))?', ph, s)
            t = t.replace('\\"', '"').replace('\\n', '\n').replace("\\'", "'")
            letters = re.sub(r'\{\d+\}', '', t)
            if not re.search(r'[A-Za-z]{2}', letters): continue
            if re.fullmatch(r'[a-z0-9_.\-/:]+', letters.strip()): continue   # ids, keys, paths
            if letters.startswith(('http', 'https', 'com.', 'android.', '%')): continue
            if re.fullmatch(r'[A-Z0-9_]+', letters): continue
            keys.setdefault(t, f'{f.name}:{ln+1}')
# Compare with the translations: lists English strings no language file has yet.
known = json.loads((root / 'app/src/main/assets/i18n/es.json').read_text())
# Names, standards and code that stay in English in every language.
KEEP = {'© 2026 PhoneFuturist. All rights reserved.\nA Lumiere publication.', 'PF Labs {0}, {1}, Android {2}', 'mailto:contact@phonefuturist.com?subject={0}', 'PF Bench', 'PF Bench ', 'PF Labs', 'PF Volume', ' Hz', 'AnTuTu 11', 'Bearer {0}', 'SHA-256', 'MissingPermission', 'Ethernet',
        '2.4 GHz', '5 GHz', '6 GHz', 'Android {0}', 'Dolby Vision', 'HDR10+', 'Vulkan {0}.{1}', 'OpenGL ES {0}{1}', 'PF Labs {0} {1}.png', '/PF Labs', 'Android {0} (API {1})', 'gb6Single', 'gb6Multi', '3DMark Steel Nomad Light', 'Inter', 'IBM Plex Mono', 'SIL Open Font License 1.1', 'Backdrop (Liquid Glass) by Kyant', 'Apache License 2.0', 'no client id', 'not a Google ID token', 'HEVC (H.265)', '1× to %.0f×', 'Mbps', 'recording error {0}', "the video couldn't be read", '/system/app/Superuser.apk', '#define STEPS 56', '#define STEPS {0}', 'Morph · shadows · reflections · particles', ' GB', 'Android', 'GHz'}
missing = [k for k in keys if k not in known and k not in KEEP and not k.startswith(('M{0} {1}H', 'SELECT ', 'UPDATE ', 'DELETE ', 'Wi-Fi 4', 'Wi-Fi 5', 'Wi-Fi 6', 'Wi-Fi 7')) and not re.fullmatch(r'[a-z]+[A-Z][A-Za-z]*', k) and not re.fullmatch(r'\{0\} ?[A-Za-z%]{1,5}', k)]
print(f'{len(keys)} strings in the app, {len(missing)} not translated yet:')
for k in missing:
    print(f'  {k!r}  ({keys[k]})')

if missing:
    sys.exit(1)

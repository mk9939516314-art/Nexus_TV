"""Dev tool: how many Tata Play lineup channels can be found in the playlist sources.

Mirrors the app's LineupMatcher rules so aliases can be tuned. Run in CI (lineup-report workflow).
"""
import csv, re, sys, urllib.request, difflib, collections, json

SOURCES = sys.argv[2:] if len(sys.argv) > 2 else []
LINEUP = sys.argv[1]

QUALITY = re.compile(r'\b(hd\+?|sd|fhd|uhd|4k|\d{3,4}p|hevc|h\.?265)\b')
BRACKETS = re.compile(r'[\(\[].*?[\)\]]')
FILLER = re.compile(r'\b(tv|television|channel)\b')

def norm(s, drop_filler=False):
    s = s.lower().replace('&', ' and ').replace('+', ' plus ')
    s = BRACKETS.sub(' ', s)
    s = QUALITY.sub(' ', s)
    if drop_filler:
        s = FILLER.sub(' ', s)
    return re.sub(r'[^a-z0-9]', '', s)

def keys(name):
    out = {norm(name), norm(name, True)}
    return {k for k in out if len(k) >= 2}

def load_aliases():
    try:
        return json.load(open('app/src/main/assets/lineup_aliases.json'))
    except Exception:
        return {}

rows = list(csv.DictReader(open(LINEUP)))
FAMILY = re.compile(r'^(Star Sports [12]|Sony Sports Ten [345])(?: (Hindi|Tamil|Telugu|Kannada|English))?(?: HD\+?)?$')
feeds = {}  # key -> (logical, language)
logical = collections.OrderedDict()
for r in rows:
    name = r['name']
    base = re.sub(r'\s+HD\+?$', '', name).strip()
    lang = r['language']
    m = FAMILY.match(name)
    if m:
        base = m.group(1)
        lang = m.group(2) or 'English'
    lid = norm(base, True) or norm(base)
    logical.setdefault(lid, {'name': base, 'genre': r['genre'], 'lcns': [], 'langs': set()})
    logical[lid]['lcns'].append(int(r['lcn']))
    logical[lid]['langs'].add(lang)
    for k in keys(name) | keys(base if not m else name):
        feeds.setdefault(k, (lid, lang))
aliases = load_aliases()
for alias, target in aliases.items():
    for k in keys(target):
        if k in feeds:
            feeds.setdefault(norm(alias, True), feeds[k]); feeds.setdefault(norm(alias), feeds[k])
            break

found = collections.defaultdict(set)
all_names = set()
for url in SOURCES:
    try:
        text = urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'}), timeout=60).read().decode('utf-8', 'ignore')
    except Exception as e:
        print('FAILED', url, e); continue
    n = 0
    for line in text.splitlines():
        if not line.startswith('#EXTINF'):
            continue
        n += 1
        name = line.rsplit(',', 1)[-1].strip()
        tid = re.search(r'tvg-id="([^"]*)"', line)
        cand = [name]
        if tid and tid.group(1):
            cand.append(re.sub(r'\.[a-z]{2}$', '', tid.group(1).split('@')[0]))
        all_names.add(name)
        for c in cand:
            hit = None
            for k in keys(c):
                if k in feeds:
                    hit = feeds[k]; break
            if hit:
                found[hit[0]].add((hit[1], name)); break
    print('source', url, 'entries', n)

print('\nLOGICAL CHANNELS', len(logical), 'FOUND', len(found))
by_genre = collections.Counter(v['genre'] for v in logical.values())
found_genre = collections.Counter(logical[k]['genre'] for k in found)
for g in by_genre:
    print(f'  {g}: {found_genre[g]}/{by_genre[g]}')
print('\nMULTI-LANGUAGE FOUND:')
for k, v in found.items():
    langs = {l for l, _ in v}
    if len(logical[k]['langs']) > 1:
        print('  ', logical[k]['name'], sorted(langs), '/', sorted(logical[k]['langs']))
print('\nMISSING (with closest playlist names):')
pool = list(all_names)
pool_norm = [norm(p, True) for p in pool]
for k, v in logical.items():
    if k in found:
        continue
    close = difflib.get_close_matches(k, pool_norm, n=2, cutoff=0.75)
    hint = [pool[pool_norm.index(c)] for c in close]
    print(f"  {min(v['lcns'])} {v['name']} [{v['genre']}] -> {hint}")

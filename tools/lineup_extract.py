import re,csv,collections,sys
L=open(sys.argv[1]).read().split('\n')
G='(TV Shows|Movies|Sports|News|Kids|Knowledge &|Music|Spiritual)?'
main=re.compile(r'^\s*(\d{1,3})\s{2,}(.*?)\s*\b(HD|SD)\s+'+G+r'\s*([A-Za-z]+)\s+(\d{3,4})\s+(FTA|Pay)')
rows={}
def frag(s,qcol):
    s=s[:qcol].replace('₹','').strip()
    return s if s and not re.match(r'^[\d.\s]+$',s) else ''
for i,l in enumerate(L):
    m=main.match(l)
    if not m: continue
    sr=int(m.group(1)); qcol=m.start(3)
    name=m.group(2).strip()
    if not name:
        name=' '.join(p for p in [frag(L[i-1],qcol),frag(L[i+1],qcol)] if p)
    g=m.group(4) or 'Knowledge & Lifestyle'
    g='Knowledge & Lifestyle' if g.startswith('Knowledge') else g
    rows[sr]=dict(lcn=int(m.group(6)),name=name,quality=m.group(3),genre=g,language=m.group(5),fta=m.group(7))
missing=[i for i in range(1,671) if i not in rows]
print(len(rows),'missing',missing,file=sys.stderr)
print('dup',[k for k,v in collections.Counter(r['lcn'] for r in rows.values()).items() if v>1],file=sys.stderr)
w=csv.writer(open(sys.argv[2],'w',newline=''))
w.writerow(['lcn','name','quality','genre','language','fta'])
for sr in sorted(rows):
    r=rows[sr]; w.writerow([r['lcn'],r['name'],r['quality'],r['genre'],r['language'],r['fta']])

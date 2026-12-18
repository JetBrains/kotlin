#!/usr/bin/env python3
"""Compares the modes of a LoweringBenchmark TSV: totals, upkeep entries and every lowering that has a skip trigger.

Usage: compare-triggers.py <file.tsv> <warmup-iterations>
"""
import os
import statistics,re,sys
from collections import defaultdict
tsv=sys.argv[1]; warm=int(sys.argv[2])
d=defaultdict(lambda: defaultdict(list)); cnt=defaultdict(dict); mb=defaultdict(lambda: defaultdict(list))
for l in open(tsv):
    it,mode,name,ns,b,c=l.rstrip('\n').split('\t')
    if int(it)<warm: continue
    mode=mode.replace('kotlin.ir.lowering.skip=','').replace(',kotlin.ir.lowering.skip.features=false','+kindsonly')
    if name.startswith('#skipped|'): cnt[mode][name[9:]]=int(c); continue
    if name.startswith('#'): continue
    d[mode][name].append(int(ns)/1e6); mb[mode][name].append(int(b)/1e6)
src=open(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../../compiler/ir/backend.jvm/lower/src/org/jetbrains/kotlin/backend/jvm/JvmFilePhaseTriggers.kt')).read()
names=re.findall(r'^    (\w+)::class to ', src, re.M)
def st(mode,n):
    v=d[mode].get(n,[0.0]); m=statistics.median(v); cv=statistics.stdev(v)/statistics.mean(v)*100 if len(v)>1 and statistics.mean(v)>0 else 0
    return m,cv,min(v),max(v)
modes=[m for m in d]
print('measured iterations per mode:', {m:len(d[m]['<all lowerings>']) for m in modes})
for n in ['<total compilation>','<all lowerings>','[module] PerformByIrFilePhase','<codegen>','<summary scan>','<feature flush>','<carry scan>','<patchDeclarationParents in lowerings>']:
    print(n)
    for m in modes:
        if n in d[m]:
            x=st(m,n); base=st('-',n)[0]
            print(f"   {m:22} med {x[0]:8.2f} ms  min {x[2]:8.2f} max {x[3]:8.2f} cv {x[1]:4.1f}%  ratio {x[0]/base if base else float('nan'):.3f}  alloc {statistics.median(mb[m][n]):7.1f} MB")
print(f"{'lowering':42} {'old':>6} {'cv%':>4} |" + ''.join(f" {m[:9]:>9} {'cv%':>4} {'skip':>4} |" for m in modes if m not in('-','trackonly')))
tot=defaultdict(float)
for n in names:
    o=st('-',n); tot['-']+=o[0]
    row=f"{n:42} {o[0]:6.2f} {o[1]:4.1f} |"
    for m in modes:
        if m in('-','trackonly'): continue
        x=st(m,n); tot[m]+=x[0]
        row+=f" {x[0]:9.2f} {x[1]:4.1f} {cnt[m].get(n,0):4} |"
    print(row)
print('SUM of ported', {k:round(v,1) for k,v in tot.items()})
for m in modes:
    other=sum(statistics.median(v) for n,v in d[m].items() if not n.startswith(('<','[')) and n not in names)
    print(m, 'other file phases sum', round(other,1), 'skipped phase runs', sum(cnt[m].values()))

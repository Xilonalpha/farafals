"""Specialize the two previous hash-checked public experiments, preserving the actual scorers."""
import sys,hashlib
from pathlib import Path
src=Path('research/hunter-completion-8d86')
out=Path(sys.argv[1])
def unique(s,old,new):
    if s.count(old)!=1: raise ValueError(old)
    return s.replace(old,new)
def pinned(file,digest):
    p=src/file
    if hashlib.sha256(p.read_bytes()).hexdigest()!=digest:raise ValueError(file)
    return p.read_text()
s=pinned('Pairs.kt','5cd32dfb655d1f8cc7214394cd1bc38fb759067792cdbfdf835f06c4a7c43fef')
s=unique(s,'private const val P=2.317','private var P=0.0')
s=unique(s,'const val H=2.4','const val H=2.2')
s=unique(s,'perform(a:Data,b:Data','perform(a:Data,extra:Data?,b:Data')
s=unique(s,'val label="$tic-$depth-$phase"','val label="$tic-$depth-"+(if(extra==null)"one" else "two")')
s=unique(s,'val ra=rows(a,truth,depth)','''val ra=rows(a,truth,depth)+(extra?.let{ rows(it,truth,depth) }?:emptyList())
    check(ra.zipWithNext().all {it.first.btjd<it.second.btjd})''')
s=unique(s,'    val rb=rows(b,truth,depth)','''    val seed=checkNotNull(fit.diagnosticBox)
    val shadow=HunterCoherentShadow.searchSingleDiscovery(ra,seed.periodDays,window.minimum,window.maximum,seed.durationHours/24)
    val rb=rows(b,truth,depth)''')
s=unique(s,'    val data=linkedMapOf("label"','''    shadow.best?.let {cases["coherent"]=review(it.periodDays,it.midTransitBtjd,it.durationDays*24,it.commonDepth)}
    val oracle=HunterShadowBox(P,truth,H/24,depth/1e6,0.0)
    val data=linkedMapOf("pInjected" to P,"shadow" to shadow,"oracleA" to HunterCoherentShadow.signedDepth(ra,oracle,0.0),
        "oracleB" to HunterCoherentShadow.signedDepth(rb,oracle,0.0),
        "oracleBEvents" to predictSector(rb,truth,P,H,depth/1e6),
        "bmid" to (rb.first().btjd+rb.last().btjd)/2,"label"''')
s=s[:s.index('    val pair=File("research/hunter-completion')] + '''    val groups=File("research/hunter-science-d3fd/public.txt").readLines().map{it.split(" ")}
        .groupBy{it[0].toLong()}.filterValues{it.size>=3}.toSortedMap().entries.toList()
    check(groups.size==7)
    val j=args[5].toInt()
    val group=groups[j]
    val list=group.value
    val a=readCurve(list.first());val extra=readCurve(list[1]);val b=readCurve(list.last())
    P=1.83+.173*j
    val phase=(.137+.211*j)%1.0
    for(d in listOf(0,50,100,150,250))for(e in listOf(null,extra)){
        perform(a,e,b,d,phase,group.key,out,abi)
    }
}
'''
(out/'Multiple.kt').write_text(s)
pinned('transfer.py','fdd3e73c9b1a06e6b36cd098af670aa52a2171bbe6f37d9829ae67da1859b7cc')
s=(out/'Transfer.kt').read_text()
s=unique(s,'            energy+=residual*residual','''            println("INNOV "+points[i].time+" "+residual+" "+variance+" "+points[i].error+" "+points[i].flux)
            energy+=residual*residual''')
i=s.index('        val observed=describe(b,noise)')
j=s.index('    fun execute(root:File)',i)
s=s[:i]+'''        println("HYPER "+noise.amplitude+" "+noise.correlationDays+" "+noise.jitter)
        println("SERIES A")
        println("METRIC "+describe(a,noise))
        println("SERIES B")
        println("METRIC "+describe(b,noise))
    }
''' +s[j:]
(out/'Innovations.kt').write_text(s)

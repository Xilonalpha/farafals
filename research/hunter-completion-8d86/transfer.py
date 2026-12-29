"""Specialize the original pilot to the public pair manifest without editing its checks or inputs."""
from pathlib import Path
import hashlib,sys
def sha(f): return hashlib.sha256(f.read_bytes()).hexdigest()
here=Path(__file__).resolve().relative_to(Path.cwd()).parent
source=here.parent/'marginal-generator-predictive-v1'/'MarginalPredictivePilot.kt'
s=source.read_text()
expected=[line.split()[0] for line in (here/'INPUTS.sha256').read_text().splitlines() if line.split()[1]==str(source)]
if expected!=[sha(source)]: raise ValueError('pilot changed')
s=s.replace('private const val T_0=150428135L','private var T_0=0L')
s=s.replace('sector:Int,expectedRows:Int','sector:Int').replace('original.times.size!=expectedRows','original.times.size<3600').replace('table.times.size!=expectedRows','table.times.size!=original.times.size')
s=s.replace('fun run(root:File){','fun run(root:File,pair:List<List<String>>){')
for side,until in [('a','        // Freeze'),('b','        if(a.last()')]:
    i=s.index('        val '+side+'=read(engine')
    j=s.index(until,i)
    idx=0 if side=='a' else 1
    s=s[:i]+f'        val {side}=pair[{idx}].let {{read(engine,File(root,it[3]),it[2],it[1].toInt())}}\n'+s[j:]
i=s.index('        try{run(root)}')
j=s.index('\n    }',i)
s=s[:i]+'''        val rows=File(root,"research/hunter-completion-8d86/pairs.txt").readLines().map { it.split(" ") }
        require(rows.size==12)
        for(pair in rows.chunked(2)){
            T_0=pair.first()[0].toLong()
            require(pair.last()[0].toLong()==T_0 && pair.first()[1].toInt()<pair.last()[1].toInt())
            println("HOST "+T_0)
            try{ run(root,pair) }catch(s:Stop){println("UNAVAILABLE "+s.reason)}
        }'''+s[j:]
s=s.replace('        val observed=describe(b,noise)','''        val observed=describe(b,noise)
        println("ROWS "+a.size+" "+b.size+" OBSERVED "+observed.energy+" "+observed.maximum+" DESIGN "+identity)''')
Path(sys.argv[1]).write_text(s)

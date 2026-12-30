from pathlib import Path
import hashlib
P=Path('HunterMonoReceipt.kt.original'); W=Path('HunterSurveyRunner.kt.original')
def blob(p):b=p.read_bytes();return hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()
assert blob(P)=='72b161e5001f7ce55ac1b6d8009db879cc23c4bc' and blob(W)=='ec79cc2cb5521edc1a6511ffb96ed6719671b0bb'
s=P.read_text().replace('import org.json.JSONObject','import org.json.JSONObject\nimport org.json.JSONArray',1)
pos=s.index('    fun event(')
method='''    /** All previously completed MONO_PRODUCT details are retained once, in
     * original order, at the end of the research-only mono lane. A partial
     * product traversal is never represented as a complete screen. */
    fun researchScreenDetail(requested: Int, products: JSONArray, events: JSONArray, complete: Boolean): JSONObject {
        fun count(o: JSONObject, field: String): Int {
            val n=o.get(field) as? Number ?: error("Invalid mono count: $field")
            val i=n.toInt();require(i>=0 && n.toDouble()==i.toDouble());return i
        }
        fun hash(value: String): String { require(value.matches(Regex("[0-9a-f]{64}")));return value }
        require(requested>0 && products.length()<=requested && if(complete) products.length()==requested else products.length()<requested)
        val seen=linkedMapOf<String,JSONObject>();val selected=linkedSetOf<String>()
        for(i in 0 until products.length()){
            val p=products.getJSONObject(i);val sha=hash(p.getString("sha256"));require(seen.put(sha,p)==null)
            val x=p.getJSONObject("researchMonoOperands");require(x.getString("schema")=="HUNTER_MONO_OPERANDS_V1")
            val outcome=x.getString("outcome");require(outcome==p.getString("dipScreenOutcome"))
            require(count(x,"inputRows")==count(p,"retainedCadences"));hash(x.getString("preparedSeriesSha256"))
            val usable=count(x,"usableRows");val tested=count(x,"testedCadences");val below=count(x,"belowThresholdCadences")
            require(usable<=count(x,"inputRows")&&tested<=usable&&below<=tested&&count(x,"nonfiniteStandardizedDeficits")<=tested)
            if(outcome in setOf("TOO_FEW_DISTINCT_CADENCES","INVALID_SCATTER","INVALID_CADENCE")){
                require(tested==0&&x.isNull("allGroups")&&x.isNull("qualifyingGroups")&&p.isNull("qualifyingThresholdGroups"))
            }else{
                require(tested==usable);hash(x.getString("groupRosterSha256"))
                val g=count(x,"allGroups");val q=count(x,"qualifyingGroups");val longest=count(x,"longestGroup")
                require(q<=g&&g<=below&&longest<=below&&count(p,"qualifyingThresholdGroups")==q)
                when(outcome){
                    "ZERO_QUALIFYING_GROUPS"->require(q==0)
                    "MULTIPLE_QUALIFYING_GROUPS"->require(q>=2)
                    "GROUP_UNBRACKETED_OR_OVERLONG"->require(q==1)
                    "SCREEN_DIP"->{require(q==1);selected.add(sha)}
                    else->error("Unknown mono outcome")
                }
            }
        }
        val eventShas=JSONArray();val eventSet=linkedSetOf<String>()
        for(i in 0 until events.length()){
            val e=events.getJSONObject(i);val sha=hash(e.getString("sha256"));val p=checkNotNull(seen[sha])
            require(eventSet.add(sha)&&e.getString("filename")==p.getString("filename")&&count(e,"sector")==count(p,"sector"));eventShas.put(sha)
        }
        require(eventSet==selected)
        return JSONObject().put("returnedProducts",products.length()).put("candidateDips",events.length())
            .put("researchMonoScope","OBSERVED_PRODUCT_PREFIX_NOT_CALIBRATED")
            .put("requestedProducts",requested).put("allRequestedProductsScreened",complete)
            .put("productReceipts",JSONArray(products.toString())).put("candidateDipProductShas",eventShas)
    }

'''
s=s[:pos]+method+s[pos:];Path('HunterMonoReceipt.kt').write_text(s)
w=W.read_text();a='''            if (one.data.first().btjd <= previousEnd || !hashes.add(one.digest))
                return Search(HunterStatus.of(Kind.OVERLAPPING))''';b='''            if (one.data.first().btjd <= previousEnd || !hashes.add(one.digest)) {
                if(state.researchCapture!=null)state.analysisTrace.note("MONO_SCREEN","SCREEN_INCOMPLETE_OVERLAPPING",
                    HunterMonoReceipt.researchScreenDetail(products.size,receipts,events,false),0)
                return Search(HunterStatus.of(Kind.OVERLAPPING))
            }''';assert w.count(a)==1;w=w.replace(a,b)
a='''        state.analysisTrace.note("MONO_SCREEN","SCREEN_RETURNED",JSONObject().put("returnedProducts",receipts.length()).put("candidateDips",events.length()),0)''';b='''        val screenDetail=if(state.researchCapture!=null)HunterMonoReceipt.researchScreenDetail(products.size,receipts,events,true)
            else JSONObject().put("returnedProducts",receipts.length()).put("candidateDips",events.length())
        state.analysisTrace.note("MONO_SCREEN","SCREEN_RETURNED",screenDetail,0)''';assert w.count(a)==1;w=w.replace(a,b);Path('HunterSurveyRunner.kt').write_text(w)

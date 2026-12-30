// Local typed numeric JSON value sink only; never Android runtime or production code.
package org.json
private fun quote(s:String):String="\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t")+"\""
private fun encode(v:Any?):String=when{
 v==null||v===JSONObject.NULL -> "null"
 v is String -> quote(v)
 v is Number||v is Boolean -> v.toString()
 v is JSONObject||v is JSONArray -> v.toString()
 else -> error("Unsupported value")
}
class JSONObject {
 companion object { val NULL=Any() }
 private val values=linkedMapOf<String,Any?>()
 fun put(key:String,value:Any?):JSONObject { values[key]=value;return this }
 override fun toString():String=values.entries.joinToString(",","{","}"){quote(it.key)+":"+encode(it.value)}
}
class JSONArray(items:Collection<*> = emptyList<Any>()) {
 private val values=items.toMutableList()
 fun put(value:Any?):JSONArray {values.add(value);return this}
 override fun toString():String=values.joinToString(",","[","]"){encode(it)}
}

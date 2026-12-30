// Local numerical observation adapter only. Not a substitute for Android JSON,
// not part of the application, not used to serialize scientific values.
package org.json
class JSONObject {
    companion object { val NULL=Any() }
    private val values=linkedMapOf<String,Any?>()
    fun put(key:String,value:Any?):JSONObject { values[key]=value;return this }
    fun get(key:String):Any?=values.getValue(key)
}
class JSONArray(items:Collection<*> = emptyList<Any>()) {
    private val values=items.toMutableList()
    fun put(value:Any?):JSONArray { values.add(value);return this }
    fun length():Int=values.size
    fun get(index:Int):Any?=values[index]
}

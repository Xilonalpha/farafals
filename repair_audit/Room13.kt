package androidx.room
annotation class Entity(val tableName:String, val indices:Array<Index> = [])
annotation class Index(val value:Array<String>, val name:String)
annotation class PrimaryKey

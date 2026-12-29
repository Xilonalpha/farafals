import com.synthesis.data.local.dao.*
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import com.synthesis.data.repository.SynthesizedResearchRepository
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.ResultSet
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
typealias Row = SynthesizedResearchEntity

class JdbcDao(private val url: String, path: String) : SynthesizedResearchDao {
    private val source = java.io.File(path).readText()
    private val statements = Regex("@Query\\(\\s*(\"\"\"[\\s\\S]*?\"\"\"|\"[^\"\\n]*\")\\)\\s+(?:suspend\\s+)?fun\\s+(\\w+)")
        .findAll(source).associate { it.groupValues[2] to it.groupValues[1].trim('"') }
    private fun <T> exec(name:String, params:Map<String,Any?>, body:(java.sql.PreparedStatement)->T):T {
        val variables = mutableListOf<String>()
        val sql = Regex(":([a-zA-Z]\\w*)").replace(statements.getValue(name)) { variables += it.groupValues[1]; "?" }
        return DriverManager.getConnection(url).use { db ->
            db.createStatement().use { it.execute("PRAGMA busy_timeout=10000") }
            db.prepareStatement(sql).use { st ->
                variables.forEachIndexed { i,k -> st.setObject(i+1,params.getValue(k)) }
                body(st)
            }
        }
    }
    private fun row(r:ResultSet): Row = Row(r.getString("id"), r.getString("title"), r.getString("targetName"), r.getString("researchCategory"),
        r.getString("summary"), r.getString("synthesizedDataJson"), r.getFloat("confidenceScore"), r.getInt("sourceCount"),
        r.getString("observerNotes"), r.getLong("timestamp"), r.getBoolean("isVerified"), r.getBoolean("isBookmarked"))
    override fun observeArchiveCount() = flow { emit(exec("observeArchiveCount", emptyMap()) { st -> st.executeQuery().use { it.next(); it.getLong(1) } }) }
    override fun getResearchById(id:String) = flow { emit(exec("getResearchById", mapOf("id" to id)) { st -> st.executeQuery().use { if (it.next()) row(it) else null } }) }
    override suspend fun countScope(category:String?,bookmarkedOnly:Boolean) = exec("countScope", mapOf("category" to category,"bookmarkedOnly" to if (bookmarkedOnly) 1 else 0)) { st ->
        st.executeQuery().use { it.next(); it.getLong(1) }
    }
    override suspend fun unsearchedPage(category:String?,bookmarkedOnly:Boolean,limit:Int,offset:Long) =
        exec("unsearchedPage", mapOf("category" to category,"bookmarkedOnly" to if (bookmarkedOnly) 1 else 0,"limit" to limit,"offset" to offset)) { st ->
            st.executeQuery().use { rs -> buildList { while (rs.next()) add(row(rs)) } }
        }
    override suspend fun searchChunk(category:String?,bookmarkedOnly:Boolean,lastTime:Long?,lastId:String?) =
        exec("searchChunk", mapOf("category" to category,"bookmarkedOnly" to if (bookmarkedOnly) 1 else 0,"lastTime" to lastTime,"lastId" to lastId)) { st ->
            st.executeQuery().use { rs ->
                buildList { while (rs.next()) add(ResearchSearchText(rs.getString("id"),rs.getLong("timestamp"),rs.getString("title"),rs.getString("targetName"),rs.getString("summary"))) }
                    .also { check(it.size <= 96) }
            }
        }
    override suspend fun loadSelectedPage(ids: List<String>):List<Row> {
        check(ids.size <= 40)
        val sql = statements.getValue("loadSelectedPage").replace(":ids", List(ids.size) { "?" }.joinToString(","))
        return DriverManager.getConnection(url).use { conn ->
            conn.prepareStatement(sql).use { st -> ids.forEachIndexed { i,v -> st.setString(i+1,v) }; st.executeQuery().use { rs ->
                buildList { while (rs.next()) add(row(rs)) }
            } }
        }
    }
    override suspend fun insertResearch(research:Row) = error("not used")
    override suspend fun insertAll(researchList:List<Row>) = error("not used")
    override suspend fun updateResearch(research:Row) = error("not used")
    override suspend fun toggleBookmark(id:String) = exec("toggleBookmark",mapOf("id" to id)){ it.executeUpdate() }
    override suspend fun deleteResearch(research:Row) = error("not used")
    override suspend fun deleteResearchById(id:String) = error("not used")
    override suspend fun clearAllResearch() = error("not used")
}

fun main(args:Array<String>) = runBlocking {
    val directory = Files.createTempDirectory("archive-proof")
    val url="jdbc:sqlite:${directory.resolve("archive.db")}"
    val n = 2041
    try {
        DriverManager.getConnection(url).use { conn ->
            conn.createStatement().use {
                it.execute("PRAGMA journal_mode=WAL")
                it.execute("""CREATE TABLE synthesized_research (id TEXT NOT NULL PRIMARY KEY,title TEXT NOT NULL,targetName TEXT NOT NULL,
                    researchCategory TEXT NOT NULL,summary TEXT NOT NULL,synthesizedDataJson TEXT NOT NULL,confidenceScore REAL NOT NULL,
                    sourceCount INTEGER NOT NULL,observerNotes TEXT NOT NULL,timestamp INTEGER NOT NULL,isVerified INTEGER NOT NULL,isBookmarked INTEGER NOT NULL)""")
            }
            conn.autoCommit=false
            conn.prepareStatement("""INSERT INTO synthesized_research VALUES (?, ?, ?, 'EXOPLANET', ?, ?, 0, 0, '', 42, 0, 0)""").use { st ->
                for(i in 1..n) {
                    st.setString(1,"row-%05d".format(java.util.Locale.ROOT,i))
                    st.setString(2,if(i==1) "précision" else if(i%11==0) "Q% marker" else "Other")
                    st.setString(3,if(i==2) "TIC_001" else "")
                    st.setString(4,if(i==1) "ȘTIINȚĂ \\ analysis" else "")
                    st.setString(5,"x".repeat(4_000))
                    st.addBatch()
                }
                check(st.executeBatch().size == n)
            }
            conn.commit()
        }
        val repo = SynthesizedResearchRepository(JdbcDao(url,args.single()))
        suspend fun page(q:String,n:Long=0) = repo.readArchivePage(q,"exoplanet",false,n)
        check(page("PRÉCISION").rows.single().id == "row-00001")
        check(page("știință").rows.single().id == "row-00001")
        check(page("\\").totalMatches == 1L)
        check(page("_").rows.single().id == "row-00002")
        check(page("%_").totalMatches == 0L)
        check(page("",51).rows.single().id == "row-00001")
        val expected = (1..n).filter { it%11==0 }.reversed().map { "row-%05d".format(java.util.Locale.ROOT,it) }
        val recorded=ArrayList<String>()
        var p=0L
        while(true){
            val result=page("q%",p)
            check(result.totalMatches == expected.size.toLong() && result.rows.all{it.synthesizedDataJson.length == 4000})
            recorded += result.rows.map { it.id }
            if(!result.hasNext) break
            p++
        }
        check(recorded==expected)
        check(page("q%",Long.MAX_VALUE).index == p)
        check((1..101).map {async(Dispatchers.IO){repo.toggleBookmark("row-00001")}}.awaitAll().all{it})
        check(repo.readArchivePage("", null,true,0).rows.single().id=="row-00001")
        check(repo.toggleBookmark("row-00001"))
        check(repo.readArchivePage("",null,true,0).totalMatches==0L)
        check(!repo.toggleBookmark("missing"))
        println("Archive SQL + Kotlin replay PASS. SQLite 2041 documents, ${expected.size} exact ordered matches, 101 concurrent bookmark flips, 40 visible documents and 96 text projections per read, Unicode + wildcard literals")
    } finally { directory.toFile().deleteRecursively() }
    Unit
}

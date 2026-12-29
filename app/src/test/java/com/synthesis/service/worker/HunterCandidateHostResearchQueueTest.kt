package com.synthesis.service.worker

import com.synthesis.engine.xilon.HunterSectorPair
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Synthetic custody fixtures only. No astronomical data or FAP claims. */
class HunterCandidateHostResearchQueueTest {
    @get:Rule val folder = TemporaryFolder()
    private val abi = "a".repeat(64)
    private val pair = HunterSectorPair.SOUTH_97_98
    private val entries = listOf(
        HunterCandidateHostPlanEntry(101, pair, "b".repeat(64), 1000),
        HunterCandidateHostPlanEntry(102, pair, "c".repeat(64), 2000),
    )
    private fun plan(e: List<HunterCandidateHostPlanEntry> = entries) =
        HunterCandidateHostQueuePlan(e, abi, HunterCandidateHostQueuePlan.fingerprint(e, abi))

    @Test fun orderAuthorizationNativeAbiAndCapacityAreBound() {
        val p = plan()
        assertNotEquals(p.sha256, plan(entries.reversed()).sha256)
        assertNotEquals(p.sha256, plan(listOf(entries[0].copy(cap=1001), entries[1])).sha256)
        assertNotEquals(p.sha256, plan(listOf(entries[0].copy(authorizationSha256="d".repeat(64)), entries[1])).sha256)
        val otherPair = HunterSectorPair.entries.first { it != pair }
        assertNotEquals(p.sha256, plan(listOf(entries[0].copy(pair=otherPair), entries[1])).sha256)
        assertNotEquals(p.sha256, HunterCandidateHostQueuePlan.fingerprint(entries,"e".repeat(64)))
        assertNotEquals(p.subplan(0),p.subplan(1))
        assertThrows(IllegalArgumentException::class.java) { HunterCandidateHostQueuePlan(entries.reversed(),abi,p.sha256) }
        assertThrows(IllegalArgumentException::class.java) { HunterCandidateHostQueuePlan.fingerprint(listOf(entries[0],entries[0]),abi) }
    }

    @Test fun journalDoesNotAdvanceBeforeVerifiedManifestAndResumesWithoutSkipping() {
        val p=plan(); val f=folder.newFile("queue"); assertTrue(f.delete())
        var j=HunterCandidateHostQueueJournal(f,p)
        val verified = mutableMapOf<String,String>()
        val verify: (HunterCandidateHostPlanEntry,String,String)->Unit = { e,sub,sha ->
            require(sub == p.subplan(entries.indexOf(e)) && verified[sub] == sha)
        }
        val empty=j.load(verify);assertTrue(empty.isEmpty())
        val first="1".repeat(64); val second="2".repeat(64)
        assertThrows(IllegalArgumentException::class.java) { j.append(empty,first,verify) }
        assertTrue(j.load(verify).isEmpty())
        verified[p.subplan(0)]=first
        // A crash after custody but before append leaves the same first entry pending;
        // reopening the journal must not silently skip that entry.
        j=HunterCandidateHostQueueJournal(f,p);assertTrue(j.load(verify).isEmpty())
        j.append(empty,first,verify)
        j=HunterCandidateHostQueueJournal(f,p)
        val one=j.load(verify);assertEquals(1,one.size);assertEquals(p.subplan(0),one.single().subplan)
        assertThrows(IllegalArgumentException::class.java) { j.append(empty,first,verify) }
        assertThrows(IllegalArgumentException::class.java) { j.append(one,second,verify) }
        verified[p.subplan(1)]=second;j.append(one,second,verify)
        assertEquals(2,HunterCandidateHostQueueJournal(f,p).load(verify).size)
        // A changed retained manifest is a hard stop, not an accepted completed row.
        verified[p.subplan(0)]="3".repeat(64)
        assertThrows(IllegalArgumentException::class.java) { j.load(verify) }
    }

    @Test fun corruptJournalAndChangedPlanFailClosed() {
        val p=plan();val f=folder.newFile("queue2");assertTrue(f.delete());val j=HunterCandidateHostQueueJournal(f,p)
        val sha="4".repeat(64);val verify: (HunterCandidateHostPlanEntry,String,String)->Unit={ _,_,v->require(v==sha) }
        j.append(emptyList(),sha,verify)
        assertThrows(IllegalArgumentException::class.java) { HunterCandidateHostQueueJournal(f,plan(entries.reversed())).load(verify) }
        val bytes=f.readBytes();bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte();f.writeBytes(bytes)
        assertThrows(IllegalArgumentException::class.java) { j.load(verify) }
    }
}

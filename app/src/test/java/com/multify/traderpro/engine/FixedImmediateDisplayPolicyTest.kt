package com.multify.traderpro.engine
import org.junit.Assert.*
import org.junit.Test
class FixedImmediateDisplayPolicyTest {
    private val p=FixedImmediateDisplayPolicy
    private val day="2026-12-16"
    private val row=FixedImmediateDisplayPolicy.Row(day,"ABC",1000L,300.0,2000L)
    @Test fun primaryOnlyAndPriceBand(){
        assertTrue(p.eligible("PRIMARY",true,true,300.0))
        assertFalse(p.eligible("SECONDARY",true,true,300.0))
        assertFalse(p.eligible("PRIMARY",false,true,300.0))
        assertFalse(p.eligible("PRIMARY",true,false,300.0))
        assertFalse(p.eligible("PRIMARY",true,true,200.0))
        assertFalse(p.eligible("PRIMARY",true,true,5000.0))
        assertFalse(p.eligible("PRIMARY",true,true,null))
    }
    @Test fun noStaleOrDuplicateOrDisconnectedDisplay(){
        assertEquals(listOf(row),p.visible(listOf(row),day,3000L,true,true,true,emptySet()))
        assertTrue(p.visible(listOf(row),day,3000L,true,true,true,setOf("ABC" to 1000L)).isEmpty())
        assertTrue(p.visible(listOf(row),day,3000L,false,true,true,emptySet()).isEmpty())
        assertTrue(p.visible(listOf(row),day,3000L,true,false,true,emptySet()).isEmpty())
        assertTrue(p.visible(listOf(row),day,3000L,true,true,false,emptySet()).isEmpty())
        assertTrue(p.visible(listOf(row),day,182001L,true,true,true,emptySet()).isEmpty())
        assertTrue(p.visible(listOf(row),"2026-12-17",3000L,true,true,true,emptySet()).isEmpty())
    }
    @Test fun officialDisplayFirst(){
        val confirmed=row.copy(symbol="XYZ",confirmed=true)
        assertEquals(listOf(confirmed,row),p.visible(listOf(row,confirmed),day,3000L,true,true,true,emptySet()))
    }
}

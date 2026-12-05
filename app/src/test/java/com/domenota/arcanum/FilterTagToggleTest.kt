package com.domenota.arcanum
import org.junit.Assert.*
import org.junit.Test
class FilterTagToggleTest {
    @Test fun directIncludeAndExcludeAreMutuallyExclusive() {
        var state=toggleFilterTag("tag",setOf("other"),emptySet(),false)
        assertEquals(setOf("tag","other") to emptySet<String>(),state)
        state=toggleFilterTag("tag",state.first,state.second,true)
        assertEquals(setOf("other") to setOf("tag"),state)
        state=toggleFilterTag("tag",state.first,state.second,false)
        assertEquals(setOf("tag","other") to emptySet<String>(),state)
        state=toggleFilterTag("tag",state.first,state.second,false)
        assertEquals(setOf("other") to emptySet<String>(),state)
        state=toggleFilterTag("tag",state.first,state.second,true)
        state=toggleFilterTag("tag",state.first,state.second,true)
        assertEquals(setOf("other") to emptySet<String>(),state)
    }
}

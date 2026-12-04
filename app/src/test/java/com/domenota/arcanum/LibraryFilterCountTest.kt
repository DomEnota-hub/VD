package com.domenota.arcanum

import com.domenota.arcanum.database.LibraryQuery
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFilterCountTest {
    @Test fun fixedDirectoryContextIsNotAnAdditionalFilter() {
        assertEquals(0,LibraryQuery(tagId="tag").additionalFilterCount(fixedTag="tag"))
        assertEquals(0,LibraryQuery(personId="person",personLinks="DERIVED").additionalFilterCount(fixedPerson="person"))
        assertEquals(0,LibraryQuery(withoutCategory=true).additionalFilterCount(fixedWithoutCategory=true))
    }
    @Test fun actualUserFiltersRemainCounted() {
        val query=LibraryQuery(tagId="tag",collectionId="collection",onlyFavorite=true,includePeople=setOf("person"))
        assertEquals(3,query.additionalFilterCount(fixedTag="tag"))
        assertEquals(4,query.filterCount())
        assertEquals("tag",query.tagId)
    }
}

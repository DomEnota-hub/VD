package com.domenota.arcanum.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MaterialUrlReplacementTest {
    @Test fun exactHostPreservesEachIdAndRawSuffix() {
        val rule = MaterialUrlReplacement("old.example", replacement = "new.example")
        assertEquals("HTTPS://new.example:8443/media/A%2Fb?x=old.example&id=11#old.example",
            rule.replace("HTTPS://OLD.example:8443/media/A%2Fb?x=old.example&id=11#old.example"))
        assertEquals("new.example/media/22", rule.replace("old.example/media/22"))
        assertNull(rule.replace("https://another.example/old.example?id=33"))
        assertNull(rule.replace("https://sub.old.example/media/44"))
        assertNull(rule.replace(""))
        assertNull(rule.replace("https://old.example@another.example/media/55"))
    }

    @Test fun pathPrefixRespectsComponentBoundaryAndPreservesQueryAndFragment() {
        val rule = MaterialUrlReplacement("old.example", "/archive", "/records", UrlReplacementMode.PATH_PREFIX)
        assertEquals("https://old.example/records/AB-19?v=/archive#page-2",
            rule.replace("https://old.example/archive/AB-19?v=/archive#page-2"))
        assertNull(rule.replace("https://old.example/archived/AB-19"))
        assertNull(rule.replace("https://another.example/archive/AB-19"))
    }

    @Test fun rejectsInvalidReplacementAndMalformedSource() {
        assertNull(MaterialUrlReplacement("old.example", replacement = "new.example/path").replace("old.example/file/18"))
        assertNull(MaterialUrlReplacement("old.example", replacement = "new.example").replace("https://old.example/bad%"))
        assertNull(MaterialUrlReplacement("old.example", replacement = "").replace("old.example/file/18"))
        assertNull(MaterialUrlReplacement("ftp", replacement = "new.example").replace("ftp://old.example/file/18"))
    }
}

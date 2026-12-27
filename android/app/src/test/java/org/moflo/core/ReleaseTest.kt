package org.moflo.core

import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    private fun answer(tag: String, vararg files: String) = """{"tag_name":"$tag","html_url":"https://ailleurs.example","assets":[${files.joinToString(",") { """{"name":"$it"}""" }}]}"""

    @Test fun ordersVersionsByNumber() {
        assertTrue(Release.newer("0.10.0", "0.9.9")); assertTrue(Release.newer("1.0.0", "0.99.99"))
        assertFalse(Release.newer("0.1.0", "0.1.0")); assertFalse(Release.newer("0.1.0", "0.2.0"))
        assertFalse(Release.newer("n'importe quoi", "0.1.0")); assertFalse(Release.newer("0.2.0-rc1", "0.1.0"))
    }

    @Test fun keepsOnlyAPublishedAndWellFormedVersion() {
        assertEquals("0.2.0", Release.read(answer("v0.2.0", "moflo_0.2.0.sha256", "moflo_0.2.0.apk")))
        assertNull(Release.read(answer("v0.2.0", "moflo_0.2.0.sha256")))
        assertNull(Release.read(answer("v0.2.0/../../x", "moflo_0.2.0/../../x.apk")))
        assertNull(Release.read("""{"message":"Not Found"}""")); assertNull(Release.read("<html>"))
    }

    @Test fun downloadsFromTheProjectOnly() =
        assertEquals("https://github.com/Bornholm/moflo/releases/download/v0.2.0/moflo_0.2.0.apk", Release.download("0.2.0"))
}

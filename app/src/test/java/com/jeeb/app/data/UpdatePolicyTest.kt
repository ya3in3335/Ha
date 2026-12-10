package com.jeeb.app.data

import com.jeeb.app.update.UpdatePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatePolicyTest {
    private val manifest = """{"versionCode":5,"versionName":"1.4.0","apkUrl":"https://example.com/a.apk","notes":["x"],"extra":1}"""

    @Test fun parsesManifestAndIgnoresUnknownKeys() {
        val info = UpdatePolicy.parse(manifest)!!
        assertEquals(5, info.versionCode)
        assertEquals("1.4.0", info.versionName)
        assertEquals(listOf("x"), info.notes)
        assertTrue(info.force)
    }

    @Test fun rejectsBrokenOrUnsafeManifests() {
        assertNull(UpdatePolicy.parse("not json"))
        assertNull(UpdatePolicy.parse("""{"versionCode":5,"apkUrl":"http://insecure/a.apk"}"""))
        assertNull(UpdatePolicy.parse("""{"versionCode":0,"apkUrl":"https://e.com/a.apk"}"""))
    }

    @Test fun requiredOnlyForNewerVersions() {
        val info = UpdatePolicy.parse(manifest)
        assertTrue(UpdatePolicy.isRequired(info, 4))
        assertFalse(UpdatePolicy.isRequired(info, 5))
        assertFalse(UpdatePolicy.isRequired(info, 6))
        assertFalse(UpdatePolicy.isRequired(null, 1))
        assertFalse(UpdatePolicy.isRequired(info!!.copy(force = false), 4))
    }
}

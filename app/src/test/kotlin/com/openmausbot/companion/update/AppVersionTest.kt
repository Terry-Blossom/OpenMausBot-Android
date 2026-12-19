package com.openmausbot.companion.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppVersionTest {

    @Test
    fun `parses the version shapes release tags use`() {
        assertEquals(AppVersion(0, 11, 31), AppVersion.parse("v0.11.31"))
        assertEquals(AppVersion(0, 11, 31), AppVersion.parse("0.11.31"))
        assertEquals(AppVersion(0, 11, 31), AppVersion.parse("V0.11.31"))
        assertEquals(AppVersion(0, 11, 30), AppVersion.parse("  v0.11.30  "))
        assertEquals("0.11.31", AppVersion.parse("v0.11.31")!!.display())
        assertEquals(11, AppVersion.parse("v0.11.31")!!.minor)
        assertEquals(31, AppVersion.parse("v0.11.31")!!.patch)
    }

    @Test
    fun `keeps pre-release and build suffixes without letting build metadata affect order`() {
        val candidate = AppVersion.parse("v0.11.31-rc.1")!!
        assertEquals("0.11.31-rc.1", candidate.display())
        assertTrue(candidate.isPreRelease)
        assertEquals("rc.1", candidate.preRelease)

        val built = AppVersion.parse("0.11.31-rc.1+build.7")!!
        assertEquals(candidate, built)

        val plain = AppVersion.parse("0.11.31")!!
        assertFalse(plain.isPreRelease)
        assertNull(plain.preRelease)
    }

    @Test
    fun `rejects anything that is not major minor patch`() {
        for (raw in listOf(
            "",
            "   ",
            "1",
            "1.2",
            "1.2.3.4",
            "v1.2.x",
            "release-1.2.3",
            "1.2.3-",
            "1.2.3 junk",
            "9999999999.0.0",
            "nightly",
        )) {
            assertNull(AppVersion.parse(raw), "expected \"$raw\" to be rejected")
        }
    }

    @Test
    fun `orders numeric parts before anything else`() {
        assertTrue(AppVersion.parse("0.11.30")!! < AppVersion.parse("0.11.31")!!)
        assertTrue(AppVersion.parse("0.9.9")!! < AppVersion.parse("0.10.0")!!)
        assertTrue(AppVersion.parse("1.0.0")!! > AppVersion.parse("0.99.99")!!)
        assertEquals(0, AppVersion.parse("v0.11.30")!!.compareTo(AppVersion.parse("0.11.30")!!))
    }

    @Test
    fun `a pre-release of the same core ranks below the final release`() {
        val final = AppVersion.parse("v0.11.31")!!
        val candidate = AppVersion.parse("v0.11.31-rc.1")!!
        assertTrue(candidate < final)
        assertTrue(final > candidate)
        // ... but a pre-release of a newer core still outranks an older final.
        assertTrue(candidate > AppVersion.parse("v0.11.30")!!)
    }

    @Test
    fun `installed preview suffixes parse and stay below the final release of the same core`() {
        val preview = AppVersion.parse("0.11.30-threads-preview")!!
        assertEquals(0, preview.major)
        assertEquals(11, preview.minor)
        assertEquals(30, preview.patch)
        assertEquals("threads-preview", preview.preRelease)
        assertEquals("0.11.30-threads-preview", preview.display())
        assertTrue(preview < AppVersion.parse("0.11.30")!!)
    }
}

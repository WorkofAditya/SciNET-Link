package com.workofaditya.scinet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {
    @Test
    fun higherPatchVersionIsNewer() {
        assertTrue(AppUpdateManager.isNewerVersion("0.4.1", "0.4.0"))
    }

    @Test
    fun higherMinorVersionIsNewer() {
        assertTrue(AppUpdateManager.isNewerVersion("0.5.0", "0.4.9"))
    }

    @Test
    fun lowerVersionIsNotNewer() {
        assertFalse(AppUpdateManager.isNewerVersion("0.4.0", "0.4.1"))
    }

    @Test
    fun equalVersionIsNotNewer() {
        assertFalse(AppUpdateManager.isNewerVersion("v0.4.0", "0.4.0"))
    }

    @Test
    fun stableReleaseIsNewerThanPrerelease() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0", "1.0.0-rc.1"))
    }

    @Test
    fun prereleaseIsNotNewerThanStableRelease() {
        assertFalse(AppUpdateManager.isNewerVersion("1.0.0-beta.2", "1.0.0"))
    }

    @Test
    fun largerPrereleaseIdentifierIsNewer() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.0-beta.2", "1.0.0-beta.1"))
    }

    @Test
    fun invalidVersionIsNeverNewer() {
        assertFalse(AppUpdateManager.isNewerVersion("latest", "0.4.0"))
    }
}

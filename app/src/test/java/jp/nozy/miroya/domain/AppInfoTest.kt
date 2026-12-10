package jp.nozy.miroya.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AppInfoTest {
    @Test
    fun versionLabel_joinsNameAndVersion() {
        assertEquals("みろや 0.1.0", AppInfo.versionLabel("みろや", "0.1.0"))
    }

    @Test
    fun versionLabel_returnsNameWhenVersionIsBlank() {
        assertEquals("みろや", AppInfo.versionLabel("みろや", ""))
        assertEquals("みろや", AppInfo.versionLabel("みろや", "   "))
    }

    @Test
    fun versionLabel_trimsBothParts() {
        assertEquals("みろや 1.2.3", AppInfo.versionLabel(" みろや ", " 1.2.3 "))
    }
}

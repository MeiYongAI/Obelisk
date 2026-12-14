package com.mitahv.mobile

import com.mitahv.mobile.model.AppLanguage
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    /** Verify numeric ordering and reject unsupported tags. No parameters. @return Unit. Callers: JUnit. */
    @Test fun releases() {
        assertEquals(true, newerVersion("v0.10.2", "0.9.11"))
        assertEquals(false, newerVersion("1.0.1", "1.0.1+11"))
        assertEquals(false, newerVersion("0.11.12", "1.0.0"))
        assertNull(newerVersion("v2.0.0-rc1", "1.0.0"))
        assertNull(newerVersion("v1.0.0/../x", "1.0.0"))
    }

    /** Verify date tags across the initial release and calendar boundaries. No parameters. @return Unit. Callers: JUnit. */
    @Test fun calendarReleases() {
        assertEquals(true, newerVersion("v2026.12.14", "0.1.0"))
        assertEquals(false, newerVersion("v2026.12.14", "2026.12.14"))
        assertEquals(true, newerVersion("v2026.12.15", "2026.12.14"))
        assertEquals(true, newerVersion("v2027.01.01", "2026.12.31"))
        assertEquals(false, newerVersion("v2027.09.30", "2027.10.01"))
    }

    /** Verify region and script aware locale selection. No parameters. @return Unit. Callers: JUnit. */
    @Test fun languages() {
        assertEquals(AppLanguage.System, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SimplifiedChinese, AppLanguage.fromTag("zh-Hans-CN"))
        assertEquals(AppLanguage.Taiwan, AppLanguage.fromTag("zh-Hant"))
        assertEquals(AppLanguage.HongKong, AppLanguage.fromTag("zh-Hant-HK"))
        assertEquals(AppLanguage.Japanese, AppLanguage.fromTag("ja-JP"))
        assertEquals(AppLanguage.Korean, AppLanguage.fromTag("ko-KR"))
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromTag(it.tag)) }
    }
}

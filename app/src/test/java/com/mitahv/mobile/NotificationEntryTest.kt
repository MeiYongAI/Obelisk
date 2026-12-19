package com.mitahv.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationEntryTest {
    /** 拒绝后再次进入游戏不重复申请。无参数。@return Unit。Callers: JUnit。 */
    @Test fun denialSurvivesReentry() {
        var handled = false
        var requests = 0
        repeat(2) {
            handleNotificationEntry(handled, false, { handled = true }) {
                assertTrue(handled)
                requests++
            }
        }
        assertEquals(1, requests)
    }

    /** 已授权的安装即使稍后在系统撤销权限，也不自动申请。无参数。@return Unit。Callers: JUnit。 */
    @Test fun systemRevocationIsRespected() {
        var handled = false
        for (granted in listOf(true, false)) {
            handleNotificationEntry(handled, granted, { handled = true }) { error("Unexpected request") }
        }
        assertTrue(handled)
    }
}

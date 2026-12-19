package com.mitahv.mobile

import com.mitahv.mobile.data.BazaarSectionsParser
import com.mitahv.mobile.model.*
import org.junit.Assert.*
import org.junit.Test

class MailSnapshotTest {
    private val world = HvWorld.Persistent
    private val url = HvRoute.MoogleMail.url(world).newBuilder().setQueryParameter("filter", "inbox").build()
    private val inbox = requireNotNull(BazaarSectionsParser.parse(
        javaClass.getResource("/mail-completion/inbox-after-recall.html")!!.readText(), HvRoute.MoogleMail, world, url).mail)
    private val first = MailSnapshot(emptySet(), false, emptySet()).merge(inbox, null)

    /** Initial sync, repeats and rereads stay silent. No parameters. @return Unit. Callers: JUnit. */
    @Test fun notifyOnlyNewIds() {
        assertEquals("1", first.label)
        assertTrue(first.arrivals(null).isEmpty())
        val more = inbox.copy(rows = inbox.rows + inbox.rows.first().copy(id = "1002"))
        val next = first.merge(more, null)
        assertEquals(setOf("1002"), next.arrivals(first))
        assertTrue(next.merge(more, null).arrivals(next).isEmpty())
        val read = next.merge(inbox.copy(mode = MailViewMode.Detail), "1002")
        assertEquals("1", read.label)
        assertTrue(read.merge(more, null).arrivals(read).isEmpty())
    }

    /** Never clear unrelated inbox state from other folders. No parameters. @return Unit. Callers: JUnit. */
    @Test fun protectOtherFoldersAndConfirmRead() {
        val id = inbox.rows.first().id
        assertEquals(first, first.merge(inbox.copy(folder = "sent", mode = MailViewMode.Detail), id))
        assertEquals(first, first.merge(inbox.copy(folder = "read", rows = emptyList()), null))
        assertNull(first.merge(inbox.copy(mode = MailViewMode.Detail), id).label)
        assertNull(first.merge(inbox.copy(rows = emptyList()), null).label)
    }

    /** Older unread rows survive pagination until a complete refresh. No parameters. @return Unit. Callers: JUnit. */
    @Test fun partialPageIsALowerBound() {
        val page = inbox.copy(nextPage = inbox.listAction, rows = listOf(inbox.rows.first().copy(id = "1010")))
        val partial = first.merge(page, null)
        assertEquals("2+", partial.label)
        assertEquals(setOf("1010"), partial.arrivals(first))
        assertEquals("1", partial.merge(inbox, null).label)
    }
}

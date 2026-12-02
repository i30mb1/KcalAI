package n7.kcalai.walk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TreadmillLinkTest {

    private class FakeConnection(var rearms: Boolean = true) : TreadmillConnection {
        override var connected = false
        var reconnects = 0
        var closed = false
        lateinit var down: () -> Unit

        override fun reconnect(): Boolean {
            reconnects++
            return rearms
        }

        override fun close() {
            closed = true
        }
    }

    private val opened = mutableListOf<FakeConnection>()
    private var address: String? = "54:50:00:2F:F2:AF"
    private var opens: () -> FakeConnection? = { FakeConnection() }
    private var gone = 0

    private val link = TreadmillLink(
        address = { address },
        open = { _, down -> opens()?.also { it.down = down; opened += it } },
        onGone = { gone++ },
    )

    @Test
    fun `без выбранной дорожки не подключается`() {
        address = null
        link.appeared()
        assertTrue(opened.isEmpty())
    }

    @Test
    fun `дорожка рядом второй раз — подключение одно`() {
        link.appeared()
        opened.single().connected = true
        link.appeared()
        assertEquals(1, opened.size)
        assertEquals(0, opened.single().reconnects)
    }

    // Система второй раз о той же дорожке не скажет: оборвалась связь или не удалась первая попытка —
    // связь не забывается, а ждёт дорожку сама.
    @Test
    fun `обрыв связи — ждать дорожку снова, а не забывать`() {
        link.appeared()
        val first = opened.single()
        first.connected = true
        first.connected = false
        first.down()
        assertEquals(1, gone)
        assertEquals(1, first.reconnects)
        assertEquals(false, first.closed)
        link.appeared()
        assertEquals(1, opened.size)
    }

    @Test
    fun `дорожка рядом, а связи нет — подтолкнуть ту же связь`() {
        link.appeared()
        link.appeared()
        assertEquals(1, opened.size)
        assertEquals(1, opened.single().reconnects)
    }

    // Bluetooth выключали: старую связь уже не поднять — закрыть, следующая встреча откроет новую.
    @Test
    fun `связь не поднимается — закрыть и открыть заново`() {
        link.appeared()
        val first = opened.single()
        first.rearms = false
        first.down()
        assertTrue(first.closed)
        link.appeared()
        assertEquals(2, opened.size)
    }

    @Test
    fun `не открылась — следующая встреча пробует снова`() {
        opens = { null }
        link.appeared()
        opens = { FakeConnection() }
        link.appeared()
        assertEquals(1, opened.size)
    }

    // Дорожку забыли: связь закрыть — она не должна ждать забытую дорожку и подключаться к ней.
    @Test
    fun `забыть — связь закрыта, дорожки нет на связи`() {
        link.appeared()
        val first = opened.single()
        link.forget()
        assertTrue(first.closed)
        assertEquals(1, gone)
        address = null
        link.appeared()
        assertEquals(1, opened.size)
    }
}

package n7.kcalai.nearby

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import platform.posix.AF_INET
import platform.posix.sockaddr
import platform.posix.sockaddr_in

/**
 * Свой адрес в Wi-Fi: по нему браузер в той же сети открывает страницу дневника.
 *
 * Проверяется перевод адреса из структуры сокета в текст — ту самую строку,
 * которую человек набирает в браузере. Ошибись тут порядком байт, и адрес
 * получится вывернутый наизнанку: страница есть, а открыть её нельзя.
 */
@OptIn(ExperimentalForeignApi::class)
class LocalAddressTest {

    @Test
    fun `адрес IPv4 становится строкой с точками`() = memScoped {
        val address = alloc<sockaddr_in>()
        address.sin_len = sizeOf<sockaddr_in>().convert()
        address.sin_family = AF_INET.convert()
        address.sin_port = 0u
        // 192.168.1.42 байтами, как адрес лежит в сокете: старший байт первым.
        address.sin_addr.s_addr = networkOrder(192, 168, 1, 42)

        assertEquals("192.168.1.42", addressText(address.ptr.reinterpret<sockaddr>()))
    }

    @Test
    fun `адрес не из IPv4 адресом не притворяется`() = memScoped {
        val address = alloc<sockaddr_in>()
        address.sin_len = sizeOf<sockaddr_in>().convert()
        // AF_LINK: канальные адреса лежат в том же списке интерфейсов, что и Wi-Fi.
        address.sin_family = AF_LINK.convert()

        assertNull(addressText(address.ptr.reinterpret<sockaddr>()))
    }

    /** Симулятор сидит в сети Мака: адрес либо есть и он осмысленный, либо его нет вовсе. */
    @Test
    fun `свой адрес либо четыре числа либо ничего`() {
        val address = BonjourDiscovery().localAddress() ?: return

        val parts = address.split(".")
        assertEquals(4, parts.size, "адрес не похож на IPv4: $address")
        assertTrue(parts.all { (it.toIntOrNull() ?: -1) in 0..255 }, "в адресе не число: $address")
    }

    /**
     * Адрес в сокете лежит в сетевом порядке байт, а `htonl` на iOS нет —
     * заголовка `arpa/inet.h` Kotlin/Native тут не даёт. Складываем сами,
     * от старшего байта к младшему.
     */
    private fun networkOrder(a: Int, b: Int, c: Int, d: Int): UInt {
        val bytes = listOf(a, b, c, d)
        return bytes.foldIndexed(0u) { index, sum, byte -> sum or (byte.toUInt() shl (index * 8)) }
    }

    private companion object {
        /** Канальный адрес интерфейса: в `platform.posix` на iOS константы нет. */
        const val AF_LINK = 18
    }
}

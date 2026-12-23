package n7.kcalai.nearby

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Два телефона с одним именем. Bonjour второму отказывает, и без другого имени соседи его не видят вовсе.
 */
class SameNameTest {

    @Volatile
    private var seenByFirst = emptyList<String>()

    @Volatile
    private var seenBySecond = emptyList<String>()

    @Test
    fun `тёзка в сети — видят друг друга и не видят себя`() {
        val name = "Тест ${Random.nextInt(1_000_000)}"
        val first = BonjourDiscovery()
        val second = BonjourDiscovery()
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            runBlocking { first.advertise(name, 47_811) }
            turn(seconds = 1.5)
            // Повтор под тем же именем — возврат в дневник: имя остаётся прежним.
            runBlocking { first.advertise(name, 47_811) }
            turn(seconds = 1.5)
            runBlocking { second.advertise(name, 47_812) }
            turn(seconds = 3.0)
            // Чужие телефоны в сети тоже отвечают — смотрим только на свои имена.
            scope.launch { first.peers().collect { peers -> seenByFirst = peers.map { it.name }.filter { it.startsWith(name) } } }
            scope.launch { second.peers().collect { peers -> seenBySecond = peers.map { it.name }.filter { it.startsWith(name) } } }
            repeat(8) { if (seenByFirst.isEmpty() || seenBySecond.isEmpty()) turn(seconds = 1.0) }
            turn(seconds = 1.0)

            assertEquals(listOf("$name (2)") to listOf(name), seenByFirst to seenBySecond)
        } finally {
            scope.cancel()
            first.stop()
            second.stop()
        }
    }

    /** Bonjour живёт в главном run loop, а тест его держит: даём ему ход сами. */
    private fun turn(seconds: Double) = NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(seconds))
}

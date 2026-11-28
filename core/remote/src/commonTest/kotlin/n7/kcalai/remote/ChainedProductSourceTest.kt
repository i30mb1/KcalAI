package n7.kcalai.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import n7.kcalai.model.Nutriments
import n7.kcalai.model.ProductOrigin
import n7.kcalai.repositories.RemoteProduct
import n7.kcalai.repositories.RemoteProductSource

/** Цепочка источников: товар с КБЖУ дороже товара, известного только по названию. */
class ChainedProductSourceTest {

    private val named = RemoteProduct(GTIN, "Творог 5%", brand = null, nutriments = null, servingG = null, origin = ProductOrigin.OFF)
    private val full = named.copy(nutriments = Nutriments(121, 1600, 500, 300), origin = ProductOrigin.SERVER)

    @Test
    fun `первый знает только название — спрашивается следующий`() = runTest {
        val chain = ChainedProductSource(listOf(RemoteProductSource { named }, RemoteProductSource { full }))

        assertEquals(full, chain.fetch(GTIN))
    }

    @Test
    fun `чисел нет ни у кого — остаётся название`() = runTest {
        val chain = ChainedProductSource(listOf(RemoteProductSource { named }, RemoteProductSource { null }))

        assertEquals(named, chain.fetch(GTIN))
    }

    @Test
    fun `источники спрашиваются разом — ожидание не складывается`() = runTest {
        val chain = ChainedProductSource(
            listOf(
                RemoteProductSource { delay(1_000); null },
                RemoteProductSource { delay(1_000); null },
                RemoteProductSource { delay(1_000); full },
            ),
        )

        assertEquals(full, chain.fetch(GTIN))
        assertEquals(1_000, currentTime)
    }

    @Test
    fun `быстрый ответ дальнего не обгоняет медленный ответ первого`() = runTest {
        val other = full.copy(origin = ProductOrigin.OFF)
        val chain = ChainedProductSource(
            listOf(RemoteProductSource { delay(2_000); full }, RemoteProductSource { delay(100); other }),
        )

        assertEquals(full, chain.fetch(GTIN))
    }

    @Test
    fun `первый ответил числами — остальных не ждём и отменяем`() = runTest {
        var cancelled = false
        val chain = ChainedProductSource(
            listOf(
                RemoteProductSource { delay(100); full },
                RemoteProductSource {
                    try {
                        awaitCancellation()
                    } catch (e: CancellationException) {
                        cancelled = true
                        throw e
                    }
                },
            ),
        )

        assertEquals(full, chain.fetch(GTIN))
        assertEquals(100, currentTime)
        assertTrue(cancelled)
    }

    private companion object {
        const val GTIN = "4600000000017"
    }
}

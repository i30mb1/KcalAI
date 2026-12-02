package n7.kcalai.feature.diary

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue.Expanded
import androidx.compose.material3.SheetValue.Hidden
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Размытие дневника за шитом гаснет, как только шит начал уезжать, а не когда доехал:
 * закрытие шит сообщает только в конце анимации, и размытие висело лишние полсекунды.
 */
@OptIn(ExperimentalMaterial3Api::class)
class SheetLeavingTest {

    @Test
    fun openSheetHeadingDownIsLeaving() {
        assertTrue(sheetLeaving(current = Expanded, target = Hidden))
    }

    @Test
    fun openSheetStayingIsNotLeaving() {
        assertFalse(sheetLeaving(current = Expanded, target = Expanded))
    }

    @Test
    fun sheetOnItsWayUpIsNotLeaving() {
        assertFalse(sheetLeaving(current = Hidden, target = Expanded))
    }

    @Test
    fun sheetNotShownYetIsNotLeaving() {
        assertFalse(sheetLeaving(current = Hidden, target = Hidden))
    }
}

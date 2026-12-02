package n7.kcalai.webapi

import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Правка продукта на странице: поля — строки, как их набирают, а уходит на телефон только настоящая правка. */
class WebProductFormTest {

    private val cashew = WebEntry(
        id = 7, name = "Кешью к чаю", full = "Кешью жареный солёный 150 г", grams = 30, meal = MealType.SNACK,
        kcal = 180, protCg = 540, fatCg = 1_440, carbCg = 660, per100 = Nutriments(600, 1_825, 4_800, 2_200, fiber100 = 330),
    )

    @Test
    fun `поля — полное название и цифры на 100 г без потери сотых`() {
        assertEquals(WebProductForm("Кешью жареный солёный 150 г", "600", "18,25", "48", "22"), WebProductForm.of(cashew))
    }

    @Test
    fun `у продукта без своего короткого имени название — то, что в ленте`() {
        assertEquals("Гречка", WebProductForm.of(cashew.copy(name = "Гречка", full = null))?.name)
    }

    @Test
    fun `у блюда правки продукта нет`() {
        assertNull(WebProductForm.of(cashew.copy(per100 = null)))
    }

    @Test
    fun `ничего не поменяли — на телефон ничего`() {
        assertEquals(ProductEdit.Same, WebProductForm.of(cashew)!!.edit(cashew))
        assertEquals(ProductEdit.Same, WebProductForm(" Кешью жареный солёный 150 г ", "600", "18.25", "48,0", "22").edit(cashew))
    }

    @Test
    fun `поправили — правка с новыми цифрами, точка и запятая одинаково`() {
        val edit = WebProductForm("Кешью жареный", "590", "18.5", "47,5", "22").edit(cashew)

        assertEquals(ProductEdit.Changed(ToPhone.Correct(7, "Кешью жареный", Nutriments(590, 1_850, 4_750, 2_200))), edit)
    }

    @Test
    fun `пустое, не число и невозможное — не записать`() {
        val form = WebProductForm.of(cashew)!!
        assertEquals(ProductEdit.Wrong, form.copy(name = " ").edit(cashew))
        assertEquals(ProductEdit.Wrong, form.copy(kcal = "").edit(cashew))
        assertEquals(ProductEdit.Wrong, form.copy(prot = "много").edit(cashew))
        assertEquals(ProductEdit.Wrong, form.copy(kcal = "1000").edit(cashew))
        assertEquals(ProductEdit.Wrong, form.copy(carb = "60").edit(cashew), "вместе больше 100 г")
    }

    /** Что набрали, должно и разобраться на телефоне: страница не шлёт того, что он выбросит. */
    @Test
    fun `правка со страницы проходит разбор на телефоне`() {
        val edit = WebProductForm("Кешью жареный", "590", "18.5", "47,5", "22").edit(cashew) as ProductEdit.Changed

        assertEquals(edit.message, parseToPhone(encode(edit.message)))
    }
}

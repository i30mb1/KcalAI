package n7.kcalai.webapi

import n7.kcalai.model.Nutriments
import n7.kcalai.model.parseCentigrams

/**
 * Правка самого продукта на странице — поля, как их набирают: «6,5» и «6.5» одинаково.
 *
 * Клетчатки здесь нет: страница её не показывает, и телефон оставляет прежнюю.
 */
data class WebProductForm(val name: String, val kcal: String, val prot: String, val fat: String, val carb: String) {

    /** Что уйдёт на телефон: правку — только если она есть и такой продукт бывает. */
    fun edit(entry: WebEntry): ProductEdit {
        val was = entry.per100 ?: return ProductEdit.Wrong
        val newName = name.trim().takeIf { it.isNotEmpty() && it.length <= WEB_PRODUCT_NAME_MAX } ?: return ProductEdit.Wrong
        val per100 = Nutriments(
            kcal100 = kcal.trim().toIntOrNull() ?: return ProductEdit.Wrong,
            prot100 = parseCentigrams(prot) ?: return ProductEdit.Wrong,
            fat100 = parseCentigrams(fat) ?: return ProductEdit.Wrong,
            carb100 = parseCentigrams(carb) ?: return ProductEdit.Wrong,
        )
        if (!per100.possible()) return ProductEdit.Wrong
        val same = newName == entry.fullName && per100 == was.copy(fiber100 = null)
        return if (same) ProductEdit.Same else ProductEdit.Changed(ToPhone.Correct(entry.id, newName, per100))
    }

    companion object {
        /** Поля продукта записи; `null` у блюда — оно складывается из своих продуктов. */
        fun of(entry: WebEntry): WebProductForm? {
            val per100 = entry.per100 ?: return null
            return WebProductForm(
                name = entry.fullName,
                kcal = per100.kcal100.toString(),
                prot = exact(per100.prot100),
                fat = exact(per100.fat100),
                carb = exact(per100.carb100),
            )
        }
    }
}

/** Чем кончилась правка продукта на странице. */
sealed interface ProductEdit {
    /** Ничего не поменяли. */
    data object Same : ProductEdit

    /** Пустое, не число или такого продукта не бывает — записать нельзя. */
    data object Wrong : ProductEdit

    data class Changed(val message: ToPhone.Correct) : ProductEdit
}

/** Полное название продукта записи: в ленте может стоять короткое. */
val WebEntry.fullName: String get() = full ?: name

/** Сотые грамма без потери: 1825 -> «18,25», 4800 -> «48», 450 -> «4,5». */
private fun exact(cg: Int): String {
    val whole = cg / 100
    val rest = cg % 100
    return when {
        rest == 0 -> "$whole"
        rest % 10 == 0 -> "$whole,${rest / 10}"
        else -> "$whole,${rest.toString().padStart(2, '0')}"
    }
}

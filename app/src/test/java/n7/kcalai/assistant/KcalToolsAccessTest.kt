package n7.kcalai.assistant

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

/**
 * Кому система даёт звать инструменты — по схеме, которую KSP собирает из [KcalTools].
 * Наружу (системным ассистентам) открыто только чтение одного дня; поиск, предложение
 * записи и сводка за дни — только своему агенту.
 */
class KcalToolsAccessTest {

    @Test
    fun onlyDayEntriesIsOpenToSystemAssistants() {
        assertEquals(
            mapOf(
                "search_food" to "self",
                "propose_food" to "self",
                "diary_days" to "self",
                "day_entries" to "androidTrusted",
            ),
            accessLevels(),
        )
    }

    private fun accessLevels(): Map<String, String> {
        val schema = File("build/generated/ksp/debug/resources/assets/kcal_app_functions.xml")
        val functions = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(schema)
            .getElementsByTagName("appfunction")
        return (0 until functions.length).associate { i ->
            val function = functions.item(i) as Element
            fun child(tag: String) = function.childNodes.let { nodes ->
                (0 until nodes.length).map(nodes::item).first { it.nodeName == tag }.textContent.trim()
            }
            child("id").substringAfter('#') to child("accessLevel")
        }
    }
}

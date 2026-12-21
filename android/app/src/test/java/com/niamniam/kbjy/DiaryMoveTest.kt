package com.niamniam.kbjy

import com.niamniam.kbjy.data.*
import com.niamniam.kbjy.reports.DailyReports
import com.niamniam.kbjy.reports.ReportSheet
import com.niamniam.kbjy.reports.XlsxExporter
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class DiaryMoveTest {
    private val last = LocalDate.of(2024, 12, 31)
    private val next = last.plusDays(1)
    private val juice = DiaryEntry(15, last.toString(), "Обед", "Сок", 200.0, "мл", 90.0, 1.0, 0.0, 21.5, 200.0)

    @Test fun movePreservesOriginalNutrition() {
        val original = juice.copy(amount = 142.3476, calories = 138.012345, drinkMl = 131.56789)
        assertEquals(original.copy(date = "2026-12-18", meal = "lunch"),
            original.movedTo(LocalDate.parse("2026-12-18"), "lunch"))
        assertEquals(original.copy(date = next.toString(), meal = "dinner"), original.movedTo(next, "dinner"))
        assertEquals("lunch", original.movedTo(next, "Обед").meal)
        val water = juice.copy(name = "Вода", meal = WATER_MEAL, calories = 0.0, protein = 0.0, carbohydrate = 0.0)
        assertEquals(water.copy(date = next.toString()), water.movedTo(next, "breakfast"))
    }

    @Test fun movedDrinkAppearsOnceInTheReportAndWorkbook() {
        val moved = juice.movedTo(next, "breakfast")
        val report = DailyReports.create(last, next, listOf(moved))
        assertEquals(listOf(moved), report.entries)
        assertNull(report.days.first().drinkMl)
        assertNull(report.days.first().calories)
        assertEquals(90.0, report.days.last().calories!!, 0.0)
        assertEquals(200.0, report.days.last().drinkMl!!, 0.0)
        val output = ByteArrayOutputStream()
        XlsxExporter.write(report, output, sheets = setOf(ReportSheet.DIARY))
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val path = zip.nextEntry?.name ?: error("Diary worksheet not found")
                if (!path.startsWith("xl/worksheets/")) continue
                val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(zip.readBytes().inputStream())
                assertEquals(2, doc.getElementsByTagName("row").length)
                val nodes = doc.getElementsByTagName("c")
                val cells = (0 until nodes.length).associate { index ->
                    val node = nodes.item(index)
                    node.attributes.getNamedItem("r").nodeValue to node.textContent
                }
                assertEquals(next.toEpochDay() + 25569, cells.getValue("A2").toDouble().toLong())
                assertEquals("breakfast", cells["B2"])
                assertEquals("Сок", cells["C2"])
                assertEquals(90.0, cells.getValue("F2").toDouble(), 0.0)
                assertEquals(200.0, cells.getValue("J2").toDouble(), 0.0)
                break
            }
        }
    }

    @Test fun drinkLabelIncludesMealInBothLanguagesButWaterDoesNot() {
        assertEquals("200 мл · Обед", drinkDetail(juice, false))
        assertEquals("200 ml · Lunch", drinkDetail(juice, true))
        assertEquals("200 мл", drinkDetail(juice.copy(meal = WATER_MEAL), false))
    }
}

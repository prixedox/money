package com.martin.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset

class CategoriesTest {
    @Test fun notesBeatEmptyOldSubcategories() {
        assertEquals("Unhealthy" to "Nicotine", recategorizeExpense("Social Life", null, "vapo a velo"))
        assertEquals("Unhealthy" to "Energy drinks", recategorizeExpense("Food", null, "energeťák"))
        assertEquals("Housing" to "Rent", recategorizeExpense("Household", null, "za bydlení"))
        assertEquals("Sport" to "Gym & martial arts", recategorizeExpense("Health", null, "draculino"))
        assertEquals("Food" to "Lunch", recategorizeExpense("Food", null, "oběd v práci"))
        assertEquals("Transport" to "Fuel", recategorizeExpense("Transportation", "Car", "plyn"))
        assertEquals("Social & Fun" to "Events & tickets", recategorizeExpense("Social Life", "entrance", "energylandia"))
        assertEquals("Travel" to "Accommodation", recategorizeExpense("Travelling", null, "ubytko v římě"))
        assertEquals("Gifts" to "Eli", recategorizeExpense("Gift", null, "dárek pro Eli"))
        assertEquals("Home" to null, recategorizeExpense("Household", "equipment", "bednicky"))
    }

    @Test fun userCategoriesAreLeftAlone() {
        assertNull(recategorizeExpense("Dog", null, "pivo"))
    }

    private fun cat(id: Long, name: String, parent: Long? = null, type: TxnType = TxnType.EXPENSE) = Category(id, type, name, parent)

    @Test fun reorganizeMovesTxnsKeepsSchemeAndDropsEmptyOldCategories() {
        val cats = listOf(cat(1, "Household"), cat(2, "services", 1), cat(3, "Salary", type = TxnType.INCOME), cat(4, "Dog"))
        val txns = listOf(
            Txn(10, TxnType.EXPENSE, 0, 1, categoryId = 2, amount = 100, note = "internet"),
            Txn(11, TxnType.INCOME, 0, 1, categoryId = 3, amount = 100),
            Txn(12, TxnType.EXPENSE, 0, 1, categoryId = 4, amount = 100, note = "granule"),
        )
        val (newCats, changed) = reorganizeCategories(cats, txns)
        val byId = newCats.associateBy { it.id }
        assertEquals(listOf(10L), changed.map { it.id })
        assertEquals("Housing · Internet", categoryLabel(changed.single().categoryId, byId))
        assertTrue(newCats.none { it.name == "Household" || it.name == "services" })
        assertTrue(newCats.any { it.name == "Dog" })
        assertTrue(newCats.any { it.name == "Salary" && it.id == 3L })
        assertTrue(SCHEME.all { s -> newCats.any { it.name == s.name && it.type == s.type && it.parentId == null } })
    }

    /** Runs on the real Money Manager export when it is on this machine; it is personal data, so it never goes in the repo. */
    @Test fun realExportIsCoveredAndStable() {
        val file = File(System.getProperty("user.home"), "Downloads/Money Manager_24-11-26.xlsx")
        assumeTrue("no local export", file.exists())
        val plan = buildImportPlan(parseMoneyManagerRows(readXlsx(file.readBytes())).txns) { it.toEpochSecond(ZoneOffset.UTC) * 1000 }
        val (cats, changed) = reorganizeCategories(plan.categories, plan.txns)
        val txns = plan.txns.map { t -> changed.firstOrNull { it.id == t.id } ?: t }
        val (cats2, changed2) = reorganizeCategories(cats, txns)
        assertTrue("second run must not move anything, moved ${changed2.size}", changed2.isEmpty())
        assertEquals(cats.toSet(), cats2.toSet())
        val byId = cats.associateBy { it.id }
        val report = txns.filter { it.type == TxnType.EXPENSE }.groupBy { categoryLabel(it.categoryId, byId) }
            .map { (k, v) -> "%-40s %5d %10d".format(k, v.size, v.sumOf { it.amount } / 100) }.sorted()
        File("build/category-report.txt").writeText(report.joinToString("\n"))
    }
}

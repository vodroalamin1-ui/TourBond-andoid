package com.example

import com.example.data.SampleTourData
import com.example.domain.MoneyFormatter
import com.example.domain.TourCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TourCalculatorTest {

    @Test
    fun deterministicRoundingMatchesExactTotal() {
        val shares = TourCalculator.splitAmountEqually(
            amountPaisa = 100_000L, // 1,000.00 BDT
            orderedMemberIds = listOf("a", "b", "c"),
        )
        assertEquals(3, shares.size)
        assertEquals(33_334L, shares[0].sharePaisa)
        assertEquals(33_333L, shares[1].sharePaisa)
        assertEquals(33_333L, shares[2].sharePaisa)
        assertEquals(100_000L, shares.sumOf { it.sharePaisa })
    }

    @Test
    fun sampleToursReconcileExactlyWithTourAndPersonalExpenses() {
        val tours = SampleTourData.initialTours()
        for (tour in tours) {
            val summary = TourCalculator.calculateTourFinancials(tour)
            assertTrue("Tour ${tour.id} must reconcile", summary.reconcilesExactly)
            assertEquals(
                summary.totalTourExpensesPaisa + summary.totalPersonalExpensesPaisa,
                summary.totalExpensesPaisa,
            )
            assertEquals(summary.totalExpensesPaisa, summary.totalMemberSharesSumPaisa)
            assertEquals(summary.remainingFundPaisa, summary.totalCalculatedNetSumPaisa)
        }

        val sajek = tours.first { it.id == "tour_sajek" }
        val sajekSummary = TourCalculator.calculateTourFinancials(sajek)

        // Total Personal Expenses = 450 (Fahim) + 300 (Mehedi) = 750 BDT (75,000 paisa)
        assertEquals(75_000L, sajekSummary.totalPersonalExpensesPaisa)

        // Tanvir (m5): no personal expenses, only Exp1 (1,200) + Exp2 (650) = 1,850 BDT
        val tanvir = sajekSummary.memberSummaries.first { it.member.id == "m5" }
        assertEquals(185_000L, tanvir.tourExpenseSharePaisa)
        assertEquals(0L, tanvir.personalExpensePaisa)
        assertEquals(185_000L, tanvir.totalExpenseSharePaisa)
        assertEquals(165_000L, tanvir.calculatedNetPaisa)
        assertEquals(65_000L, tanvir.remainingToSettlePaisa)

        // Fahim (m3): Tour shares (1200 + 650 + 1400 + 500.60 + 200.20 = 3,950.80) + Personal (450.00) = 4,400.80 BDT
        val fahim = sajekSummary.memberSummaries.first { it.member.id == "m3" }
        assertEquals(395_080L, fahim.tourExpenseSharePaisa)
        assertEquals(45_000L, fahim.personalExpensePaisa)
        assertEquals(440_080L, fahim.totalExpenseSharePaisa)

        // Arif (m6): Tour shares only (1400 + 500.60 + 200.20 = 2,100.80 BDT), no personal expense spill-over
        val arif = sajekSummary.memberSummaries.first { it.member.id == "m6" }
        assertEquals(210_080L, arif.tourExpenseSharePaisa)
        assertEquals(0L, arif.personalExpensePaisa)
        assertEquals(210_080L, arif.totalExpenseSharePaisa)
    }

    @Test
    fun moneyFormatterFormatsBengaliNumeralsAndPaisa() {
        assertEquals("৳ ১,২৫০", MoneyFormatter.formatTaka(125_000L))
        assertEquals("৳ ৩৩৩.৩৪", MoneyFormatter.formatTaka(33_334L))
        assertEquals("- ৳ ৫০০", MoneyFormatter.formatTaka(-50_000L))
        assertEquals("+ ৳ ২৫০", MoneyFormatter.formatTaka(25_000L, showPlusSign = true))
        assertEquals("৳ ১,০০,০০,০০০", MoneyFormatter.formatTaka(1_000_000_000L))
        assertEquals(150_050L, MoneyFormatter.parseTakaInputToPaisa("1500.50"))
        assertEquals(125_050L, MoneyFormatter.parseTakaInputToPaisa("১২৫০.৫০"))
        assertEquals(null, MoneyFormatter.parseTakaInputToPaisa("-50"))
        assertEquals(null, MoneyFormatter.parseTakaInputToPaisa("abc"))
    }

    @Test
    fun primeAmountDeterministicRoundingPreservesExactSumAcrossSevenMembers() {
        val members = listOf("m1", "m2", "m3", "m4", "m5", "m6", "m7")
        val shares = TourCalculator.splitAmountEqually(100_001L, members)
        assertEquals(7, shares.size)
        assertEquals(100_001L, shares.sumOf { it.sharePaisa })
        // 100,001 / 7 = 14,285 remainder 6 -> first 6 get 14,286, last gets 14,285
        assertEquals(14_286L, shares[0].sharePaisa)
        assertEquals(14_286L, shares[5].sharePaisa)
        assertEquals(14_285L, shares[6].sharePaisa)
    }

    @Test
    fun roomSchemaV1ExportContainsAllExpectedEntities() {
        val candidates = listOf(
            java.io.File("schemas/com.example.data.local.TourBondDatabase/1.json"),
            java.io.File("app/schemas/com.example.data.local.TourBondDatabase/1.json"),
        )
        val schemaFile = candidates.firstOrNull { it.exists() }
        assertTrue("Exported Room schema 1.json must exist", schemaFile != null && schemaFile.exists())
        val content = schemaFile!!.readText()
        listOf(
            "\"tours\"",
            "\"members\"",
            "\"join_requests\"",
            "\"contributions\"",
            "\"expenses\"",
            "\"settlements\"",
            "\"audit_logs\"",
            "\"pending_sync_operations\"",
        ).forEach { tableName ->
            assertTrue("Schema missing table $tableName", content.contains(tableName))
        }
    }
}

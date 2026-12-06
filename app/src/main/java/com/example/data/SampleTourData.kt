package com.example.data

import com.example.domain.AuditActionType
import com.example.domain.AuditLogEntry
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseType
import com.example.domain.FundContribution
import com.example.domain.JoinRequest
import com.example.domain.MemberStatus
import com.example.domain.SettlementDirection
import com.example.domain.SettlementRecord
import com.example.domain.Tour
import com.example.domain.TourCalculator
import com.example.domain.TourExpense
import com.example.domain.TourMember
import com.example.domain.UserRole

object SampleTourData {

    // Base reference epoch: Dec 01, 2026 09:00 AM
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val HOUR_MS = 60L * 60L * 1000L
    private const val T0 = 1796115600000L // Dec 01, 2026 09:00

    fun initialTours(): List<Tour> {
        return listOf(
            createSajekTour(),
            createCoxsBazarTour(),
        )
    }

    private fun createSajekTour(): Tour {
        val m1 = TourMember("m1", "রাফি আহমেদ", UserRole.ORGANIZER, MemberStatus.ACTIVE, T0, null, 1)
        val m2 = TourMember("m2", "সাদমান সাকিব", UserRole.MEMBER, MemberStatus.ACTIVE, T0 + 1 * HOUR_MS, null, 2)
        val m3 = TourMember("m3", "ফাহিম চৌধুরী", UserRole.MEMBER, MemberStatus.ACTIVE, T0 + 2 * HOUR_MS, null, 3)
        val m4 = TourMember("m4", "মেহেদী হাসান", UserRole.MEMBER, MemberStatus.ACTIVE, T0 + 2 * HOUR_MS, null, 4)
        // তানভীর joined at start, but became INACTIVE after Day 2 10:00 AM (T0 + 1*DAY + 1*HOUR)
        val tanvirLeaveTime = T0 + 1 * DAY_MS + 1 * HOUR_MS
        val m5 = TourMember("m5", "তানভীর ইসলাম", UserRole.MEMBER, MemberStatus.INACTIVE, T0 + 3 * HOUR_MS, tanvirLeaveTime, 5)
        // আরিফ joined later on Day 2 14:00 (after Tanvir left!)
        val arifJoinTime = T0 + 1 * DAY_MS + 5 * HOUR_MS
        val m6 = TourMember("m6", "আরিফুর রহমান", UserRole.MEMBER, MemberStatus.ACTIVE, arifJoinTime, null, 6)

        val members = listOf(m1, m2, m3, m4, m5, m6)

        val contributions = listOf(
            FundContribution("c1", "m1", 500_000L, T0 + 4 * HOUR_MS, "নগদ জমা (শুরু)", "রাফি আহমেদ"),
            FundContribution("c2", "m2", 450_000L, T0 + 4 * HOUR_MS, "bKash ট্রান্সফার", "রাফি আহমেদ"),
            FundContribution("c3", "m3", 400_000L, T0 + 5 * HOUR_MS, "নগদ জমা", "রাফি আহমেদ"),
            FundContribution("c4", "m4", 250_000L, T0 + 5 * HOUR_MS, "আংশিক জমা", "রাফি আহমেদ"),
            FundContribution("c5", "m5", 350_000L, T0 + 6 * HOUR_MS, "ট্যুরের শুরুতে জমা", "রাফি আহমেদ"),
            FundContribution("c6", "m6", 300_000L, arifJoinTime + 1 * HOUR_MS, "যোগদানের সময় জমা", "রাফি আহমেদ"),
        )

        // Expense 1: Day 1 11:00 PM -> 5 active members (m1..m5, before Arif joined)
        val exp1Time = T0 + 14 * HOUR_MS
        val exp1Members = TourCalculator.activeMembersAt(members, exp1Time).map { it.id }
        val exp1 = TourExpense(
            id = "e1",
            title = "ঢাকা–খাগড়াছড়ি এসি বাস টিকেট",
            expenseType = ExpenseType.TOUR,
            category = ExpenseCategory.TRANSPORT,
            amountPaisa = 600_000L, // 6,000 BDT across 5 -> 1,200 each
            timestampMillis = exp1Time,
            note = "শান্তি পরিবহন (৫টি সিট)",
            participantShares = TourCalculator.splitAmountEqually(600_000L, exp1Members),
            isEdited = false,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
        )

        // Expense 2: Day 2 08:30 AM -> 5 active members (m1..m5, before Tanvir deactivated at 10:00 AM)
        val exp2Time = T0 + 1 * DAY_MS - 30 * 60_000L
        val exp2Members = TourCalculator.activeMembersAt(members, exp2Time).map { it.id }
        val exp2 = TourExpense(
            id = "e2",
            title = "চাঁদের গাড়ি ও সকালের নাস্তা",
            expenseType = ExpenseType.TOUR,
            category = ExpenseCategory.FOOD,
            amountPaisa = 325_000L, // 3,250 BDT across 5 -> 650 each
            timestampMillis = exp2Time,
            note = "দীঘিনালায় পাহাড়ি হোটেলে নাস্তা",
            participantShares = TourCalculator.splitAmountEqually(325_000L, exp2Members),
            isEdited = true,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
            updatedAtMillis = exp2Time + 45 * 60_000L,
        )

        // Expense 3: Day 2 05:00 PM -> Arif joined at 14:00, Tanvir left at 10:00 -> 5 active members (m1..m4, m6)
        val exp3Time = T0 + 1 * DAY_MS + 8 * HOUR_MS
        val exp3Members = TourCalculator.activeMembersAt(members, exp3Time).map { it.id }
        val exp3 = TourExpense(
            id = "e3",
            title = "সাজেক কটেজ বুকিং (১ রাত)",
            expenseType = ExpenseType.TOUR,
            category = ExpenseCategory.STAY,
            amountPaisa = 700_000L, // 7,000 BDT across 5 -> 1,400 each
            timestampMillis = exp3Time,
            note = "মেঘপুঞ্জি রিসোর্ট (২টি কটেজ)",
            participantShares = TourCalculator.splitAmountEqually(700_000L, exp3Members),
            isEdited = false,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
        )

        // Personal Expense 1: Day 2 06:30 PM -> Fahim (m3) needed warm jacket & medicine, paid from Common Fund (450 BDT)
        val pExp1Time = T0 + 1 * DAY_MS + 9 * HOUR_MS + 30 * 60_000L
        val pExp1 = TourExpense(
            id = "pe1",
            title = "পাহাড়ি জ্যাকেট ও প্রয়োজনীয় ওষুধ",
            expenseType = ExpenseType.PERSONAL,
            beneficiaryMemberId = "m3",
            category = ExpenseCategory.OTHER,
            amountPaisa = 45_000L, // 450 BDT 100% allocated to Fahim (m3)
            timestampMillis = pExp1Time,
            note = "ফাহিম চৌধুরীর ব্যক্তিগত প্রয়োজনে Common Fund থেকে দেওয়া হয়েছে",
            participantShares = TourCalculator.allocatePersonalExpense(45_000L, "m3"),
            isEdited = false,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
        )

        // Expense 4: Day 3 01:00 PM -> 5 active members (m1..m4, m6) with deterministic 1-paisa rounding!
        val exp4Time = T0 + 2 * DAY_MS + 4 * HOUR_MS
        val exp4Members = TourCalculator.activeMembersAt(members, exp4Time).map { it.id }
        val exp4 = TourExpense(
            id = "e4",
            title = "দুপুরের ব্যাম্বু চিকেন ও ভর্তা",
            expenseType = ExpenseType.TOUR,
            category = ExpenseCategory.FOOD,
            amountPaisa = 250_300L, // 2,503 BDT across 5 -> 500.60 each
            timestampMillis = exp4Time,
            note = "রুইলুই পাড়া হোটেল",
            participantShares = TourCalculator.splitAmountEqually(250_300L, exp4Members),
            isEdited = false,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
        )

        // Personal Expense 2: Day 3 02:30 PM -> Mehedi (m4) bought personal souvenir/coffee from Common Fund (300 BDT)
        val pExp2Time = T0 + 2 * DAY_MS + 5 * HOUR_MS + 30 * 60_000L
        val pExp2 = TourExpense(
            id = "pe2",
            title = "বাঁশের স্মারক ও কফি বিল",
            expenseType = ExpenseType.PERSONAL,
            beneficiaryMemberId = "m4",
            category = ExpenseCategory.FOOD,
            amountPaisa = 30_000L, // 300 BDT 100% allocated to Mehedi (m4)
            timestampMillis = pExp2Time,
            note = "মেহেদী হাসানের ব্যক্তিগত খরচ",
            participantShares = TourCalculator.allocatePersonalExpense(30_000L, "m4"),
            isEdited = false,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
        )

        // Expense 5: Day 3 04:00 PM -> Entry tickets (1001 BDT across 5)
        val exp5Time = T0 + 2 * DAY_MS + 7 * HOUR_MS
        val exp5Members = TourCalculator.activeMembersAt(members, exp5Time).map { it.id }
        val exp5 = TourExpense(
            id = "e5",
            title = "হেলিপ্যাড ও কংলাক পাহাড় এন্ট্রি ফি",
            expenseType = ExpenseType.TOUR,
            category = ExpenseCategory.TICKETS,
            amountPaisa = 100_100L, // 1,001 BDT -> 200.20 * 5 = 1001.00
            timestampMillis = exp5Time,
            note = "৫ জনের টিকেট",
            participantShares = TourCalculator.splitAmountEqually(100_100L, exp5Members),
            isEdited = false,
            isDeleted = false,
            createdBy = "রাফি আহমেদ",
        )

        val auditLogs = listOf(
            AuditLogEntry(
                id = "a1",
                timestampMillis = T0,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.TOUR_CREATED,
                summaryBn = "“সাজেক ভ্যালি ও খাগড়াছড়ি ট্যুর” তৈরি করা হয়েছে (Code: TB-4829)।",
            ),
            AuditLogEntry(
                id = "a2",
                timestampMillis = exp2Time + 45 * 60_000L,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.EXPENSE_EDITED,
                targetId = "e2",
                summaryBn = "“চাঁদের গাড়ি ও সকালের নাস্তা” খরচ সংশোধন করা হয়েছে।",
                beforeValue = "৳ ৩,০০০ (Tour Expense)",
                afterValue = "৳ ৩,২৫০ (Tour Expense)",
                reason = "ড্রাইভারের নাস্তার বিল যুক্ত করা হয়েছে",
            ),
            AuditLogEntry(
                id = "a3",
                timestampMillis = tanvirLeaveTime,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.MEMBER_DEACTIVATED,
                targetId = "m5",
                summaryBn = "তানভীর ইসলাম-কে Inactive করা হয়েছে। পূর্বের খরচের ভাগ সংরক্ষিত রয়েছে।",
                beforeValue = "Active",
                afterValue = "Inactive",
                reason = "জরুরি কাজে ঢাকা ফিরে গেছেন",
            ),
            AuditLogEntry(
                id = "a4",
                timestampMillis = T0 + 1 * DAY_MS + 4 * HOUR_MS,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.MEMBERS_LOCKED,
                summaryBn = "সদস্য তালিকা Locked করা হয়েছে। নতুন যোগদানে Organizer-এর অনুমোদন লাগবে।",
            ),
            AuditLogEntry(
                id = "a5",
                timestampMillis = arifJoinTime,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.MEMBER_APPROVED,
                targetId = "m6",
                summaryBn = "আরিফুর রহমান-কে অনুমোদন দেওয়া হয়েছে। পরবর্তী খরচ থেকে অংশ হিসাব হবে।",
            ),
            AuditLogEntry(
                id = "a_pe1",
                timestampMillis = pExp1Time,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.EXPENSE_ADDED,
                targetId = "pe1",
                summaryBn = "Personal Expense: ফাহিম চৌধুরীর জন্য “পাহাড়ি জ্যাকেট ও প্রয়োজনীয় ওষুধ” (৳ ৪৫০) Common Fund থেকে যুক্ত হয়েছে।",
                afterValue = "৳ ৪৫০ • Personal (ফাহিম চৌধুরী)",
            ),
            AuditLogEntry(
                id = "a6",
                timestampMillis = T0 + 2 * DAY_MS + 9 * HOUR_MS,
                actorName = "রাফি আহমেদ",
                actionType = AuditActionType.SETTLEMENT_RECORDED,
                targetId = "m5",
                summaryBn = "তানভীর ইসলাম-কে আংশিক রিফান্ড ৳ ১,০০০ পরিশোধ নিশ্চিত করা হয়েছে।",
                afterValue = "৳ ১,০০০ (Refunded)",
                reason = "নগদ ফেরত দেওয়া হয়েছে",
            ),
        )

        val settlements = listOf(
            SettlementRecord(
                id = "s1",
                memberId = "m5",
                direction = SettlementDirection.REFUND_FROM_FUND,
                amountPaisa = 100_000L,
                settledAtMillis = T0 + 2 * DAY_MS + 9 * HOUR_MS,
                confirmedBy = "রাফি আহমেদ",
                note = "আংশিক রিফান্ড নগদে প্রদান",
            ),
        )

        return Tour(
            id = "tour_sajek",
            name = "সাজেক ভ্যালি ও খাগড়াছড়ি",
            destination = "সাজেক, রাঙামাটি",
            dateRangeLabel = "০১ – ০৪ ডিসেম্বর ২০২৬",
            inviteCode = "TB-4829",
            isCompleted = false,
            isMembersLocked = true,
            currentUserMemberId = "m1",
            members = members,
            pendingRequests = listOf(
                JoinRequest("jr1", "নাফিস করিম", T0 + 2 * DAY_MS + 8 * HOUR_MS),
            ),
            contributions = contributions,
            expenses = listOf(exp1, exp2, exp3, pExp1, exp4, pExp2, exp5),
            auditLogs = auditLogs.sortedByDescending { it.timestampMillis },
            settlementRecords = settlements,
        )
    }

    private fun createCoxsBazarTour(): Tour {
        val tBase = T0 - 20 * DAY_MS
        val c1 = TourMember("cm1", "রাফি আহমেদ", UserRole.ORGANIZER, MemberStatus.ACTIVE, tBase, null, 1)
        val c2 = TourMember("cm2", "সাদমান সাকিব", UserRole.MEMBER, MemberStatus.ACTIVE, tBase, null, 2)
        val c3 = TourMember("cm3", "ইমরান হোসেন", UserRole.MEMBER, MemberStatus.ACTIVE, tBase, null, 3)
        val c4 = TourMember("cm4", "তানভীর ইসলাম", UserRole.MEMBER, MemberStatus.ACTIVE, tBase, null, 4)
        val members = listOf(c1, c2, c3, c4)
        val memberIds = members.map { it.id }

        val contributions = listOf(
            FundContribution("cc1", "cm1", 400_000L, tBase + HOUR_MS, "নগদ", "রাফি আহমেদ"),
            FundContribution("cc2", "cm2", 400_000L, tBase + HOUR_MS, "নগদ", "রাফি আহমেদ"),
            FundContribution("cc3", "cm3", 300_000L, tBase + HOUR_MS, "নগদ", "রাফি আহমেদ"),
            FundContribution("cc4", "cm4", 400_000L, tBase + HOUR_MS, "নগদ", "রাফি আহমেদ"),
        )

        val expenses = listOf(
            TourExpense(
                id = "ce1",
                title = "ইনানী বিচ হোটেল ও ডিনার",
                category = ExpenseCategory.STAY,
                amountPaisa = 1_200_000L,
                timestampMillis = tBase + 10 * HOUR_MS,
                note = "সবাই সমান ভাগ",
                participantShares = TourCalculator.splitAmountEqually(1_200_000L, memberIds),
                createdBy = "রাফি আহমেদ",
            ),
            TourExpense(
                id = "ce2",
                title = "মেরিন ড্রাইভ জিপ রিজার্ভ",
                category = ExpenseCategory.TRANSPORT,
                amountPaisa = 240_000L,
                timestampMillis = tBase + 1 * DAY_MS,
                note = "পুরো দিন জিপ ভাড়া",
                participantShares = TourCalculator.splitAmountEqually(240_000L, memberIds),
                createdBy = "রাফি আহমেদ",
            ),
        )

        // Total expenses = 14,400 -> 3,600 per person
        // Contributions: cm1=4000 (+400), cm2=4000 (+400), cm3=3000 (-600), cm4=4000 (+400)
        val settlements = listOf(
            SettlementRecord("cs1", "cm3", SettlementDirection.COLLECT_TO_FUND, 60_000L, tBase + 2 * DAY_MS, "রাফি আহমেদ", "bKash-এ পরিশোধ"),
            SettlementRecord("cs2", "cm1", SettlementDirection.REFUND_FROM_FUND, 40_000L, tBase + 2 * DAY_MS, "রাফি আহমেদ", "নগদ ফেরত"),
            SettlementRecord("cs3", "cm2", SettlementDirection.REFUND_FROM_FUND, 40_000L, tBase + 2 * DAY_MS, "রাফি আহমেদ", "নগদ ফেরত"),
            SettlementRecord("cs4", "cm4", SettlementDirection.REFUND_FROM_FUND, 40_000L, tBase + 2 * DAY_MS, "রাফি আহমেদ", "নগদ ফেরত"),
        )

        return Tour(
            id = "tour_coxs",
            name = "কক্সবাজার ও মেরিন ড্রাইভ",
            destination = "কক্সবাজার",
            dateRangeLabel = "১১ – ১৩ নভেম্বর ২০২৬",
            inviteCode = "TB-9104",
            isCompleted = true,
            isMembersLocked = true,
            currentUserMemberId = "cm1",
            members = members,
            pendingRequests = emptyList(),
            contributions = contributions,
            expenses = expenses,
            auditLogs = listOf(
                AuditLogEntry("ca1", tBase + 2 * DAY_MS, "রাফি আহমেদ", AuditActionType.TOUR_CREATED, summaryBn = "কক্সবাজার ট্যুর সম্পন্ন ও হিসাব চূড়ান্ত হয়েছে।"),
            ),
            settlementRecords = settlements,
        )
    }
}

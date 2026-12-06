package com.example.data.local

import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.ContributionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.entity.MemberEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.TourEntity
import com.example.data.local.json.TourJsonCodec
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
import com.example.domain.TourExpense
import com.example.domain.TourMember
import com.example.domain.UserRole

object TourEntityMappers {

    fun MemberEntity.toDomain(): TourMember {
        return TourMember(
            id = id,
            name = name,
            role = UserRole.valueOf(role),
            status = MemberStatus.valueOf(status),
            joinedAtMillis = joinedAtMillis,
            deactivatedAtMillis = deactivatedAtMillis,
            joinOrder = joinOrder,
            uid = uid?.takeIf { it.isNotBlank() },
            linkedAtMillis = linkedAtMillis,
        )
    }

    fun JoinRequestEntity.toDomain(): JoinRequest {
        return JoinRequest(
            id = id,
            name = name,
            requestedAtMillis = requestedAtMillis,
            uid = uid,
            email = email,
            inviteCode = inviteCode,
            status = status,
            approvedMemberId = approvedMemberId,
        )
    }

    fun ContributionEntity.toDomain(): FundContribution {
        return FundContribution(
            id = id,
            memberId = memberId,
            amountPaisa = amountPaisa,
            timestampMillis = timestampMillis,
            note = note,
            recordedBy = recordedByName,
        )
    }

    fun ExpenseEntity.toDomain(): TourExpense {
        return TourExpense(
            id = id,
            title = title,
            expenseType = ExpenseType.valueOf(expenseType),
            beneficiaryMemberId = beneficiaryMemberId?.takeIf { it.isNotBlank() },
            category = ExpenseCategory.valueOf(category),
            amountPaisa = amountPaisa,
            timestampMillis = timestampMillis,
            note = note,
            participantShares = TourJsonCodec.decodeShares(participantSharesJson),
            isEdited = isEdited,
            isDeleted = isDeleted,
            createdBy = createdByName,
            updatedAtMillis = updatedAtMillis,
        )
    }

    fun SettlementEntity.toDomain(): SettlementRecord {
        return SettlementRecord(
            id = id,
            memberId = memberId,
            direction = SettlementDirection.valueOf(direction),
            amountPaisa = amountPaisa,
            settledAtMillis = settledAtMillis,
            confirmedBy = confirmedByName,
            note = note,
        )
    }

    fun AuditLogEntity.toDomain(): AuditLogEntry {
        val parsedAction = runCatching { AuditActionType.valueOf(actionType) }
            .getOrElse { AuditActionType.TOUR_CREATED }
        return AuditLogEntry(
            id = id,
            timestampMillis = timestampMillis,
            actorName = actorName,
            actionType = parsedAction,
            targetId = targetId,
            summaryBn = summaryBn,
            beforeValue = beforeValue,
            afterValue = afterValue,
            reason = reason,
        )
    }

    fun assembleTours(
        tourEntities: List<TourEntity>,
        memberEntities: List<MemberEntity>,
        joinRequestEntities: List<JoinRequestEntity>,
        contributionEntities: List<ContributionEntity>,
        expenseEntities: List<ExpenseEntity>,
        settlementEntities: List<SettlementEntity>,
        auditLogEntities: List<AuditLogEntity>,
    ): List<Tour> {
        val membersByTour = memberEntities.groupBy { it.tourId }
        val requestsByTour = joinRequestEntities.groupBy { it.tourId }
        val contributionsByTour = contributionEntities.groupBy { it.tourId }
        val expensesByTour = expenseEntities.groupBy { it.tourId }
        val settlementsByTour = settlementEntities.groupBy { it.tourId }
        val logsByTour = auditLogEntities.groupBy { it.tourId }

        return tourEntities.map { tourEntity ->
            val tourId = tourEntity.id
            val tourMembers = membersByTour[tourId].orEmpty().sortedBy { it.joinOrder }
            val tourRequests = requestsByTour[tourId].orEmpty().sortedByDescending { it.requestedAtMillis }
            val tourContribs = contributionsByTour[tourId].orEmpty().sortedByDescending { it.timestampMillis }
            val tourExpenses = expensesByTour[tourId].orEmpty().sortedByDescending { it.timestampMillis }
            val tourSettlements = settlementsByTour[tourId].orEmpty().sortedByDescending { it.settledAtMillis }
            val tourLogs = logsByTour[tourId].orEmpty().sortedByDescending { it.timestampMillis }

            val anyPending = tourEntity.hasPendingLocalChanges ||
                tourMembers.any { it.hasPendingLocalChanges } ||
                tourRequests.any { it.hasPendingLocalChanges } ||
                tourContribs.any { it.hasPendingLocalChanges } ||
                tourExpenses.any { it.hasPendingLocalChanges } ||
                tourSettlements.any { it.hasPendingLocalChanges }

            val uidMap = TourJsonCodec.decodeStringMap(tourEntity.uidToMemberIdJson)
            val resolvedMemberId = tourEntity.currentUserMemberId.ifBlank {
                uidMap[tourEntity.sessionUid].orEmpty()
            }

            Tour(
                id = tourEntity.id,
                name = tourEntity.name,
                destination = tourEntity.destination,
                dateRangeLabel = tourEntity.dateRangeLabel,
                inviteCode = tourEntity.inviteCode,
                isCompleted = tourEntity.isCompleted,
                isMembersLocked = tourEntity.isMembersLocked,
                currentUserMemberId = resolvedMemberId,
                members = tourMembers.map { it.toDomain() },
                pendingRequests = tourRequests
                    .filter { it.status == "PENDING" }
                    .map { it.toDomain() },
                contributions = tourContribs.map { it.toDomain() },
                expenses = tourExpenses.map { it.toDomain() },
                auditLogs = tourLogs.map { it.toDomain() },
                settlementRecords = tourSettlements.map { it.toDomain() },
                organizerUid = tourEntity.organizerUid,
                memberUids = TourJsonCodec.decodeStringList(tourEntity.memberUidsJson),
                uidToMemberId = uidMap,
                hasPendingLocalChanges = anyPending,
            )
        }
    }
}

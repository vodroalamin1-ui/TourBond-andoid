package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.entity.AuditLogEntity
import com.example.data.local.entity.ContributionEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.JoinRequestEntity
import com.example.data.local.entity.MemberEntity
import com.example.data.local.entity.SettlementEntity
import com.example.data.local.entity.TourEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TourBondDao {

    @Query("SELECT * FROM tours WHERE sessionUid = :sessionUid ORDER BY isCompleted ASC, updatedAtMillis DESC")
    fun observeTours(sessionUid: String): Flow<List<TourEntity>>

    @Query("SELECT * FROM tours WHERE sessionUid = :sessionUid AND id = :tourId LIMIT 1")
    suspend fun getTour(sessionUid: String, tourId: String): TourEntity?

    @Query("SELECT * FROM tours WHERE sessionUid = :sessionUid")
    suspend fun getToursForSession(sessionUid: String): List<TourEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTour(tour: TourEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTours(tours: List<TourEntity>)

    // Members
    @Query("SELECT * FROM members WHERE sessionUid = :sessionUid ORDER BY joinOrder ASC")
    fun observeAllMembersForSession(sessionUid: String): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE sessionUid = :sessionUid AND tourId = :tourId ORDER BY joinOrder ASC")
    suspend fun getMembersForTour(sessionUid: String, tourId: String): List<MemberEntity>

    @Query("SELECT * FROM members WHERE sessionUid = :sessionUid AND id = :memberId LIMIT 1")
    suspend fun getMember(sessionUid: String, memberId: String): MemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMember(member: MemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<MemberEntity>)

    // Join Requests
    @Query("SELECT * FROM join_requests WHERE sessionUid = :sessionUid ORDER BY requestedAtMillis DESC")
    fun observeAllJoinRequestsForSession(sessionUid: String): Flow<List<JoinRequestEntity>>

    @Query("SELECT * FROM join_requests WHERE sessionUid = :sessionUid AND tourId = :tourId ORDER BY requestedAtMillis DESC")
    suspend fun getJoinRequestsForTour(sessionUid: String, tourId: String): List<JoinRequestEntity>

    @Query("SELECT * FROM join_requests WHERE sessionUid = :sessionUid AND id = :requestId LIMIT 1")
    suspend fun getJoinRequest(sessionUid: String, requestId: String): JoinRequestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJoinRequest(request: JoinRequestEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJoinRequests(requests: List<JoinRequestEntity>)

    // Contributions
    @Query("SELECT * FROM contributions WHERE sessionUid = :sessionUid ORDER BY timestampMillis DESC")
    fun observeAllContributionsForSession(sessionUid: String): Flow<List<ContributionEntity>>

    @Query("SELECT * FROM contributions WHERE sessionUid = :sessionUid AND tourId = :tourId ORDER BY timestampMillis DESC")
    suspend fun getContributionsForTour(sessionUid: String, tourId: String): List<ContributionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContribution(contribution: ContributionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContributions(contributions: List<ContributionEntity>)

    // Expenses
    @Query("SELECT * FROM expenses WHERE sessionUid = :sessionUid ORDER BY timestampMillis DESC")
    fun observeAllExpensesForSession(sessionUid: String): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE sessionUid = :sessionUid AND tourId = :tourId ORDER BY timestampMillis DESC")
    suspend fun getExpensesForTour(sessionUid: String, tourId: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE sessionUid = :sessionUid AND id = :expenseId LIMIT 1")
    suspend fun getExpense(sessionUid: String, expenseId: String): ExpenseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpense(expense: ExpenseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExpenses(expenses: List<ExpenseEntity>)

    // Settlements
    @Query("SELECT * FROM settlements WHERE sessionUid = :sessionUid ORDER BY settledAtMillis DESC")
    fun observeAllSettlementsForSession(sessionUid: String): Flow<List<SettlementEntity>>

    @Query("SELECT * FROM settlements WHERE sessionUid = :sessionUid AND tourId = :tourId ORDER BY settledAtMillis DESC")
    suspend fun getSettlementsForTour(sessionUid: String, tourId: String): List<SettlementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettlement(settlement: SettlementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettlements(settlements: List<SettlementEntity>)

    // Audit Logs
    @Query("SELECT * FROM audit_logs WHERE sessionUid = :sessionUid ORDER BY timestampMillis DESC")
    fun observeAllAuditLogsForSession(sessionUid: String): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs WHERE sessionUid = :sessionUid AND tourId = :tourId ORDER BY timestampMillis DESC")
    suspend fun getAuditLogsForTour(sessionUid: String, tourId: String): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuditLog(log: AuditLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAuditLogs(logs: List<AuditLogEntity>)

    // Clear synced-only cached tours on sign-out while preserving tours that still have pending local operations
    @Query(
        """
        DELETE FROM tours
        WHERE sessionUid = :sessionUid
          AND id NOT IN (
            SELECT DISTINCT tourId FROM pending_sync_operations
            WHERE sessionUid = :sessionUid AND status != 'SYNCED'
          )
        """
    )
    suspend fun clearSyncedToursForSession(sessionUid: String)

    @Query("DELETE FROM tours WHERE sessionUid = :sessionUid AND id = :tourId")
    suspend fun deleteTourForSession(sessionUid: String, tourId: String)

    @Query("UPDATE tours SET hasPendingLocalChanges = :pending WHERE sessionUid = :sessionUid AND id = :tourId")
    suspend fun markTourPendingFlag(sessionUid: String, tourId: String, pending: Boolean)

    @Query("UPDATE members SET hasPendingLocalChanges = :pending WHERE sessionUid = :sessionUid AND id = :memberId")
    suspend fun markMemberPendingFlag(sessionUid: String, memberId: String, pending: Boolean)

    @Query("UPDATE join_requests SET hasPendingLocalChanges = :pending WHERE sessionUid = :sessionUid AND id = :requestId")
    suspend fun markJoinRequestPendingFlag(sessionUid: String, requestId: String, pending: Boolean)

    @Query("UPDATE contributions SET hasPendingLocalChanges = :pending WHERE sessionUid = :sessionUid AND id = :contributionId")
    suspend fun markContributionPendingFlag(sessionUid: String, contributionId: String, pending: Boolean)

    @Query("UPDATE expenses SET hasPendingLocalChanges = :pending WHERE sessionUid = :sessionUid AND id = :expenseId")
    suspend fun markExpensePendingFlag(sessionUid: String, expenseId: String, pending: Boolean)

    @Query("UPDATE settlements SET hasPendingLocalChanges = :pending WHERE sessionUid = :sessionUid AND id = :settlementId")
    suspend fun markSettlementPendingFlag(sessionUid: String, settlementId: String, pending: Boolean)
}

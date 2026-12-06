package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.PendingSyncOperationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingSyncDao {

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE sessionUid = :sessionUid AND status != 'SYNCED'
        ORDER BY sequenceNumber ASC
        """
    )
    fun observePendingOperations(sessionUid: String): Flow<List<PendingSyncOperationEntity>>

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE sessionUid = :sessionUid
          AND status IN ('PENDING', 'FAILED_RETRYABLE', 'IN_PROGRESS')
          AND nextRetryAtMillis <= :nowMillis
        ORDER BY sequenceNumber ASC
        """
    )
    suspend fun getRunnableOperations(sessionUid: String, nowMillis: Long): List<PendingSyncOperationEntity>

    @Query(
        """
        SELECT * FROM pending_sync_operations
        WHERE sessionUid = :sessionUid AND status != 'SYNCED'
        ORDER BY sequenceNumber ASC
        """
    )
    suspend fun getAllUnsyncedOperations(sessionUid: String): List<PendingSyncOperationEntity>

    @Query(
        """
        SELECT COUNT(*) FROM pending_sync_operations
        WHERE sessionUid = :sessionUid
          AND tourId = :tourId
          AND entityType = :entityType
          AND entityId = :entityId
          AND status != 'SYNCED'
        """
    )
    suspend fun countUnsyncedForEntity(
        sessionUid: String,
        tourId: String,
        entityType: String,
        entityId: String,
    ): Int

    @Query(
        """
        SELECT COUNT(*) FROM pending_sync_operations
        WHERE sessionUid = :sessionUid
          AND tourId = :tourId
          AND entityType = 'TOUR'
          AND status != 'SYNCED'
        """
    )
    suspend fun countUnsyncedTourLevelOps(sessionUid: String, tourId: String): Int

    @Query("SELECT COALESCE(MAX(sequenceNumber), 0) FROM pending_sync_operations")
    suspend fun getMaxSequenceNumber(): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOperation(operation: PendingSyncOperationEntity)

    @Query(
        """
        UPDATE pending_sync_operations
        SET status = :status,
            retryCount = :retryCount,
            nextRetryAtMillis = :nextRetryAtMillis,
            lastError = :lastError
        WHERE operationId = :operationId
        """
    )
    suspend fun updateOperationState(
        operationId: String,
        status: String,
        retryCount: Int,
        nextRetryAtMillis: Long,
        lastError: String?,
    )

    @Query("SELECT * FROM pending_sync_operations WHERE operationId = :operationId LIMIT 1")
    suspend fun getOperation(operationId: String): PendingSyncOperationEntity?

    @Query(
        """
        UPDATE pending_sync_operations
        SET status = 'PENDING',
            nextRetryAtMillis = 0,
            lastError = NULL
        WHERE operationId = :operationId AND status IN ('FAILED_RETRYABLE', 'FAILED_PERMISSION', 'FAILED_AUTH', 'FAILED_CONFLICT')
        """
    )
    suspend fun resetOperationForManualRetry(operationId: String)

    @Query(
        """
        UPDATE pending_sync_operations
        SET status = 'PENDING',
            nextRetryAtMillis = 0,
            lastError = NULL
        WHERE sessionUid = :sessionUid AND status IN ('FAILED_RETRYABLE', 'FAILED_PERMISSION', 'FAILED_AUTH', 'FAILED_CONFLICT')
        """
    )
    suspend fun retryAllFailedOperations(sessionUid: String)

    @Query(
        """
        UPDATE pending_sync_operations
        SET status = 'PENDING',
            nextRetryAtMillis = 0
        WHERE sessionUid = :sessionUid AND status IN ('IN_PROGRESS', 'FAILED_AUTH')
        """
    )
    suspend fun recoverInterruptedOrAuthBlockedOperations(sessionUid: String)
}

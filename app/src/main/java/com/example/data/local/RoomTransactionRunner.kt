package com.example.data.local

import androidx.room.withTransaction

/**
 * Abstraction for atomic database transactions so repositories can run cleanly on Room in
 * production and deterministic in-memory transaction runners in unit tests.
 */
interface TransactionRunner {
    suspend fun <T> runInTransaction(block: suspend () -> T): T
}

class RoomDatabaseTransactionRunner(
    private val database: TourBondDatabase,
) : TransactionRunner {
    override suspend fun <T> runInTransaction(block: suspend () -> T): T {
        return database.withTransaction { block() }
    }
}

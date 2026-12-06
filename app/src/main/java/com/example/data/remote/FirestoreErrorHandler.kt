package com.example.data.remote

import android.util.Log
import com.example.data.sync.SyncErrorKind
import com.google.firebase.firestore.FirebaseFirestoreException

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE,
}

data class FirestoreErrorInfo(
    val error: String,
    val operationType: OperationType,
    val path: String?,
    val authUid: String?,
    val providerId: String?,
    val codeName: String?,
    val errorKind: SyncErrorKind,
)

object FirestoreErrorHandler {

    fun classifyException(throwable: Throwable): SyncErrorKind {
        return when (throwable) {
            is FirebaseFirestoreException -> classifyFirestoreCode(throwable.code)
            is SecurityException -> SyncErrorKind.PERMISSION_DENIED
            is IllegalArgumentException -> SyncErrorKind.VALIDATION_FATAL
            is IllegalStateException -> SyncErrorKind.CONFLICT
            else -> SyncErrorKind.NETWORK_RETRYABLE
        }
    }

    fun classifyFirestoreCode(code: FirebaseFirestoreException.Code): SyncErrorKind {
        return when (code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> SyncErrorKind.PERMISSION_DENIED
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> SyncErrorKind.AUTH_EXPIRED
            FirebaseFirestoreException.Code.FAILED_PRECONDITION,
            FirebaseFirestoreException.Code.ALREADY_EXISTS,
            FirebaseFirestoreException.Code.NOT_FOUND,
            FirebaseFirestoreException.Code.DATA_LOSS -> SyncErrorKind.CONFLICT
            FirebaseFirestoreException.Code.INVALID_ARGUMENT,
            FirebaseFirestoreException.Code.OUT_OF_RANGE -> SyncErrorKind.VALIDATION_FATAL
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
            FirebaseFirestoreException.Code.CANCELLED,
            FirebaseFirestoreException.Code.INTERNAL,
            FirebaseFirestoreException.Code.UNIMPLEMENTED,
            FirebaseFirestoreException.Code.UNKNOWN,
            FirebaseFirestoreException.Code.OK -> SyncErrorKind.NETWORK_RETRYABLE
        }
    }

    fun handleFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String?,
        authUid: String? = null,
        providerId: String? = null,
    ): FirestoreErrorInfo {
        val codeName = (error as? FirebaseFirestoreException)?.code?.name
        val kind = classifyException(error)
        val info = FirestoreErrorInfo(
            error = error.message ?: error::class.java.simpleName,
            operationType = operationType,
            path = path,
            authUid = authUid,
            providerId = providerId,
            codeName = codeName,
            errorKind = kind,
        )
        val json = buildString {
            append('{')
            append("\"error\":\"").append(escapeJson(info.error)).append("\",")
            append("\"operationType\":\"").append(info.operationType.name).append("\",")
            append("\"path\":\"").append(escapeJson(info.path.orEmpty())).append("\",")
            append("\"authInfo\":{")
            append("\"userId\":\"").append(escapeJson(info.authUid.orEmpty())).append("\",")
            append("\"providerId\":\"").append(escapeJson(info.providerId.orEmpty())).append("\"")
            append("},")
            append("\"code\":\"").append(escapeJson(info.codeName.orEmpty())).append("\",")
            append("\"kind\":\"").append(info.errorKind.name).append("\"")
            append('}')
        }
        runCatching {
            Log.e("FirestoreError", json)
        }
        return info
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
    }
}

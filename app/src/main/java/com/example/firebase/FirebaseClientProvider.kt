package com.example.firebase

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings

/**
 * Provides Firebase clients configured for TourBond:
 * - Always binds Cloud Firestore to the provisioned named database (`R.string.firestore_database_id`),
 *   never `(default)`.
 * - Configures Firestore with MemoryCacheSettings so Room remains the sole persistent local
 *   source of truth once offline sync is wired in Stage 3D.
 */
object FirebaseClientProvider {

    @Volatile
    private var cachedFirestore: FirebaseFirestore? = null

    fun getFirestore(context: Context): FirebaseFirestore {
        cachedFirestore?.let { return it }
        synchronized(this) {
            cachedFirestore?.let { return it }
            val appContext = context.applicationContext
            val databaseId = appContext.getString(R.string.firestore_database_id)
            require(databaseId.isNotBlank()) {
                "R.string.firestore_database_id must not be blank."
            }
            val instance = FirebaseFirestore.getInstance(databaseId)
            val memoryOnlySettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
            instance.firestoreSettings = memoryOnlySettings
            cachedFirestore = instance
            return instance
        }
    }

    fun getAuth(): FirebaseAuth = Firebase.auth

    fun isFirebaseConfigPresent(context: Context): Boolean {
        return try {
            val dbId = context.getString(R.string.firestore_database_id)
            val webClientId = context.getString(R.string.default_web_client_id)
            dbId.isNotBlank() && webClientId.isNotBlank()
        } catch (_: Exception) {
            false
        }
    }
}

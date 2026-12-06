package com.example.ui.state

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthenticatedUser
import com.example.data.local.RoomDatabaseTransactionRunner
import com.example.data.local.TourBondDatabase
import com.example.data.remote.FirestoreTourRemoteDataSource
import com.example.data.repository.TourBondRepository
import com.example.data.sync.AndroidNetworkStatusProvider
import com.example.data.sync.FirestoreTourSnapshotStreamSource
import com.example.data.sync.TourRemoteSnapshotSyncer
import com.example.data.sync.TourSnapshotMerger
import com.example.data.sync.TourSyncCoordinator
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

object TourBondViewModelFactory {

    fun create(
        context: Context,
        authenticatedUser: AuthenticatedUser,
        firestore: FirebaseFirestore = com.example.firebase.FirebaseClientProvider.getFirestore(context),
        auth: FirebaseAuth = com.example.firebase.FirebaseClientProvider.getAuth(),
    ): ViewModelProvider.Factory {
        val appContext = context.applicationContext
        return viewModelFactory {
            initializer {
                val db = TourBondDatabase.getInstance(appContext)
                val txRunner = RoomDatabaseTransactionRunner(db)
                val tourDao = db.tourBondDao()
                val pendingSyncDao = db.pendingSyncDao()
                val sessionUid = authenticatedUser.uid

                val repository = TourBondRepository(
                    sessionUid = sessionUid,
                    tourBondDao = tourDao,
                    pendingSyncDao = pendingSyncDao,
                    transactionRunner = txRunner,
                )
                val remoteDataSource = FirestoreTourRemoteDataSource(
                    firestore = firestore,
                    auth = auth,
                )
                val syncCoordinator = TourSyncCoordinator(
                    sessionUid = sessionUid,
                    tourBondDao = tourDao,
                    pendingSyncDao = pendingSyncDao,
                    transactionRunner = txRunner,
                    remoteDataSource = remoteDataSource,
                )
                val snapshotMerger = TourSnapshotMerger(
                    sessionUid = sessionUid,
                    tourBondDao = tourDao,
                    pendingSyncDao = pendingSyncDao,
                    transactionRunner = txRunner,
                )
                val streamSource = FirestoreTourSnapshotStreamSource(
                    firestore = firestore,
                    auth = auth,
                )
                val snapshotSyncer = TourRemoteSnapshotSyncer(
                    sessionUid = sessionUid,
                    streamSource = streamSource,
                    snapshotMerger = snapshotMerger,
                )
                val networkStatusProvider = AndroidNetworkStatusProvider(appContext)

                TourBondViewModel(
                    authenticatedUser = authenticatedUser,
                    repository = repository,
                    syncCoordinator = syncCoordinator,
                    remoteDataSource = remoteDataSource,
                    snapshotSyncer = snapshotSyncer,
                    networkStatusProvider = networkStatusProvider,
                )
            }
        }
    }
}

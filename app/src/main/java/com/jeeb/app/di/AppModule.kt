package com.jeeb.app.di

import android.content.Context
import androidx.room.Room
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.google.firebase.functions.FirebaseFunctions
import com.jeeb.app.BuildConfig
import com.jeeb.app.data.local.JeebDatabase
import com.jeeb.app.data.repository.ActivityRepositoryImpl
import com.jeeb.app.data.repository.AuthRepositoryImpl
import com.jeeb.app.data.repository.BranchRepositoryImpl
import com.jeeb.app.data.repository.InvitationRepositoryImpl
import com.jeeb.app.data.repository.ItemRepositoryImpl
import com.jeeb.app.data.repository.ListRepositoryImpl
import com.jeeb.app.data.repository.NotificationRepositoryImpl
import com.jeeb.app.data.repository.SyncRepositoryImpl
import com.jeeb.app.data.repository.WorkspaceRepositoryImpl
import com.jeeb.app.domain.repository.ActivityRepository
import com.jeeb.app.domain.repository.AuthRepository
import com.jeeb.app.domain.repository.BranchRepository
import com.jeeb.app.domain.repository.InvitationRepository
import com.jeeb.app.domain.repository.ItemRepository
import com.jeeb.app.domain.repository.ListRepository
import com.jeeb.app.domain.repository.NotificationRepository
import com.jeeb.app.domain.repository.SyncRepository
import com.jeeb.app.domain.repository.WorkspaceRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

const val FUNCTIONS_REGION = "europe-west1"

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton @ApplicationScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun auth(): FirebaseAuth = FirebaseAuth.getInstance().apply {
        if (BuildConfig.USE_EMULATORS) useEmulator("10.0.2.2", 9099)
        setLanguageCode("ar")
    }

    /**
     * Room is the offline store, so Firestore uses an in-memory cache only
     * (avoids storing every document twice on low-end devices).
     */
    @Provides @Singleton
    fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance().apply {
        if (BuildConfig.USE_EMULATORS) useEmulator("10.0.2.2", 8080)
        firestoreSettings = firestoreSettings { setLocalCacheSettings(memoryCacheSettings { }) }
    }

    @Provides @Singleton
    fun functions(): FirebaseFunctions = FirebaseFunctions.getInstance(FUNCTIONS_REGION).apply {
        if (BuildConfig.USE_EMULATORS) useEmulator("10.0.2.2", 5001)
    }

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): JeebDatabase =
        Room.databaseBuilder(context, JeebDatabase::class.java, "jeeb.db")
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun auth(impl: AuthRepositoryImpl): AuthRepository
    @Binds abstract fun workspace(impl: WorkspaceRepositoryImpl): WorkspaceRepository
    @Binds abstract fun invitations(impl: InvitationRepositoryImpl): InvitationRepository
    @Binds abstract fun branches(impl: BranchRepositoryImpl): BranchRepository
    @Binds abstract fun lists(impl: ListRepositoryImpl): ListRepository
    @Binds abstract fun items(impl: ItemRepositoryImpl): ItemRepository
    @Binds abstract fun activity(impl: ActivityRepositoryImpl): ActivityRepository
    @Binds abstract fun notifications(impl: NotificationRepositoryImpl): NotificationRepository
    @Binds abstract fun sync(impl: SyncRepositoryImpl): SyncRepository
}

package com.jeeb.app.di

import android.content.Context
import androidx.room.Room
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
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
import com.jeeb.app.domain.repository.PlanRepository
import com.jeeb.app.data.repository.PlanRepositoryImpl
import com.jeeb.app.domain.repository.WorkspaceRepository
import com.jeeb.app.data.demo.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Provider
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope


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
    fun database(@ApplicationContext context: Context): JeebDatabase =
        Room.databaseBuilder(context, JeebDatabase::class.java, "jeeb.db")
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
}

/**
 * Real (Firebase) repositories normally; local demo repositories when the app was built without
 * google-services.json. Providers are lazy, so Firebase is never touched in demo mode.
 */
@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {
    private inline fun <T> pick(real: Provider<out T>, demo: Provider<out T>): T = if (DemoMode.enabled) demo.get() else real.get()

    @Provides @Singleton fun auth(r: Provider<AuthRepositoryImpl>, d: Provider<DemoAuthRepository>): AuthRepository = pick(r, d)
    @Provides @Singleton fun workspace(r: Provider<WorkspaceRepositoryImpl>, d: Provider<DemoWorkspaceRepository>): WorkspaceRepository = pick(r, d)
    @Provides @Singleton fun invitations(r: Provider<InvitationRepositoryImpl>, d: Provider<DemoInvitationRepository>): InvitationRepository = pick(r, d)
    @Provides @Singleton fun branches(r: Provider<BranchRepositoryImpl>, d: Provider<DemoBranchRepository>): BranchRepository = pick(r, d)
    @Provides @Singleton fun lists(r: Provider<ListRepositoryImpl>, d: Provider<DemoListRepository>): ListRepository = pick(r, d)
    @Provides @Singleton fun items(r: Provider<ItemRepositoryImpl>, d: Provider<DemoItemRepository>): ItemRepository = pick(r, d)
    @Provides @Singleton fun activity(r: Provider<ActivityRepositoryImpl>, d: Provider<DemoActivityRepository>): ActivityRepository = pick(r, d)
    @Provides @Singleton fun notifications(r: Provider<NotificationRepositoryImpl>, d: Provider<DemoNotificationRepository>): NotificationRepository = pick(r, d)
    @Provides @Singleton fun sync(r: Provider<SyncRepositoryImpl>, d: Provider<DemoSyncRepository>): SyncRepository = pick(r, d)
    @Provides @Singleton fun plans(r: Provider<PlanRepositoryImpl>, d: Provider<DemoPlanRepository>): PlanRepository = pick(r, d)
    @Provides @Singleton fun customers(r: Provider<com.jeeb.app.data.repository.CustomerRepositoryImpl>, d: Provider<DemoCustomerRepository>): com.jeeb.app.domain.repository.CustomerRepository = pick(r, d)
    @Provides @Singleton fun support(r: Provider<com.jeeb.app.data.repository.SupportRepositoryImpl>, d: Provider<com.jeeb.app.data.demo.DemoSupportRepository>): com.jeeb.app.domain.repository.SupportRepository = pick(r, d)
}

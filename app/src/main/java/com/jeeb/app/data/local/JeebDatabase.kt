package com.jeeb.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        MembershipEntity::class, MemberEntity::class, BranchEntity::class, ListEntity::class,
        ItemEntity::class, ActivityEntity::class, NotificationEntity::class, PendingOpEntity::class,
        SyncFailureEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class JeebDatabase : RoomDatabase() {
    abstract fun membershipDao(): MembershipDao
    abstract fun memberDao(): MemberDao
    abstract fun branchDao(): BranchDao
    abstract fun listDao(): ListDao
    abstract fun itemDao(): ItemDao
    abstract fun activityDao(): ActivityDao
    abstract fun notificationDao(): NotificationDao
    abstract fun pendingOpDao(): PendingOpDao
    abstract fun syncFailureDao(): SyncFailureDao
}

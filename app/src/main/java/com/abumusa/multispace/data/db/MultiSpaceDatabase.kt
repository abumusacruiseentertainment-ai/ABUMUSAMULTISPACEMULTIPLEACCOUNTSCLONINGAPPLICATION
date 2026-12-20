package com.abumusa.multispace.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local metadata store. Third-party credentials, messages and passwords are deliberately NOT stored:
 * each cloned instance keeps its own login session inside its Android profile, managed by Android.
 */
@Database(
    entities = [
        CloneInstanceEntity::class,
        DeviceProfileEntity::class,
        AppCatalogEntity::class,
        PolicyEntity::class,
        NotificationRecordEntity::class,
        AuditLogEntity::class,
        ErrorReportEntity::class,
        AnnouncementEntity::class,
        LocalAccountEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class MultiSpaceDatabase : RoomDatabase() {

    abstract fun instanceDao(): InstanceDao
    abstract fun profileDao(): ProfileDao
    abstract fun catalogDao(): CatalogDao
    abstract fun policyDao(): PolicyDao
    abstract fun notificationDao(): NotificationDao
    abstract fun adminDao(): AdminDao

    companion object {
        private const val NAME = "multispace.db"

        fun build(context: Context): MultiSpaceDatabase =
            Room.databaseBuilder(context.applicationContext, MultiSpaceDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build()
    }
}

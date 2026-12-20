package com.abumusa.multispace.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface InstanceDao {
    @Query("SELECT * FROM clone_instances ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<CloneInstanceEntity>>

    @Query("SELECT * FROM clone_instances WHERE lastLaunchedAt IS NOT NULL ORDER BY lastLaunchedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<CloneInstanceEntity>>

    @Query("SELECT * FROM clone_instances WHERE lastLaunchedAt IS NOT NULL ORDER BY launchCount DESC, createdAt ASC LIMIT :limit")
    fun observeFrequent(limit: Int): Flow<List<CloneInstanceEntity>>

    @Query("SELECT * FROM clone_instances ORDER BY createdAt ASC")
    suspend fun all(): List<CloneInstanceEntity>

    @Query("SELECT * FROM clone_instances WHERE id = :id")
    suspend fun byId(id: Long): CloneInstanceEntity?

    @Query("SELECT * FROM clone_instances WHERE packageName = :packageName ORDER BY createdAt ASC")
    suspend fun forPackage(packageName: String): List<CloneInstanceEntity>

    @Query("SELECT * FROM clone_instances WHERE packageName = :packageName AND userSerial = :userSerial LIMIT 1")
    suspend fun findByPackageAndUser(packageName: String, userSerial: Int): CloneInstanceEntity?

    @Query("SELECT * FROM clone_instances WHERE userSerial = :userSerial")
    suspend fun forUser(userSerial: Int): List<CloneInstanceEntity>

    @Query("SELECT COUNT(*) FROM clone_instances WHERE state != 'ARCHIVED'")
    suspend fun countActive(): Int

    @Query("SELECT COUNT(*) FROM clone_instances WHERE packageName = :packageName AND state != 'ARCHIVED'")
    suspend fun countForPackage(packageName: String): Int

    @Query("SELECT COUNT(*) FROM clone_instances WHERE userSerial = :userSerial AND state != 'ARCHIVED'")
    suspend fun countForUser(userSerial: Int): Int

    @Insert
    suspend fun insert(entity: CloneInstanceEntity): Long

    @Update
    suspend fun update(entity: CloneInstanceEntity)

    @Query("DELETE FROM clone_instances WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM device_profiles ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<DeviceProfileEntity>>

    @Query("SELECT * FROM device_profiles ORDER BY createdAt ASC")
    suspend fun all(): List<DeviceProfileEntity>

    @Query("SELECT * FROM device_profiles WHERE state = 'ACTIVE' ORDER BY createdAt ASC")
    suspend fun active(): List<DeviceProfileEntity>

    @Query("SELECT * FROM device_profiles WHERE userSerial = :userSerial LIMIT 1")
    suspend fun byUserSerial(userSerial: Int): DeviceProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DeviceProfileEntity)

    @Query("UPDATE device_profiles SET state = :state WHERE id = :id")
    suspend fun setState(id: String, state: String)

    @Query("DELETE FROM device_profiles WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface CatalogDao {
    @Query("SELECT * FROM app_catalog ORDER BY label COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<AppCatalogEntity>>

    @Query("SELECT * FROM app_catalog ORDER BY label COLLATE NOCASE ASC")
    suspend fun all(): List<AppCatalogEntity>

    @Query("SELECT * FROM app_catalog WHERE packageName = :packageName LIMIT 1")
    suspend fun byPackage(packageName: String): AppCatalogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<AppCatalogEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: AppCatalogEntity)

    @Query("DELETE FROM app_catalog WHERE lastScannedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM app_catalog")
    suspend fun clear()
}

@Dao
interface PolicyDao {
    @Query("SELECT * FROM policy WHERE id = 1 LIMIT 1")
    fun observe(): Flow<PolicyEntity?>

    @Query("SELECT * FROM policy WHERE id = 1 LIMIT 1")
    suspend fun get(): PolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PolicyEntity)
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notification_records ORDER BY postedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<NotificationRecordEntity>>

    @Query("SELECT COUNT(*) FROM notification_records WHERE suppressed = 0")
    fun observeCount(): Flow<Int>

    @Insert
    suspend fun insert(entity: NotificationRecordEntity): Long

    @Query("DELETE FROM notification_records WHERE instanceId = :instanceId")
    suspend fun deleteForInstance(instanceId: Long)

    @Query("DELETE FROM notification_records WHERE postedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("DELETE FROM notification_records")
    suspend fun clear()
}

@Dao
interface AdminDao {
    @Query("SELECT * FROM audit_log ORDER BY timestamp DESC LIMIT :limit")
    fun observeAudit(limit: Int): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insertAudit(entry: AuditLogEntity)

    @Query("SELECT * FROM error_reports ORDER BY timestamp DESC LIMIT :limit")
    fun observeErrors(limit: Int): Flow<List<ErrorReportEntity>>

    @Insert
    suspend fun insertError(entry: ErrorReportEntity)

    @Query("DELETE FROM error_reports WHERE timestamp < :cutoff")
    suspend fun deleteErrorsOlderThan(cutoff: Long)

    @Query("DELETE FROM error_reports")
    suspend fun clearErrors()

    @Query("SELECT * FROM announcements ORDER BY pinned DESC, publishedAt DESC")
    fun observeAnnouncements(): Flow<List<AnnouncementEntity>>

    @Insert
    suspend fun insertAnnouncement(entry: AnnouncementEntity): Long

    @Query("DELETE FROM announcements WHERE id = :id")
    suspend fun deleteAnnouncement(id: Long)

    @Query("UPDATE announcements SET active = :active WHERE id = :id")
    suspend fun setAnnouncementActive(id: Long, active: Boolean)

    @Query("SELECT * FROM local_accounts ORDER BY createdAt ASC")
    fun observeAccounts(): Flow<List<LocalAccountEntity>>

    @Query("SELECT * FROM local_accounts ORDER BY createdAt ASC")
    suspend fun accounts(): List<LocalAccountEntity>

    @Insert
    suspend fun insertAccount(entry: LocalAccountEntity): Long

    @Query("UPDATE local_accounts SET role = :role WHERE id = :id")
    suspend fun setAccountRole(id: Long, role: String)

    @Query("UPDATE local_accounts SET isActive = :active WHERE id = :id")
    suspend fun setAccountActive(id: Long, active: Boolean)

    @Delete
    suspend fun deleteAccount(entry: LocalAccountEntity)

    @Query("UPDATE local_accounts SET cloudLinked = :linked, email = :email WHERE id = :id")
    suspend fun setCloudLink(id: Long, linked: Boolean, email: String?)
}

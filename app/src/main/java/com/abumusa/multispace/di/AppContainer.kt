package com.abumusa.multispace.di

import android.content.Context
import com.abumusa.multispace.data.cloud.CloudSync
import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.data.prefs.SettingsStore
import com.abumusa.multispace.data.repo.AdminRepository
import com.abumusa.multispace.data.repo.CatalogRepository
import com.abumusa.multispace.data.repo.InstanceRepository
import com.abumusa.multispace.data.repo.NotificationRepository
import com.abumusa.multispace.data.repo.PolicyRepository
import com.abumusa.multispace.engine.AndroidCloningEngine
import com.abumusa.multispace.engine.CloningEngine
import com.abumusa.multispace.engine.ProvisioningManager
import com.abumusa.multispace.engine.StorageInspector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container (no annotation processing framework needed for an app this size). */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val database: MultiSpaceDatabase = MultiSpaceDatabase.build(appContext)
    val settings: SettingsStore = SettingsStore(appContext)
    val secure = com.abumusa.multispace.security.SecureStore(appContext)
    val admin: AdminRepository = AdminRepository(database, secure)
    val policy: PolicyRepository = PolicyRepository(database, admin)
    val catalog: CatalogRepository = CatalogRepository(appContext, database)
    val storage: StorageInspector = StorageInspector(appContext)
    val provisioning: ProvisioningManager = ProvisioningManager(appContext)
    val engine: CloningEngine = AndroidCloningEngine(appContext, provisioning, storage, database)
    val instances: InstanceRepository = InstanceRepository(database, engine, policy, admin, secure, catalog)
    val notifications: NotificationRepository = NotificationRepository(appContext, database, settings, policy, admin)
    val cloud: CloudSync = CloudSync(appContext, settings, secure)
    val updates: com.abumusa.multispace.data.cloud.UpdateChecker =
        com.abumusa.multispace.data.cloud.UpdateChecker()

    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One-time startup work: seed policy/account rows and let our listener see work-profile posts. */
    fun start() {
        appScope.launch {
            runCatching { admin.ensureSeed() }
            runCatching { policy.current() }
            runCatching { provisioning.allowOwnNotificationListener() }
        }
    }
}

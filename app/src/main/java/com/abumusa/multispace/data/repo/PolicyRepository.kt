package com.abumusa.multispace.data.repo

import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.data.db.PolicyDao
import com.abumusa.multispace.data.db.PolicyEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Single-row administrator policy, persisted in Room and applied by the cloning engine. */
class PolicyRepository(
    db: MultiSpaceDatabase,
    private val admin: AdminRepository
) {
    private val dao: PolicyDao = db.policyDao()

    val policy: Flow<PolicyEntity> = dao.observe().map { it ?: PolicyEntity() }

    suspend fun current(): PolicyEntity {
        val existing = dao.get()
        if (existing != null) return existing
        val seed = PolicyEntity(updatedAt = System.currentTimeMillis())
        dao.upsert(seed)
        return seed
    }

    suspend fun update(transform: (PolicyEntity) -> PolicyEntity): PolicyEntity {
        val before = current()
        val next = transform(before).copy(
            id = 1,
            maxInstancesPerApp = transform(before).maxInstancesPerApp.coerceIn(1, 10),
            globalMaxInstances = transform(before).globalMaxInstances.coerceIn(1, 50),
            maxProfiles = transform(before).maxProfiles.coerceIn(1, 8),
            updatedAt = System.currentTimeMillis()
        )
        dao.upsert(next)
        admin.audit(
            actor = ACTOR_ADMIN,
            action = "policy_updated",
            details = "perApp=${next.maxInstancesPerApp} global=${next.globalMaxInstances} profiles=${next.maxProfiles} " +
                "cloning=${next.cloningEnabled} notifications=${next.notificationsCaptureEnabled} tier=${next.subscriptionTier}"
        )
        return next
    }

    companion object {
        const val ACTOR_ADMIN = "administrator"
        const val ACTOR_SYSTEM = "system"
        const val ACTOR_USER = "user"
    }
}

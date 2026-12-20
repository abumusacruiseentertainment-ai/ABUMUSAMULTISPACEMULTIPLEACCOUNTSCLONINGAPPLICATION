package com.abumusa.multispace.data.repo

import com.abumusa.multispace.data.db.AdminDao
import com.abumusa.multispace.data.db.AnnouncementEntity
import com.abumusa.multispace.data.db.AuditLogEntity
import com.abumusa.multispace.data.db.ErrorReportEntity
import com.abumusa.multispace.data.db.LocalAccountEntity
import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.domain.AppRole
import com.abumusa.multispace.domain.PinHasher
import com.abumusa.multispace.domain.Severity
import com.abumusa.multispace.security.SecureStore
import kotlinx.coroutines.flow.Flow

/**
 * Administrator data: audit trail, error reports, announcements, local accounts and the admin PIN.
 * Administrators can never see third-party passwords or messages because Multi Space never stores
 * them: each cloned account authenticates inside its own Android profile.
 */
class AdminRepository(
    private val db: MultiSpaceDatabase,
    private val secure: SecureStore
) {
    private val dao: AdminDao = db.adminDao()

    val audit: Flow<List<AuditLogEntity>> = dao.observeAudit(200)
    val errors: Flow<List<ErrorReportEntity>> = dao.observeErrors(200)
    val announcements: Flow<List<AnnouncementEntity>> = dao.observeAnnouncements()
    val accounts: Flow<List<LocalAccountEntity>> = dao.observeAccounts()

    suspend fun ensureSeed() {
        if (dao.accounts().isEmpty()) {
            dao.insertAccount(
                LocalAccountEntity(
                    displayName = "Device owner",
                    email = null,
                    role = AppRole.OWNER,
                    createdAt = System.currentTimeMillis(),
                    isActive = true
                )
            )
        }
    }

    suspend fun audit(actor: String, action: String, details: String) {
        dao.insertAudit(
            AuditLogEntity(
                timestamp = System.currentTimeMillis(),
                actor = actor,
                action = action,
                details = details.take(600)
            )
        )
    }

    suspend fun reportError(source: String, message: String, severity: Severity = Severity.WARNING, throwable: Throwable? = null) {
        dao.insertError(
            ErrorReportEntity(
                timestamp = System.currentTimeMillis(),
                severity = severity,
                source = source,
                message = message.take(400),
                stackTrace = throwable?.stackTraceToString()?.take(4000)
            )
        )
        // Keep the table bounded so monitoring never grows without limit.
        dao.deleteErrorsOlderThan(System.currentTimeMillis() - ERROR_RETENTION_MS)
    }

    suspend fun clearErrors() = dao.clearErrors()

    suspend fun addAnnouncement(title: String, body: String, pinned: Boolean = false) {
        val cleanTitle = title.trim().take(80)
        val cleanBody = body.trim().take(600)
        if (cleanTitle.isEmpty() || cleanBody.isEmpty()) return
        dao.insertAnnouncement(
            AnnouncementEntity(
                title = cleanTitle,
                body = cleanBody,
                publishedAt = System.currentTimeMillis(),
                active = true,
                pinned = pinned
            )
        )
    }

    suspend fun setAnnouncementActive(id: Long, active: Boolean) = dao.setAnnouncementActive(id, active)

    suspend fun deleteAnnouncement(id: Long) = dao.deleteAnnouncement(id)

    suspend fun addAccount(displayName: String, email: String?, role: AppRole) {
        val name = displayName.trim().take(50)
        if (name.isEmpty()) return
        dao.insertAccount(
            LocalAccountEntity(
                displayName = name,
                email = email?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
                role = role,
                createdAt = System.currentTimeMillis(),
                isActive = true
            )
        )
    }

    suspend fun setAccountRole(id: Long, role: AppRole) = dao.setAccountRole(id, role.name)

    suspend fun setAccountActive(id: Long, active: Boolean) = dao.setAccountActive(id, active)

    suspend fun deleteAccount(account: LocalAccountEntity) {
        val all = dao.accounts()
        if (all.count { it.role == AppRole.OWNER && it.isActive } <= 1 && account.role == AppRole.OWNER) return
        dao.deleteAccount(account)
    }

    suspend fun setCloudLink(id: Long, linked: Boolean, email: String?) = dao.setCloudLink(id, linked, email)

    // ---------------------------------------------------------------- admin gate

    fun hasAdminPin(): Boolean = secure.adminPinHash() != null

    fun setAdminPin(pin: String): Boolean {
        if (!PinHasher.isValidPin(pin)) return false
        secure.setAdminPinHash(PinHasher.hash(pin))
        return true
    }

    fun clearAdminPin() = secure.setAdminPinHash(null)

    fun verifyAdminPin(pin: String): Boolean = PinHasher.verify(pin, secure.adminPinHash())

    private companion object {
        const val ERROR_RETENTION_MS = 14L * 24L * 60L * 60L * 1000L
    }
}

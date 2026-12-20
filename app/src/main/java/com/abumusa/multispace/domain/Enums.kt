package com.abumusa.multispace.domain

/** Lifecycle of a cloned instance row. Only ACTIVE means Android confirms the package exists in the slot. */
enum class InstanceState { PENDING_INSTALL, ACTIVE, UNAVAILABLE, ARCHIVED }

/** Which Android isolation container hosts an instance. */
enum class ProfileKind { MANAGED_PROFILE, SECONDARY_USER }

enum class ProfileState { ACTIVE, PENDING, REMOVED }

/** How much isolation the device currently allows. */
enum class CloneBackend {
    /** Device owner: can create several secondary users, install and launch apps in them. */
    DEVICE_OWNER,
    /** Profile owner of a work profile: exactly one extra container. */
    MANAGED_PROFILE_OWNER,
    /** No admin privileges: cloning is not technically possible yet. */
    UNPROVISIONED
}

enum class SupportLevel { SUPPORTED, LIMITED, UNSUPPORTED }

enum class Severity { INFO, WARNING, ERROR, FATAL }

enum class AppRole { OWNER, ADMIN, OPERATOR }

enum class SubscriptionTier { FREE, PLUS, PRO }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class UpdateChannel { STABLE, BETA }

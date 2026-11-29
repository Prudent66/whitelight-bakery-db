package com.whitelight.bakery.model

import java.util.UUID

/** Mirrors public.audit_logs from 001_phase1_core_auth_rls.sql (append-only). */
data class AuditLog(
    val id: Long,
    val actorId: UUID? = null,
    val action: String,
    val entityType: String,
    val entityId: String? = null,
    val factoryId: UUID? = null,
    /** Raw JSON stored in the jsonb column. */
    val details: String? = null,
    val createdAt: String? = null,
)

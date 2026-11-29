package com.whitelight.bakery.model

import java.util.UUID

/** Mirrors public.profiles from 001_phase1_core_auth_rls.sql. */
data class UserProfile(
    val id: UUID,
    val fullName: String? = null,
    val role: UserRole = UserRole.STORE_KEEPER,
    val factoryId: UUID? = null,
    val isActive: Boolean = true,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

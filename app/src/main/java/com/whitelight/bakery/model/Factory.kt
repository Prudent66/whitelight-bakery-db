package com.whitelight.bakery.model

import java.util.UUID

/** Mirrors public.factories from 001_phase1_core_auth_rls.sql. */
data class Factory(
    val id: UUID,
    val code: String,
    val name: String,
    val isActive: Boolean = true,
    val createdAt: String? = null,
)

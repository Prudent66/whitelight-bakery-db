package com.whitelight.bakery.model

import java.util.UUID

/** Mirrors public.warehouses from 001_phase1_core_auth_rls.sql. */
data class Warehouse(
    val id: UUID,
    val factoryId: UUID,
    val code: String,
    val name: String,
    val isMain: Boolean = false,
    val createdAt: String? = null,
)

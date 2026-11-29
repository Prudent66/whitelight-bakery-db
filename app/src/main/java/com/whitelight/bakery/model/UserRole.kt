package com.whitelight.bakery.model

/** Mirrors the public.user_role Postgres enum. */
enum class UserRole(val value: String) {
    OWNER("owner"),
    FACTORY_MANAGER("factory_manager"),
    PRODUCTION_SUPERVISOR("production_supervisor"),
    STORE_KEEPER("store_keeper"),
    SALES_DELIVERY_OFFICER("sales_delivery_officer"),
    ACCOUNTS_PAYROLL_OFFICER("accounts_payroll_officer");

    companion object {
        fun from(value: String): UserRole =
            values().firstOrNull { it.value == value }
                ?: throw IllegalArgumentException("Unknown user role: $value")
    }
}

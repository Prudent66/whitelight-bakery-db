package com.whitelight.bakery

import com.whitelight.bakery.model.UserRole

/**
 * The Android app is the staff app and stays open to all six roles.
 * There is deliberately no owner-only gate here; that restriction exists only
 * in the desktopApp module.
 */
object AndroidAccessPolicy {
    val allowedRoles: Set<UserRole> = UserRole.values().toSet()

    fun canUseApp(role: UserRole): Boolean = role in allowedRoles
}

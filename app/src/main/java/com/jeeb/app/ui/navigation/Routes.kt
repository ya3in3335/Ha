package com.jeeb.app.ui.navigation

import kotlinx.serialization.Serializable

sealed interface Route {
    @Serializable data object Onboarding : Route
    @Serializable data object CreateWorkspace : Route
    @Serializable data class Join(val token: String? = null) : Route
    @Serializable data object Home : Route
    @Serializable data object Lists : Route
    @Serializable data object Branches : Route
    @Serializable data object Team : Route
    @Serializable data object Settings : Route
    @Serializable data class ListDetails(val ws: String, val listId: String) : Route
    @Serializable data class ListEditor(val ws: String, val listId: String? = null) : Route
    @Serializable data class ItemEditor(val ws: String, val listId: String, val itemId: String? = null, val branchId: String? = null) : Route
    @Serializable data object Invite : Route
    @Serializable data object Activity : Route
    @Serializable data object Notifications : Route
    @Serializable data object Profile : Route
    @Serializable data object Search : Route
    @Serializable data object Plans : Route
    @Serializable data object Support : Route
    // Delivery companies
    @Serializable data object Customers : Route
    @Serializable data class DeliveryMap(val focusId: String? = null) : Route
    @Serializable data class CustomerEditor(val ws: String, val id: String? = null) : Route
    @Serializable data object Invites : Route
    /** Appnova's services page, opened from the banner shown to unpaid workspaces. */
    @Serializable data object Appnova : Route
}

package com.example.navigation

enum class LibrarySection(val title: String) {
    HISTORY("History"),
    BOOKMARKS("Bookmarks"),
    DOWNLOADS("Downloads"),
    CLOSED_TABS("Closed Tabs")
}

sealed interface AuraDestination {
    data object Home : AuraDestination
    data object Browser : AuraDestination
    data object Tabs : AuraDestination
    data class Library(val initialSection: LibrarySection = LibrarySection.HISTORY) : AuraDestination
    data object Settings : AuraDestination
}

object AuraRoutes {
    const val ROUTE_HOME = "home"
    const val ROUTE_BROWSER = "browser"
    const val ROUTE_TABS = "tabs"
    const val ROUTE_LIBRARY = "library"
    const val ROUTE_SETTINGS = "settings"
}

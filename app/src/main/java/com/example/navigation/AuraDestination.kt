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
    data object WebsitePermissions : AuraDestination
    data object NotificationCenter : AuraDestination
    data object NotificationSettings : AuraDestination
    data object Login : AuraDestination
    data object Signup : AuraDestination
    data object ForgotPassword : AuraDestination
    data object AccountProfile : AuraDestination
    data object PrivateDnsAdBlocker : AuraDestination
    data object PrivateStorage : AuraDestination
    data object SavedPasswords : AuraDestination
    data object GhostControlCenter : AuraDestination
    data object AiAssistant : AuraDestination
    data object AiDownloadCenter : AuraDestination
    data class VeyraSearch(
        val initialTab: com.example.veyrasearch.model.VeyraSearchTab =
            com.example.veyrasearch.model.VeyraSearchTab.HOME,
        val initialQuery: String = ""
    ) : AuraDestination
    data class Premium(val highlightedFeature: com.example.premium.PremiumFeature? = null) : AuraDestination
    data object AdminControlCenter : AuraDestination
}

object AuraRoutes {
    const val ROUTE_HOME = "home"
    const val ROUTE_BROWSER = "browser"
    const val ROUTE_TABS = "tabs"
    const val ROUTE_LIBRARY = "library"
    const val ROUTE_SETTINGS = "settings"
    const val ROUTE_WEBSITE_PERMISSIONS = "website_permissions"
    const val ROUTE_NOTIFICATION_CENTER = "notification_center"
    const val ROUTE_NOTIFICATION_SETTINGS = "notification_settings"
    const val ROUTE_LOGIN = "login"
    const val ROUTE_SIGNUP = "signup"
    const val ROUTE_FORGOT_PASSWORD = "forgot_password"
    const val ROUTE_ACCOUNT_PROFILE = "account_profile"
    const val ROUTE_PRIVATE_DNS_AD_BLOCKER = "private_dns_ad_blocker"
    const val ROUTE_PRIVATE_STORAGE = "private_storage"
    const val ROUTE_SAVED_PASSWORDS = "saved_passwords"
    const val ROUTE_GHOST_CONTROL_CENTER = "ghost_control_center"
    const val ROUTE_AI_ASSISTANT = "ai_assistant"
    const val ROUTE_AI_DOWNLOAD_CENTER = "ai_download_center"
    const val ROUTE_VEYRA_SEARCH = "veyra_search"
    const val ROUTE_PREMIUM = "premium"
    const val ROUTE_ADMIN_CONTROL_CENTER = "admin_control_center"
}

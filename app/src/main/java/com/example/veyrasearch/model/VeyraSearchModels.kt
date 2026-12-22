package com.example.veyrasearch.model

import androidx.compose.runtime.Immutable

enum class VeyraSearchTab(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    WEBMASTER("Webmaster"),
    PROFILE("Profile")
}

enum class VeyraSearchCategory(val label: String) {
    WEB("Web"),
    IMAGES("Images"),
    NEWS("News")
}

enum class VeyraSafeSearchLevel(val label: String) {
    STRICT("Strict"),
    MODERATE("Moderate"),
    OFF("Off")
}

enum class VeyraTimeRange(val label: String) {
    ANY_TIME("Any time"),
    PAST_24_HOURS("Past 24h"),
    PAST_WEEK("Past week"),
    PAST_MONTH("Past month")
}

enum class VeyraSortOrder(val label: String) {
    RELEVANCE("Relevance"),
    NEWEST("Newest")
}

@Immutable
data class VeyraSearchFilters(
    val safeSearch: VeyraSafeSearchLevel = VeyraSafeSearchLevel.MODERATE,
    val timeRange: VeyraTimeRange = VeyraTimeRange.ANY_TIME,
    val sortOrder: VeyraSortOrder = VeyraSortOrder.RELEVANCE,
    val regionCode: String = "Global"
)

@Immutable
data class VeyraWebResult(
    val id: String,
    val title: String,
    val url: String,
    val displayDomain: String,
    val snippet: String,
    val description: String = "",
    val canonicalUrl: String? = null,
    val lastCrawledAt: String? = null,
    val score: Int = 0,
    val publishedAt: String? = null,
    val faviconUrl: String? = null
)

@Immutable
data class VeyraImageResult(
    val id: String,
    val title: String,
    val imageUrl: String,
    val sourcePageUrl: String,
    val sourceDomain: String,
    val width: Int = 0,
    val height: Int = 0
)

@Immutable
data class VeyraNewsResult(
    val id: String,
    val headline: String,
    val url: String,
    val publisherName: String,
    val summary: String,
    val publishedAt: String
)

@Immutable
data class VeyraAiOverviewSource(
    val title: String,
    val url: String,
    val domain: String
)

@Immutable
data class VeyraAiOverview(
    val summary: String,
    val emphasizedPhrases: List<String> = emptyList(),
    val sources: List<VeyraAiOverviewSource> = emptyList(),
    val supportsAudioPlayback: Boolean = false
)

sealed interface VeyraSearchResultState {
    data object Idle : VeyraSearchResultState
    data class Loading(val query: String, val category: VeyraSearchCategory) : VeyraSearchResultState
    data class Success(
        val query: String,
        val category: VeyraSearchCategory,
        val webResults: List<VeyraWebResult> = emptyList(),
        val imageResults: List<VeyraImageResult> = emptyList(),
        val newsResults: List<VeyraNewsResult> = emptyList(),
        val totalResults: Int = 0,
        val page: Int = 1,
        val totalPages: Int = 1,
        val hasNextPage: Boolean = false,
        val relatedSearches: List<String> = emptyList(),
        val aiOverview: VeyraAiOverview? = null
    ) : VeyraSearchResultState

    data class Empty(val query: String, val category: VeyraSearchCategory) : VeyraSearchResultState
    data class BackendNotConfigured(
        val query: String,
        val category: VeyraSearchCategory,
        val detail: String
    ) : VeyraSearchResultState

    data class Error(
        val query: String,
        val category: VeyraSearchCategory,
        val message: String,
        val isOffline: Boolean = false
    ) : VeyraSearchResultState
}

enum class WebmasterVerificationMethod(
    val title: String,
    val shortLabel: String
) {
    HTML_FILE("HTML File Upload", "HTML File"),
    HTML_META_TAG("HTML Meta Tag", "Meta Tag"),
    DNS_TXT("DNS TXT Record", "DNS TXT");

    companion object {
        fun fromRaw(raw: String?): WebmasterVerificationMethod {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HTML_META_TAG
        }
    }
}

enum class WebmasterVerificationStatus(
    val firestoreValue: String,
    val displayLabel: String
) {
    PENDING_VERIFICATION("PENDING_VERIFICATION", "Pending verification"),
    VERIFIED("VERIFIED", "Verified"),
    VERIFICATION_FAILED("VERIFICATION_FAILED", "Verification failed");

    companion object {
        fun fromRaw(raw: String?): WebmasterVerificationStatus {
            return entries.firstOrNull {
                it.firestoreValue.equals(raw, ignoreCase = true) ||
                    it.name.equals(raw, ignoreCase = true)
            } ?: PENDING_VERIFICATION
        }
    }
}

enum class WebmasterErrorCode {
    DOMAIN_ALREADY_VERIFIED_BY_YOU,
    DOMAIN_ALREADY_CLAIMED,
    PENDING_VERIFICATION_EXISTS,
    INVALID_DOMAIN,
    AUTH_REQUIRED,
    PERMISSION_DENIED,
    REGISTRATION_FAILED;

    companion object {
        fun fromRaw(raw: String?): WebmasterErrorCode? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
        }
    }
}

@Immutable
data class SubmittedWebsiteRecord(
    val id: String,
    val domain: String,
    val verificationToken: String,
    val selectedMethod: WebmasterVerificationMethod,
    val isVerified: Boolean = false,
    val backendStatus: String = "Pending verification",
    val sitemapUrl: String? = null,
    val robotsStatus: String = "Not fetched yet",
    val indexedPagesCount: Int? = null,
    val crawlHistoryNote: String = "No crawl runs recorded yet",
    // Phase 2 live Firestore fields
    val ownerUid: String = "",
    val verificationStatus: WebmasterVerificationStatus =
        if (isVerified) WebmasterVerificationStatus.VERIFIED else WebmasterVerificationStatus.PENDING_VERIFICATION,
    val verificationTokenHash: String = "",
    val robotsUrl: String = "https://$domain/robots.txt",
    val crawlDelaySeconds: Int? = null,
    val sitemapDiscoveryStatus: String = "Not submitted",
    val verificationFailureReason: String? = null,
    val createdAtEpochMs: Long? = null,
    val verifiedAtEpochMs: Long? = null,
    val lastCrawledAtEpochMs: Long? = null,
    val hasLocalRawToken: Boolean = verificationToken.isNotBlank()
)

@Immutable
data class WebsiteVerificationLogItem(
    val verificationId: String,
    val websiteId: String,
    val normalizedDomain: String,
    val method: WebmasterVerificationMethod,
    val status: String,
    val reason: String?,
    val checkedAtEpochMs: Long?
)

@Immutable
data class WebmasterSitemapItem(
    val sitemapId: String,
    val websiteId: String,
    val normalizedDomain: String,
    val sitemapUrl: String,
    val kind: String,
    val discoveryStatus: String,
    val discoveredUrlCount: Int,
    val childSitemapCount: Int,
    val errorMessage: String? = null
)

@Immutable
data class IndexedPageItem(
    val pageId: String,
    val websiteId: String,
    val url: String,
    val canonicalUrl: String?,
    val title: String?,
    val status: String,
    val robotsAllowed: Boolean,
    val httpStatus: Int?,
    val reason: String? = null
)

@Immutable
data class CrawlJobItem(
    val jobId: String,
    val websiteId: String,
    val targetUrl: String,
    val source: String,
    val status: String,
    val robotsAllowed: Boolean,
    val note: String? = null
)

@Immutable
data class CrawlLogItem(
    val logId: String,
    val websiteId: String,
    val eventType: String,
    val targetUrl: String?,
    val status: String,
    val message: String,
    val createdAtEpochMs: Long?
)

@Immutable
data class RemovalRequestItem(
    val requestId: String,
    val websiteId: String,
    val targetUrl: String,
    val reason: String,
    val status: String,
    val createdAtEpochMs: Long?
)

@Immutable
data class UrlInspectionDraft(
    val targetUrl: String = "",
    val lastCheckedAt: Long? = null,
    val statusNote: String? = null,
    val error: String? = null,
    val canonicalUrl: String? = null,
    val robotsAllowed: Boolean? = null,
    val indexStatusLabel: String? = null,
    val httpStatus: Int? = null
)

@Immutable
data class SavedSearchEntry(
    val id: String,
    val query: String,
    val category: VeyraSearchCategory,
    val savedAtMs: Long
)

@Immutable
data class VeyraDiscoveryTopic(
    val query: String,
    val categoryLabel: String
)

@Immutable
data class VeyraDiscoveryCard(
    val title: String,
    val description: String,
    val query: String,
    val badge: String
)

@Immutable
data class VeyraIndexStats(
    val indexedPagesCount: Int = 0,
    val queuedCrawlJobs: Int = 0,
    val crawlingJobsCount: Int = 0,
    val failedJobsCount: Int = 0,
    val blockedJobsCount: Int = 0,
    val noindexJobsCount: Int = 0,
    val discoveredJobsCount: Int = 0,
    val sitemapsCount: Int = 0,
    val status: String = "operational"
)

@Immutable
data class VeyraSearchUiState(
    val activeTab: VeyraSearchTab = VeyraSearchTab.HOME,
    val homeDraftQuery: String = "",
    val searchQuery: String = "",
    val activeCategory: VeyraSearchCategory = VeyraSearchCategory.WEB,
    val filters: VeyraSearchFilters = VeyraSearchFilters(),
    val currentPage: Int = 1,
    val resultsState: VeyraSearchResultState = VeyraSearchResultState.Idle,
    val recentSearches: List<String> = emptyList(),
    val savedSearches: List<SavedSearchEntry> = emptyList(),
    val saveSearchHistoryEnabled: Boolean = true,
    val showFiltersPanel: Boolean = false,
    val isSearchBackendConnected: Boolean = false,
    val searchSuggestions: List<String> = emptyList(),
    val isSuggestionsLoading: Boolean = false,
    val suggestionsError: String? = null,
    val searchIndexStats: VeyraIndexStats? = null,
    // Webmaster state (Phase 2 Firestore + Server Verification Worker)
    val isWebmasterCloudConnected: Boolean = false,
    val isWebmasterBackendWorkerConfigured: Boolean = false,
    val webmasterAuthenticatedUid: String? = null,
    val webmasterAddFormVisible: Boolean = false,
    val webmasterDomainInput: String = "",
    val webmasterDomainError: String? = null,
    val isWebmasterLoading: Boolean = false,
    val isWebmasterSubmitting: Boolean = false,
    val isWebmasterVerifying: Boolean = false,
    val isSitemapDiscovering: Boolean = false,
    val isCrawlRunning: Boolean = false,
    val isRetryingFailed: Boolean = false,
    val isStatsRefreshing: Boolean = false,
    val isUrlInspecting: Boolean = false,
    val isSubmittingRemoval: Boolean = false,
    val webmasterError: String? = null,
    val webmasterRegistrationCode: WebmasterErrorCode? = null,
    val webmasterActionBanner: String? = null,
    val submittedSites: List<SubmittedWebsiteRecord> = emptyList(),
    val selectedSiteId: String? = null,
    val sitemapInput: String = "",
    val sitemapFeedback: String? = null,
    val urlInspection: UrlInspectionDraft = UrlInspectionDraft(),
    val pendingCrawlRequests: List<String> = emptyList(),
    val webmasterVerifications: List<WebsiteVerificationLogItem> = emptyList(),
    val webmasterSitemaps: List<WebmasterSitemapItem> = emptyList(),
    val webmasterIndexedPages: List<IndexedPageItem> = emptyList(),
    val webmasterCrawlJobs: List<CrawlJobItem> = emptyList(),
    val webmasterCrawlLogs: List<CrawlLogItem> = emptyList(),
    val webmasterRemovalRequests: List<RemovalRequestItem> = emptyList(),
    val removalTargetUrlInput: String = "",
    val removalReasonInput: String = "",
    val removalFormError: String? = null,
    // Developer portal / API key section notice
    val developerPortalNotice: String? = null,
    val developerGateway: DeveloperGatewayUiState = DeveloperGatewayUiState(),
    // Account, Developer Account, Service Registry & Admin RBAC state
    val accountAdmin: AccountAdminUiState = AccountAdminUiState()
)

@Immutable
data class DeveloperApiKeyRecord(
    val keyId: String,
    val label: String,
    val keyPrefix: String,
    val status: String,
    val rateLimitPerMinute: Int = 60,
    val quotaPerDay: Int = 1000,
    val secretVersion: Int = 1,
    val createdAt: String? = null,
    val lastUsedAt: String? = null,
    val revokedAt: String? = null,
    val totalRequests: Int = 0,
    val requestsThisMinute: Int = 0,
    val requestsToday: Int = 0
)

@Immutable
data class DeveloperUsageSummary(
    val activeKeysCount: Int = 0,
    val revokedKeysCount: Int = 0,
    val totalRequests: Int = 0,
    val requestsToday: Int = 0,
    val requestsThisMinute: Int = 0,
    val dailyQuotaPerKey: Int = 1000,
    val rateLimitPerMinutePerKey: Int = 60
)

@Immutable
data class DeveloperApiLogEntry(
    val logId: String,
    val keyId: String,
    val endpoint: String,
    val method: String,
    val statusCode: Int,
    val queryLength: Int,
    val resultCount: Int,
    val latencyMs: Int,
    val createdAt: String? = null
)

@Immutable
data class DeveloperDocsInfo(
    val baseUrl: String,
    val searchEndpoint: String,
    val suggestEndpoint: String,
    val searchUrlTemplate: String,
    val openSearchUrl: String,
    val rateLimitPerMinute: Int = 60,
    val quotaPerDay: Int = 1000,
    val curlExample: String = "",
    val kotlinExample: String = "",
    val isLiveFromServer: Boolean = false
)

@Immutable
data class DeveloperGatewayUiState(
    val isLoading: Boolean = false,
    val isMutating: Boolean = false,
    val keys: List<DeveloperApiKeyRecord> = emptyList(),
    val usageSummary: DeveloperUsageSummary = DeveloperUsageSummary(),
    val recentLogs: List<DeveloperApiLogEntry> = emptyList(),
    val newlyCreatedApiKey: String? = null,
    val newlyCreatedKeyLabel: String? = null,
    val oneTimeSecretNotice: String? = null,
    val docs: DeveloperDocsInfo? = null,
    val isDocsExpanded: Boolean = false,
    val errorMessage: String? = null,
    val maxActiveKeysPerUser: Int = 10,
    val hasLoadedOnce: Boolean = false
)

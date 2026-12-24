package com.example.veyrasearch.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Monitor
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.auth.AuthSessionState
import com.example.auth.ProfileAvatarStorage
import com.example.homepage.discover.DiscoverCategory
import com.example.homepage.discover.DiscoverLanguage
import com.example.homepage.discover.DiscoverUiState
import com.example.veyrasearch.model.VeyraSearchCategory
import com.example.veyrasearch.model.VeyraSearchUiState
import com.example.veyrasearch.ui.devcenter.DevCenterSection
import com.example.veyrasearch.ui.profile.AdminDashboard
import com.example.veyrasearch.ui.profile.AvatarPreviewDialog
import com.example.veyrasearch.ui.profile.ConfirmProfileActionDialog
import com.example.veyrasearch.ui.profile.DeveloperAccountCard
import com.example.veyrasearch.ui.profile.DeveloperServiceCard
import com.example.veyrasearch.ui.profile.EditProfileBottomSheet
import com.example.veyrasearch.ui.profile.FeedPreferencesBottomSheet
import com.example.veyrasearch.ui.profile.LanguagePickerBottomSheet
import com.example.veyrasearch.ui.profile.LocationRegionBottomSheet
import com.example.veyrasearch.ui.profile.MyProfilePalette
import com.example.veyrasearch.ui.profile.ProfileAvatarImage
import com.example.veyrasearch.ui.profile.ProfileCardSurface
import com.example.veyrasearch.ui.profile.ProfileGroupLabel
import com.example.veyrasearch.ui.profile.rememberMyProfilePalette
import com.example.veyrasearch.ui.profile.rememberProfilePalette
import kotlinx.coroutines.launch

@Composable
fun VeyraProfileTab(
    uiState: VeyraSearchUiState,
    authSessionState: AuthSessionState,
    isAuthBusy: Boolean,
    authError: String?,
    isDesktopLayout: Boolean,
    onContinueWithGoogle: () -> Unit,
    onOpenEmailLogin: () -> Unit,
    onOpenSignup: () -> Unit,
    onOpenAccountSettings: () -> Unit,
    onSignOut: () -> Unit,
    onToggleSaveSearchHistory: (Boolean) -> Unit,
    onRunSearch: (String, VeyraSearchCategory) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onRemoveSavedSearch: (String) -> Unit,
    onOpenWebmaster: () -> Unit,
    onRequestApiKey: (String) -> Unit,
    onDismissDevPortalNotice: () -> Unit,
    onRefreshDeveloperPortal: () -> Unit = {},
    onRevokeApiKey: (String) -> Unit = {},
    onRegenerateApiKey: (String) -> Unit = {},
    onDismissNewApiKeySecret: () -> Unit = {},
    onToggleDeveloperDocs: () -> Unit = {},
    onCopyText: (String, String) -> Unit = { _, _ -> },
    onCreateDeveloperAccount: (String) -> Unit = {},
    onLoadAdminDashboard: () -> Unit = {},
    onLoadAdminUsers: (String) -> Unit = {},
    onSetAdminUserStatus: (String, String) -> Unit = { _, _ -> },
    onLoadAdminDevelopers: (String) -> Unit = {},
    onSetAdminDeveloperStatus: (String, String) -> Unit = { _, _ -> },
    onLoadAdminApiKeys: () -> Unit = {},
    onRevokeAdminApiKey: (String) -> Unit = {},
    onLoadAdminAuditLogs: () -> Unit = {},
    onDismissAccountAdminNotice: () -> Unit = {},
    onOpenDeveloperCenter: (DevCenterSection) -> Unit = {},
    // My Profile Redesign integrations (all optional-defaulted so existing callers/tests compile)
    onBack: (() -> Unit)? = null,
    onOpenAppSettings: () -> Unit = onOpenAccountSettings,
    onOpenFavourites: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenDisplaySettings: () -> Unit = onOpenAppSettings,
    onOpenSubscription: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onClearHistory: () -> Unit = onClearRecentSearches,
    preferredLanguage: String = "System default",
    onUpdatePreferredLanguage: (String) -> Unit = {},
    currentRegionCode: String = uiState.filters.regionCode,
    onUpdateRegionCode: (String) -> Unit = {},
    subscriptionStatusLabel: String? = null,
    discoverUiState: DiscoverUiState = DiscoverUiState(isInitialLoading = false),
    onToggleFeedInterest: (DiscoverCategory, Boolean) -> Unit = { _, _ -> },
    onToggleFeedLanguage: (DiscoverLanguage, Boolean) -> Unit = { _, _ -> },
    onResetFeedPersonalization: () -> Unit = {},
    onUpdateDisplayName: ((String, onSuccess: () -> Unit, onFailure: (String) -> Unit) -> Unit)? = null,
    onShowMessage: (String) -> Unit = {},
    isSuperAdmin: Boolean = false,
    onOpenAdminControlCenter: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = rememberMyProfilePalette()
    val legacyPalette = rememberProfilePalette()
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val authedUser = (authSessionState as? AuthSessionState.Authenticated)?.user
    val isSignedIn = authedUser != null
    val accountAdmin = uiState.accountAdmin
    val serverAccount = accountAdmin.accountInfo
    val hasBanner = !accountAdmin.notice.isNullOrBlank() || !accountAdmin.errorMessage.isNullOrBlank()

    var apiKeyLabelInput by rememberSaveable { mutableStateOf("") }
    var localAvatarVersion by remember { mutableStateOf(0) }
    val effectiveAvatarUri = remember(authedUser?.uid, authedUser?.photoUrl, localAvatarVersion) {
        ProfileAvatarStorage.resolveEffectiveAvatarUri(context, authedUser)
    }

    // Modal & dialog state
    var pendingAvatarUri by remember { mutableStateOf<Uri?>(null) }
    var isSavingAvatar by remember { mutableStateOf(false) }
    var avatarError by remember { mutableStateOf<String?>(null) }

    var showEditProfileSheet by rememberSaveable { mutableStateOf(false) }
    var editProfileError by remember { mutableStateOf<String?>(null) }
    var isSavingProfile by remember { mutableStateOf(false) }

    var showLanguageSheet by rememberSaveable { mutableStateOf(false) }
    var showLocationSheet by rememberSaveable { mutableStateOf(false) }
    var showFeedSheet by rememberSaveable { mutableStateOf(false) }
    var showClearCacheDialog by rememberSaveable { mutableStateOf(false) }
    var showClearHistoryDialog by rememberSaveable { mutableStateOf(false) }
    var showLogoutDialog by rememberSaveable { mutableStateOf(false) }

    // Zero-permission Android System Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            avatarError = null
            pendingAvatarUri = uri
        }
    }

    val openPhotoPicker: () -> Unit = {
        if (isSignedIn) {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        } else {
            onContinueWithGoogle()
        }
    }

    LaunchedEffect(authedUser?.uid) {
        localAvatarVersion++
    }

    val contentMaxWidth = 600.dp
    val wideCardMaxWidth = 860.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .then(if (!isDesktopLayout) Modifier.statusBarsPadding() else Modifier)
            .testTag("my_profile_root")
    ) {
        // ==================== 1. TOP HEADER BAR ====================
        MyProfileTopHeader(
            palette = palette,
            onBack = onBack ?: onOpenAppSettings,
            showBackButton = onBack != null,
            onOpenSettings = onOpenAppSettings
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("veyra_search_profile_tab"),
            contentPadding = PaddingValues(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (hasBanner) {
                item(key = "profile_admin_banner") {
                    val isError = !accountAdmin.errorMessage.isNullOrBlank()
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isError) legacyPalette.errorContainer else legacyPalette.primaryContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isError) legacyPalette.error.copy(alpha = 0.35f) else legacyPalette.primary.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = contentMaxWidth)
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = accountAdmin.errorMessage ?: accountAdmin.notice.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.primaryText,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissAccountAdminNotice,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss notice",
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ==================== 2. USER PROFILE SECTION ====================
            item(key = "my_profile_header_section") {
                MyProfileUserSection(
                    palette = palette,
                    user = authedUser,
                    effectiveAvatarUri = effectiveAvatarUri,
                    isAuthBusy = isAuthBusy,
                    authError = authError,
                    onAvatarOrBadgeClick = openPhotoPicker,
                    onEditProfileClick = {
                        editProfileError = null
                        showEditProfileSheet = true
                    },
                    onContinueWithGoogle = onContinueWithGoogle,
                    onOpenEmailLogin = onOpenEmailLogin,
                    onOpenSignup = onOpenSignup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = contentMaxWidth)
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                )
            }

            // ==================== 3. GROUPED PROFILE MENU ====================
            // Group 1 — Personal Library
            item(key = "menu_group_library") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = contentMaxWidth)
                ) {
                    MyProfileMenuRow(
                        icon = Icons.Outlined.FavoriteBorder,
                        label = "Favourites",
                        palette = palette,
                        onClick = onOpenFavourites,
                        testTag = "my_profile_row_favourites"
                    )
                    MyProfileMenuRow(
                        icon = Icons.Outlined.Download,
                        label = "Downloads",
                        palette = palette,
                        onClick = onOpenDownloads,
                        testTag = "my_profile_row_downloads"
                    )
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = palette.divider,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
            }

            // Group 2 — Preferences & Account
            item(key = "menu_group_preferences") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = contentMaxWidth)
                ) {
                    MyProfileMenuRow(
                        icon = Icons.Outlined.Language,
                        label = "Language",
                        trailingValue = preferredLanguage.takeIf { it != "System default" },
                        palette = palette,
                        onClick = { showLanguageSheet = true },
                        testTag = "my_profile_row_language"
                    )
                    MyProfileMenuRow(
                        icon = Icons.Outlined.LocationOn,
                        label = "Location",
                        trailingValue = currentRegionCode.takeIf { it.isNotBlank() && it != "Global" },
                        palette = palette,
                        onClick = { showLocationSheet = true },
                        testTag = "my_profile_row_location"
                    )
                    MyProfileMenuRow(
                        icon = Icons.Outlined.Monitor,
                        label = "Display",
                        palette = palette,
                        onClick = onOpenDisplaySettings,
                        testTag = "my_profile_row_display"
                    )
                    MyProfileMenuRow(
                        icon = Icons.Outlined.Newspaper,
                        label = "Feed Preference",
                        palette = palette,
                        onClick = { showFeedSheet = true },
                        testTag = "my_profile_row_feed"
                    )
                    MyProfileMenuRow(
                        icon = Icons.Outlined.CreditCard,
                        label = "Subscription",
                        trailingValue = subscriptionStatusLabel,
                        palette = palette,
                        onClick = onOpenSubscription,
                        testTag = "my_profile_row_subscription"
                    )
                    if (isSignedIn && isSuperAdmin) {
                        Spacer(Modifier.height(8.dp))
                        com.example.ui.admin.AdminControlCenterEntryCard(
                            onClick = onOpenAdminControlCenter,
                            modifier = Modifier.padding(horizontal = 16.dp),
                            testTagName = "my_profile_admin_control_center_card"
                        )
                    }
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = palette.divider,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                    )
                }
            }

            // Group 3 — Privacy & Session
            item(key = "menu_group_privacy") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = contentMaxWidth)
                ) {
                    MyProfileMenuRow(
                        icon = Icons.Outlined.DeleteOutline,
                        label = "Clear Cache",
                        palette = palette,
                        onClick = { showClearCacheDialog = true },
                        testTag = "my_profile_row_clear_cache"
                    )
                    MyProfileMenuRow(
                        icon = Icons.Outlined.History,
                        label = "Clear History",
                        palette = palette,
                        onClick = { showClearHistoryDialog = true },
                        testTag = "my_profile_row_clear_history"
                    )
                    if (isSignedIn) {
                        MyProfileMenuRow(
                            icon = Icons.AutoMirrored.Outlined.Logout,
                            label = "Log Out",
                            iconTint = palette.logoutIcon,
                            palette = palette,
                            onClick = { showLogoutDialog = true },
                            testTag = "my_profile_row_logout"
                        )
                    }
                }
            }

            // ==================== PRESERVED DEVELOPER & ADMIN INTEGRATIONS ====================
            item(key = "profile_section_divider") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = wideCardMaxWidth)
                        .padding(horizontal = 20.dp)
                        .padding(top = 24.dp, bottom = 8.dp)
                ) {
                    HorizontalDivider(thickness = 1.dp, color = palette.divider)
                    Spacer(modifier = Modifier.height(14.dp))
                    ProfileGroupLabel(
                        palette = legacyPalette,
                        text = "DEVELOPER • SERVICES & INTEGRATIONS"
                    )
                }
            }

            item(key = "profile_developer_center") {
                ProfileCardSurface(
                    palette = legacyPalette,
                    modifier = Modifier
                        .widthIn(max = wideCardMaxWidth)
                        .padding(horizontal = if (isDesktopLayout) 32.dp else 16.dp, vertical = 6.dp)
                        .testTag("veyra_profile_webmaster_access_card")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = legacyPalette.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = "Developer Center",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = legacyPalette.textPrimary
                            )
                            Text(
                                text = "Manage your VEYRA developer services and integrations.",
                                style = MaterialTheme.typography.bodySmall,
                                color = legacyPalette.textSecondary
                            )
                        }
                    }

                    accountAdmin.services.filter { it.available }.forEach { service ->
                        when (service.launchTarget) {
                            "WEBMASTER" -> DeveloperServiceCard(
                                palette = legacyPalette,
                                service = service,
                                statusDetail = if (isSignedIn) {
                                    "Connected: ${authedUser.email} • Properties: ${uiState.submittedSites.size} • Verified: ${uiState.submittedSites.count { it.isVerified }}"
                                } else {
                                    "Sign in to manage verified properties, indexing, and sitemaps."
                                },
                                primaryButtonLabel = "OPEN WEBMASTER",
                                onPrimaryClick = onOpenWebmaster
                            )

                            "SEARCH_API" -> DeveloperServiceCard(
                                palette = legacyPalette,
                                service = service,
                                statusDetail = "Active API Keys: ${uiState.developerGateway.usageSummary.activeKeysCount} • Total Requests: ${uiState.developerGateway.usageSummary.totalRequests}",
                                primaryButtonLabel = "Manage API Keys",
                                onPrimaryClick = {
                                    val devPortalIdx = listState.layoutInfo.totalItemsCount -
                                        (if (serverAccount?.canAccessAdmin == true) 3 else 2)
                                    scope.launch {
                                        listState.animateScrollToItem(index = devPortalIdx.coerceAtLeast(0))
                                    }
                                },
                                secondaryActions = listOf(
                                    "API Documentation" to { onOpenDeveloperCenter(DevCenterSection.OVERVIEW) },
                                    "API Playground" to { onOpenDeveloperCenter(DevCenterSection.PLAYGROUND) },
                                    "Refresh Usage" to onRefreshDeveloperPortal
                                )
                            )

                            else -> DeveloperServiceCard(
                                palette = legacyPalette,
                                service = service,
                                statusDetail = "Service status: ${service.status}"
                            )
                        }
                    }
                }
            }

            item(key = "profile_developer_account") {
                DeveloperAccountCard(
                    palette = legacyPalette,
                    isAuthenticated = isSignedIn,
                    isMutating = accountAdmin.isMutating,
                    developerAccount = accountAdmin.developerAccount,
                    defaultName = authedUser?.displayName.orEmpty(),
                    onCreateDeveloperAccount = onCreateDeveloperAccount,
                    modifier = Modifier
                        .widthIn(max = wideCardMaxWidth)
                        .padding(horizontal = if (isDesktopLayout) 32.dp else 16.dp, vertical = 6.dp)
                )
            }

            item(key = "profile_developer_portal") {
                DeveloperPortalCard(
                    apiKeyLabelInput = apiKeyLabelInput,
                    onApiKeyLabelChange = { apiKeyLabelInput = it },
                    isAuthenticated = isSignedIn,
                    gatewayState = uiState.developerGateway,
                    notice = uiState.developerPortalNotice,
                    onCreateApiKey = { label -> onRequestApiKey(label) },
                    onRefresh = onRefreshDeveloperPortal,
                    onRevokeKey = onRevokeApiKey,
                    onRegenerateKey = onRegenerateApiKey,
                    onDismissNewSecret = onDismissNewApiKeySecret,
                    onToggleDocs = onToggleDeveloperDocs,
                    onCopyText = onCopyText,
                    onDismissNotice = onDismissDevPortalNotice,
                    onOpenDeveloperCenter = onOpenDeveloperCenter,
                    modifier = Modifier
                        .widthIn(max = wideCardMaxWidth)
                        .padding(horizontal = if (isDesktopLayout) 32.dp else 16.dp, vertical = 6.dp)
                )
            }

            if (serverAccount != null && serverAccount.canAccessAdmin) {
                item(key = "group_admin") {
                    ProfileGroupLabel(
                        palette = legacyPalette,
                        text = "ADMINISTRATION • VERIFIED ACCESS",
                        modifier = Modifier
                            .widthIn(max = wideCardMaxWidth)
                            .padding(horizontal = if (isDesktopLayout) 32.dp else 16.dp, vertical = 6.dp)
                    )
                }
                item(key = "profile_admin_control_center") {
                    AdminDashboard(
                        palette = legacyPalette,
                        accountInfo = serverAccount,
                        state = accountAdmin,
                        onRefreshDashboard = onLoadAdminDashboard,
                        onLoadUsers = onLoadAdminUsers,
                        onSetUserStatus = onSetAdminUserStatus,
                        onLoadDevelopers = onLoadAdminDevelopers,
                        onSetDeveloperStatus = onSetAdminDeveloperStatus,
                        onLoadApiKeys = onLoadAdminApiKeys,
                        onRevokeApiKey = onRevokeAdminApiKey,
                        onLoadAuditLogs = onLoadAdminAuditLogs,
                        modifier = Modifier
                            .widthIn(max = wideCardMaxWidth)
                            .padding(horizontal = if (isDesktopLayout) 32.dp else 16.dp, vertical = 6.dp)
                    )
                }
            }

            // ==================== 4. BOTTOM FOOTER ====================
            item(key = "my_profile_version_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 28.dp, bottom = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "App version ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = 0.2.sp
                        ),
                        color = palette.footerText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("my_profile_version_footer")
                    )
                }
            }
        }
    }

    // ==================== DIALOGS & BOTTOM SHEETS ====================
    pendingAvatarUri?.let { uri ->
        val uid = authedUser?.uid
        AvatarPreviewDialog(
            previewUri = uri,
            isSaving = isSavingAvatar,
            errorMessage = avatarError,
            palette = palette,
            onDismiss = {
                pendingAvatarUri = null
                avatarError = null
            },
            onConfirmSave = {
                if (uid == null) {
                    pendingAvatarUri = null
                    return@AvatarPreviewDialog
                }
                isSavingAvatar = true
                avatarError = null
                scope.launch {
                    val result = ProfileAvatarStorage.saveAvatarFromPickerUri(context, uid, uri)
                    isSavingAvatar = false
                    result.onSuccess {
                        localAvatarVersion++
                        pendingAvatarUri = null
                        onShowMessage("Profile photo saved on this device.")
                    }.onFailure { err ->
                        avatarError = err.message ?: "Unable to save profile photo."
                    }
                }
            }
        )
    }

    if (showEditProfileSheet && authedUser != null) {
        EditProfileBottomSheet(
            user = authedUser,
            effectiveAvatarUri = effectiveAvatarUri,
            isSaving = isSavingProfile || isAuthBusy,
            errorMessage = editProfileError,
            palette = palette,
            onPickPhoto = openPhotoPicker,
            onSaveDisplayName = { newName ->
                if (onUpdateDisplayName == null) {
                    editProfileError = "Profile editing is unavailable in this screen state."
                    return@EditProfileBottomSheet
                }
                isSavingProfile = true
                editProfileError = null
                onUpdateDisplayName(
                    newName,
                    {
                        isSavingProfile = false
                        showEditProfileSheet = false
                        onShowMessage("Profile updated.")
                    },
                    { message ->
                        isSavingProfile = false
                        editProfileError = message
                    }
                )
            },
            onDismiss = {
                showEditProfileSheet = false
                editProfileError = null
            }
        )
    }

    if (showLanguageSheet) {
        LanguagePickerBottomSheet(
            currentLanguage = preferredLanguage,
            palette = palette,
            onSelectLanguage = { language ->
                onUpdatePreferredLanguage(language)
                onShowMessage("Language set to $language")
            },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showLocationSheet) {
        LocationRegionBottomSheet(
            currentRegion = currentRegionCode,
            palette = palette,
            onSelectRegion = { region ->
                onUpdateRegionCode(region)
                onShowMessage("Region set to $region")
            },
            onDismiss = { showLocationSheet = false }
        )
    }

    if (showFeedSheet) {
        FeedPreferencesBottomSheet(
            discoverUiState = discoverUiState,
            palette = palette,
            onToggleInterest = onToggleFeedInterest,
            onToggleLanguage = onToggleFeedLanguage,
            onResetPersonalization = onResetFeedPersonalization,
            onDismiss = { showFeedSheet = false }
        )
    }

    if (showClearCacheDialog) {
        ConfirmProfileActionDialog(
            title = "Clear Cache",
            message = "This removes temporary web, image, and HTTP cache files to free up space. Your saved passwords, bookmarks, downloads, accounts, and AI models will not be deleted.",
            confirmLabel = "Clear Cache",
            isDestructive = false,
            palette = palette,
            onConfirm = onClearCache,
            onDismiss = { showClearCacheDialog = false }
        )
    }

    if (showClearHistoryDialog) {
        ConfirmProfileActionDialog(
            title = "Clear History",
            message = "This deletes your browsing history and local search history. Your bookmarks, saved passwords, downloads, and cookies will not be affected.",
            confirmLabel = "Clear History",
            isDestructive = true,
            palette = palette,
            onConfirm = onClearHistory,
            onDismiss = { showClearHistoryDialog = false }
        )
    }

    if (showLogoutDialog) {
        ConfirmProfileActionDialog(
            title = "Log Out",
            message = "You will be signed out of your VEYRA account and session tokens will be cleared. Your local bookmarks, downloads, and browsing data will remain on this device.",
            confirmLabel = "Log Out",
            isDestructive = true,
            palette = palette,
            onConfirm = onSignOut,
            onDismiss = { showLogoutDialog = false }
        )
    }
}

@Composable
private fun MyProfileTopHeader(
    palette: MyProfilePalette,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 8.dp)
            .testTag("my_profile_top_header")
    ) {
        if (showBackButton) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(48.dp)
                    .testTag("my_profile_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = "Navigate back",
                    tint = palette.primaryText,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Text(
            text = "My Profile",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = palette.primaryText,
            modifier = Modifier.align(Alignment.Center)
        )

        IconButton(
            onClick = onOpenSettings,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(48.dp)
                .testTag("my_profile_settings_btn")
        ) {
            Icon(
                imageVector = Icons.Outlined.Settings,
                contentDescription = "Open Settings",
                tint = palette.primaryText,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun MyProfileUserSection(
    palette: MyProfilePalette,
    user: com.example.auth.AuthUserProfile?,
    effectiveAvatarUri: String?,
    isAuthBusy: Boolean,
    authError: String?,
    onAvatarOrBadgeClick: () -> Unit,
    onEditProfileClick: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    onOpenEmailLogin: () -> Unit,
    onOpenSignup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val editInteraction = remember { MutableInteractionSource() }
    val isEditPressed by editInteraction.collectIsPressedAsState()

    Row(
        modifier = modifier.testTag("veyra_profile_auth_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Left Column: 88dp Circular Avatar + Bottom-Right Camera Badge
        Box(modifier = Modifier.size(92.dp)) {
            ProfileAvatarImage(
                imageUri = effectiveAvatarUri,
                initials = user?.initials.orEmpty(),
                palette = palette,
                sizeDp = 88,
                contentDescription = if (user != null) "Profile photo, tap to change" else "Default avatar",
                modifier = Modifier
                    .align(Alignment.Center)
                    .border(1.dp, palette.divider, CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Change profile photo",
                        onClick = onAvatarOrBadgeClick
                    )
                    .testTag("my_profile_avatar")
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .minimumInteractiveComponentSize()
                    .size(30.dp)
                    .then(
                        if (palette.isDark) {
                            Modifier
                        } else {
                            Modifier.shadow(elevation = 3.dp, shape = CircleShape, clip = false)
                        }
                    )
                    .clip(CircleShape)
                    .background(palette.cameraBadgeBackground)
                    .border(1.dp, palette.cameraBadgeBorder, CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Update profile picture",
                        onClick = onAvatarOrBadgeClick
                    )
                    .testTag("my_profile_camera_badge"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CameraAlt,
                    contentDescription = "Change profile photo",
                    tint = palette.cameraBadgeIcon,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // Right Column: Real user details OR clean signed-out state
        if (user != null) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = user.displayName.ifBlank { user.email.substringBefore("@").ifBlank { "VEYRA User" } },
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("my_profile_display_name")
                )
                if (user.email.isNotBlank()) {
                    Text(
                        text = user.email,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = palette.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("my_profile_email")
                    )
                }
                if (user.isEmailVerified) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Verified,
                            contentDescription = null,
                            tint = palette.editButtonBackground,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Verified",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondaryText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(7.dp))
                Button(
                    onClick = onEditProfileClick,
                    interactionSource = editInteraction,
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isEditPressed) palette.editButtonPressed else palette.editButtonBackground,
                        contentColor = palette.editButtonText
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 40.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("my_profile_edit_btn")
                ) {
                    Text(
                        text = "Edit Profile",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.5.sp
                        )
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Sign in to VEYRA",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = palette.primaryText,
                    maxLines = 1
                )
                Text(
                    text = "Access your account, preferences, and developer tools.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!authError.isNullOrBlank()) {
                    Text(
                        text = authError,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.logoutIcon
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onContinueWithGoogle,
                        enabled = !isAuthBusy,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.editButtonBackground,
                            contentColor = palette.editButtonText
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("veyra_profile_google_signin_btn")
                    ) {
                        Text(
                            text = if (isAuthBusy) "Signing in..." else "Sign In",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
                        )
                    }
                    TextButton(
                        onClick = onOpenEmailLogin,
                        enabled = !isAuthBusy,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("veyra_profile_signin_btn")
                    ) {
                        Text(
                            text = "Email",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.secondaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MyProfileMenuRow(
    icon: ImageVector,
    label: String,
    palette: MyProfilePalette,
    onClick: () -> Unit,
    testTag: String,
    trailingValue: String? = null,
    iconTint: Color = palette.primaryText
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .background(if (isPressed) palette.pressedRowBackground else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = palette.primaryText.copy(alpha = 0.08f)),
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = if (trailingValue.isNullOrBlank()) label else "$label, $trailingValue"
            }
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!trailingValue.isNullOrBlank()) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.chevron,
            modifier = Modifier.size(20.dp)
        )
    }
}

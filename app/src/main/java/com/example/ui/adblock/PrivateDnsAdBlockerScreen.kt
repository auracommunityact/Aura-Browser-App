package com.example.ui.adblock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.adblock.AdBlockerUiState
import com.example.adblock.BlockCategory
import com.example.adblock.DnsProviderPreset
import com.example.adblock.DnsValidationResult
import com.example.adblock.PrivateDnsMode
import com.example.adblock.PrivateDnsValidator
import com.example.designsystem.VeyraTopBar

/**
 * VEYRA Private DNS & Built-in Ad Blocker Dashboard Screen.
 *
 * Scoped cleanly to VEYRA Browser's GeckoView engine (TRR DoH + built-in WebExtension
 * webRequest filtering) without interfering with Android system Private DNS.
 */
@Composable
fun PrivateDnsAdBlockerScreen(
    uiState: AdBlockerUiState,
    currentSiteUrl: String?,
    onMasterToggle: (Boolean) -> Unit,
    onModeSelected: (PrivateDnsMode) -> Unit,
    onPresetSelected: (DnsProviderPreset) -> Unit,
    onSaveCustomProvider: (String) -> DnsValidationResult,
    onTestConnectivity: (String?) -> Unit,
    onCategoryToggled: (BlockCategory, Boolean) -> Unit,
    onStrictDohToggled: (Boolean) -> Unit,
    onAddWhitelistDomain: (String) -> Boolean,
    onPauseSite: (String) -> Boolean,
    onRemoveWhitelistDomain: (String) -> Unit,
    onRestoreAllTemporary: () -> Unit,
    onRefreshBlocklists: () -> Unit,
    onResetStats: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var customInput by remember {
        mutableStateOf(
            uiState.config.customProviderInput.ifBlank { uiState.config.selectedPreset.dohUrl }
        )
    }
    var customInputError by remember { mutableStateOf<String?>(null) }
    var whitelistInput by remember { mutableStateOf("") }

    LaunchedEffect(uiState.config.customProviderInput) {
        if (uiState.config.customProviderInput.isNotBlank() && customInput != uiState.config.customProviderInput) {
            customInput = uiState.config.customProviderInput
            customInputError = null
        }
    }

    val currentSiteDomain = remember(currentSiteUrl) {
        currentSiteUrl?.let { PrivateDnsValidator.normalizeAllowlistDomain(it) }
    }
    val currentSiteEntry = remember(currentSiteDomain, uiState.whitelist) {
        if (currentSiteDomain == null) {
            null
        } else {
            uiState.whitelist.firstOrNull { entry ->
                !entry.isExpired() && (currentSiteDomain == entry.domain || currentSiteDomain.endsWith(".${entry.domain}"))
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            VeyraTopBar(
                title = stringResource(R.string.private_dns_screen_title),
                subtitle = stringResource(R.string.private_dns_screen_subtitle),
                onBack = onBack
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .imePadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .align(Alignment.TopCenter)
                    .navigationBarsPadding()
                    .testTag("private_dns_screen_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item(key = "hero") {
                    PrivateDnsHeroCard(
                        config = uiState.config,
                        health = uiState.health,
                        onMasterToggle = onMasterToggle,
                        onTestConnectivity = { onTestConnectivity(null) }
                    )
                }

                item(key = "stats") {
                    ProtectionStatsCard(
                        stats = uiState.stats,
                        isProtectionActive = uiState.config.isProtectionActive,
                        onResetStats = onResetStats
                    )
                }

                item(key = "mode_config") {
                    PrivateDnsModeConfigCard(
                        config = uiState.config,
                        customInput = customInput,
                        customInputError = customInputError,
                        isTesting = uiState.health.isTesting,
                        onModeSelected = onModeSelected,
                        onPresetSelected = { preset ->
                            customInput = preset.dohUrl
                            customInputError = null
                            onPresetSelected(preset)
                        },
                        onCustomInputChanged = { updated ->
                            customInput = updated
                            customInputError = null
                        },
                        onSaveCustomProvider = {
                            when (val result = onSaveCustomProvider(customInput)) {
                                is DnsValidationResult.Valid -> {
                                    customInput = result.dohUrl
                                    customInputError = null
                                }
                                is DnsValidationResult.Invalid -> {
                                    customInputError = result.reason
                                }
                            }
                        },
                        onTestCustomProvider = {
                            when (val result = PrivateDnsValidator.validateProviderInput(customInput)) {
                                is DnsValidationResult.Valid -> {
                                    customInputError = null
                                    onTestConnectivity(result.dohUrl)
                                }
                                is DnsValidationResult.Invalid -> {
                                    customInputError = result.reason
                                }
                            }
                        }
                    )
                }

                item(key = "protection_categories") {
                    ProtectionCategoriesCard(
                        config = uiState.config,
                        blocklist = uiState.blocklist,
                        onCategoryToggled = onCategoryToggled,
                        onStrictDohToggled = onStrictDohToggled,
                        onRefreshBlocklists = onRefreshBlocklists
                    )
                }

                item(key = "whitelist") {
                    WhitelistManagementCard(
                        currentSiteDomain = currentSiteDomain,
                        currentSiteEntry = currentSiteEntry,
                        whitelist = uiState.whitelist,
                        whitelistInput = whitelistInput,
                        onWhitelistInputChanged = { whitelistInput = it },
                        onAddWhitelist = {
                            if (onAddWhitelistDomain(whitelistInput)) {
                                whitelistInput = ""
                            }
                        },
                        onPauseCurrentSite = { domain -> onPauseSite(domain) },
                        onAllowlistCurrentSite = { domain -> onAddWhitelistDomain(domain) },
                        onRemoveEntry = onRemoveWhitelistDomain,
                        onRestoreAllTemporary = onRestoreAllTemporary
                    )
                }

                item(key = "privacy_note") {
                    Text(
                        text = stringResource(R.string.private_dns_browser_scope_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

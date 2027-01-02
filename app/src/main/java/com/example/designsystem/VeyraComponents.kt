package com.example.designsystem

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ChromeReaderMode
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.favicons.FaviconDomainKey
import com.example.favicons.FaviconState
import com.example.search.SearchUrlResolver
import com.example.security.SiteSecurityLevel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.VeyraChromeBlue
import com.example.ui.theme.VeyraErrorRed
import com.example.ui.theme.VeyraIceWhite
import com.example.ui.theme.VeyraMidnightNavy
import com.example.ui.theme.VeyraSuccessGreen
import com.example.ui.theme.VeyraWarningAmber
import java.io.File

/**
 * Official VEYRA Browser geometric emblem mark backed by the generated brand drawable.
 */
@Composable
fun VeyraLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    cornerRadius: Dp = 12.dp,
    showBorder: Boolean = true
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(cornerRadius),
        color = Color.Black,
        border = if (showBorder) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
        } else {
            null
        }
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_veyra_logo),
            contentDescription = "VEYRA Browser Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Reusable top navigation bar for secondary VEYRA screens.
 */
@Composable
fun VeyraTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    VeyraIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Navigate back",
                        onClick = onBack,
                        testTag = "veyra_top_bar_back"
                    )
                } else {
                    Spacer(Modifier.width(8.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                actions()
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/**
 * Displays a website's real cached favicon with strict per-domain isolation, smooth async loading,
 * contrast-safe rounded framing across Dark/Light themes, and a clean default globe fallback.
 */
@Composable
fun VeyraFaviconIcon(
    siteUrl: String,
    siteTitle: String,
    faviconState: FaviconState? = null,
    fallbackIconUrl: String? = null,
    size: Dp = 40.dp,
    iconPadding: Dp = 6.dp,
    cornerRadius: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val domainKey = remember(siteUrl) { FaviconDomainKey.normalize(siteUrl) }
    val matchedState = remember(domainKey, faviconState) {
        when (faviconState) {
            is FaviconState.Available -> if (domainKey != null && faviconState.domainKey == domainKey) faviconState else null
            else -> faviconState
        }
    }

    val localFile = remember(matchedState) {
        val path = (matchedState as? FaviconState.Available)?.localFilePath
        if (!path.isNullOrBlank()) File(path).takeIf { it.exists() && it.length() > 0L } else null
    }
    val remoteUrl = remember(matchedState, fallbackIconUrl, domainKey) {
        if (domainKey == null) {
            null
        } else {
            (matchedState as? FaviconState.Available)?.sourceUrl
                ?: fallbackIconUrl?.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
        }
    }

    val modelData: Any? = localFile ?: remoteUrl
    val updatedAt = (matchedState as? FaviconState.Available)?.updatedAt ?: 0L
    var imageLoadFailed by remember(domainKey, modelData, updatedAt) { mutableStateOf(false) }
    var imageLoadedSuccess by remember(domainKey, modelData, updatedAt) { mutableStateOf(false) }
    val showRealImage = modelData != null && !imageLoadFailed
    val isLoading = matchedState is FaviconState.Loading && !showRealImage

    val shape = RoundedCornerShape(cornerRadius)
    val containerColor = if (showRealImage && imageLoadedSuccess) {
        // Subtle frosted light backing ensures dark/transparent brand marks (e.g., GitHub)
        // remain vivid and crisp on Midnight Navy as well as Ice Light themes.
        VeyraIceWhite.copy(alpha = 0.94f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(containerColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center
    ) {
        if (showRealImage) {
            val cacheKey = "veyra_favicon_${domainKey.orEmpty()}_${localFile?.name ?: remoteUrl.orEmpty()}_$updatedAt"
            val request = remember(context, modelData, cacheKey) {
                ImageRequest.Builder(context)
                    .data(modelData)
                    .memoryCacheKey(cacheKey)
                    .diskCacheKey(cacheKey)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "${siteTitle.ifBlank { domainKey ?: "Website" }} icon",
                contentScale = ContentScale.Fit,
                onSuccess = {
                    imageLoadedSuccess = true
                    imageLoadFailed = false
                },
                onError = {
                    imageLoadedSuccess = false
                    imageLoadFailed = true
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(iconPadding)
            )
        }

        if (!showRealImage || !imageLoadedSuccess) {
            val pulseAlpha = if (isLoading) {
                val infinite = rememberInfiniteTransition(label = "favicon_pulse")
                val animated by infinite.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 0.78f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(700, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "favicon_pulse_alpha"
                )
                animated
            } else {
                0.88f
            }
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = if (showRealImage) null else "${siteTitle.ifBlank { domainKey ?: "Website" }} default globe icon",
                tint = MaterialTheme.colorScheme.primary.copy(alpha = pulseAlpha),
                modifier = Modifier.size((size * 0.52f).coerceIn(14.dp, 24.dp))
            )
        }
    }
}

/**
 * Reusable Home screen search & URL omnibox with dedicated submit button, clear button,
 * voice search, hardware Enter key support, and submitting indicator.
 */
@Composable
fun VeyraSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onVoiceSearch: () -> Unit,
    placeholder: String,
    isPrivate: Boolean = false,
    isSubmitting: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 58.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = if (isPrivate) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isPrivate) Icons.Default.Shield else Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    enabled = !isSubmitting,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type == KeyEventType.KeyUp &&
                                (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter)
                            ) {
                                onSubmit()
                                true
                            } else {
                                false
                            }
                        }
                        .testTag("home_search_input")
                )
            }
            if (query.isNotEmpty() && !isSubmitting) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("home_search_clear")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search query",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (query.isEmpty()) {
                IconButton(
                    onClick = onVoiceSearch,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("home_voice_search")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice search",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Surface(
                onClick = { if (!isSubmitting) onSubmit() },
                enabled = !isSubmitting,
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("home_search_submit")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(48.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Submit search",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Chrome-style browser top address/URL pill:
 * - Single tap on the URL bar opens the full-screen Search Page / Edit mode with auto-selected URL.
 * - Long press (hold) triggers haptic feedback and opens the Copy / Share bottom sheet.
 * - Preserves HTTPS/HTTP lock status (Site Info) and Reload / Stop action buttons.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VeyraAddressBar(
    url: String,
    title: String,
    isSecure: Boolean,
    isLoading: Boolean,
    isPrivate: Boolean,
    onAddressClick: () -> Unit,
    onAddressLongPress: () -> Unit,
    onSiteInfoClick: () -> Unit,
    onReloadOrStop: () -> Unit,
    modifier: Modifier = Modifier,
    securityLevel: SiteSecurityLevel = if (isSecure) SiteSecurityLevel.VERIFIED_HTTPS else SiteSecurityLevel.INSECURE_HTTP,
    showReadingModeAction: Boolean = false,
    isReadingModeActive: Boolean = false,
    onToggleReadingMode: () -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val displayLabel = remember(url, title) {
        when {
            url.isBlank() -> title
            else -> SearchUrlResolver.extractHost(url).ifBlank { url }
        }
    }

    val effectiveSecurityLevel = remember(securityLevel, isSecure) {
        if (securityLevel == SiteSecurityLevel.VERIFIED_HTTPS && !isSecure) {
            SiteSecurityLevel.VERIFYING
        } else {
            securityLevel
        }
    }

    val (securityIcon, securityTint, securityDesc) = when (effectiveSecurityLevel) {
        SiteSecurityLevel.SSL_ERROR_UNTRUSTED -> Triple(
            Icons.Default.GppBad,
            VeyraErrorRed,
            "SSL certificate error — connection not private"
        )
        SiteSecurityLevel.SAFE_BROWSING_THREAT -> Triple(
            Icons.Default.GppBad,
            VeyraErrorRed,
            "Dangerous site blocked by Safe Browsing"
        )
        SiteSecurityLevel.MIXED_CONTENT_ACTIVE -> Triple(
            Icons.Default.Warning,
            VeyraErrorRed,
            "Insecure mixed content detected"
        )
        SiteSecurityLevel.MIXED_CONTENT_PASSIVE -> Triple(
            Icons.Default.Warning,
            VeyraWarningAmber,
            "Partially encrypted HTTPS page (mixed content)"
        )
        SiteSecurityLevel.INSECURE_HTTP -> Triple(
            Icons.Default.LockOpen,
            VeyraWarningAmber,
            "Unencrypted HTTP connection — not secure"
        )
        SiteSecurityLevel.VERIFYING -> Triple(
            if (isPrivate) Icons.Default.Shield else Icons.Default.Language,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Verifying TLS certificate"
        )
        SiteSecurityLevel.VERIFIED_HTTPS -> Triple(
            if (isPrivate) Icons.Default.Shield else Icons.Default.Tune,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Verified HTTPS — Site information"
        )
        SiteSecurityLevel.INTERNAL_PAGE -> Triple(
            if (isPrivate) Icons.Default.Shield else Icons.Default.Search,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "VEYRA browser page"
        )
    }

    Surface(
        modifier = modifier
            .height(42.dp)
            .testTag("browser_url_bar_surface"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = when {
            effectiveSecurityLevel == SiteSecurityLevel.SSL_ERROR_UNTRUSTED ||
                effectiveSecurityLevel == SiteSecurityLevel.SAFE_BROWSING_THREAT ->
                BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.7f))
            else -> null
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 2.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onSiteInfoClick,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("browser_site_info_button")
            ) {
                Icon(
                    imageVector = securityIcon,
                    contentDescription = securityDesc,
                    tint = securityTint,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (isPrivate) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .testTag("browser_incognito_badge")
                ) {
                    Text(
                        text = "Incognito",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .combinedClickable(
                        onClickLabel = "Edit URL or search",
                        onLongClickLabel = "Copy or share URL",
                        onClick = onAddressClick,
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAddressLongPress()
                        }
                    )
                    .padding(horizontal = 4.dp)
                    .testTag("browser_url_input"),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = displayLabel.ifBlank {
                        if (isPrivate) "Search or type URL" else "Search or type URL"
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    color = if (displayLabel.isNotBlank()) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isLoading) {
                IconButton(
                    onClick = onReloadOrStop,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("browser_reload_stop_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Stop loading",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else if (showReadingModeAction) {
                IconButton(
                    onClick = onToggleReadingMode,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isReadingModeActive) {
                                VeyraChromeBlue.copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            }
                        )
                        .testTag("browser_reading_mode_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ChromeReaderMode,
                        contentDescription = if (isReadingModeActive) {
                            "Exit reading mode"
                        } else {
                            "Reading mode"
                        },
                        tint = if (isReadingModeActive) {
                            VeyraChromeBlue
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

/**
 * Exact rounded-square tab switcher button displaying open tab count (and ":D" for 100+ tabs).
 */
internal fun formatTabCounterLabel(tabCount: Int): String {
    return if (tabCount >= 100) ":D" else tabCount.coerceAtLeast(1).toString()
}

@Composable
fun VeyraTabCountButton(
    tabCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Open tabs",
    testTag: String = "browser_tabs_button"
) {
    val label = formatTabCounterLabel(tabCount)
    IconButton(
        onClick = onClick,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .border(
                    width = 1.8.dp,
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(6.dp)
                )
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = if (label.length >= 2) 10.sp else 11.5.sp,
                    letterSpacing = (-0.3).sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/**
 * Rounded-corner Tab Switcher card with site favicon, title, close button (or multi-select check),
 * and live visual preview thumbnail.
 */
@Composable
fun VeyraTabCard(
    title: String,
    url: String,
    isActive: Boolean,
    isPrivate: Boolean,
    thumbnail: Bitmap?,
    onClick: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    faviconState: FaviconState? = null,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    isDragging: Boolean = false,
    isDropTarget: Boolean = false
) {
    val borderColor = when {
        isDragging -> MaterialTheme.colorScheme.primary
        isDropTarget -> MaterialTheme.colorScheme.tertiary
        isSelected -> VeyraChromeBlue
        isActive -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val borderWidth = when {
        isDragging -> 3.dp
        isDropTarget -> 2.5.dp
        isActive || isSelected -> 2.5.dp
        else -> 1.dp
    }
    val cardElevation = when {
        isDragging -> 14.dp
        isActive -> 3.dp
        else -> 1.dp
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (isDropTarget) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(borderWidth, borderColor),
        shadowElevation = cardElevation
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Tab Card Header Strip: Favicon | Title | Close / Select
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isDragging) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        }
                    )
                    .padding(start = 10.dp, end = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isPrivate) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                } else if (url.isNotBlank()) {
                    VeyraFaviconIcon(
                        siteUrl = url,
                        siteTitle = title,
                        faviconState = faviconState,
                        size = 18.dp,
                        iconPadding = 1.dp,
                        cornerRadius = 4.dp
                    )
                } else {
                    VeyraLogoMark(size = 18.dp, cornerRadius = 4.dp, showBorder = false)
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = title.ifBlank { "New tab" },
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isSelectionMode) {
                    IconButton(onClick = onClick) {
                        Icon(
                            imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = if (isSelected) "Deselect tab" else "Select tab",
                            tint = if (isSelected) VeyraChromeBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close tab $title",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            // Live Thumbnail or Clean New Tab Preview
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                if (!isPrivate && thumbnail != null && !thumbnail.isRecycled) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = "Tab preview for $title",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isPrivate) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = "Incognito tab",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = if (url.isBlank()) "Incognito" else SearchUrlResolver.extractHost(url),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        VeyraLogoMark(size = 34.dp, cornerRadius = 10.dp, showBorder = false)
                        Text(
                            text = if (url.isBlank()) "Veyra" else SearchUrlResolver.extractHost(url),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable bookmark card with edit and delete actions.
 */
@Composable
fun VeyraBookmarkCard(
    title: String,
    url: String,
    folder: String,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    faviconState: FaviconState? = null,
    fallbackIconUrl: String? = null
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VeyraFaviconIcon(
                siteUrl = url,
                siteTitle = title,
                faviconState = faviconState,
                fallbackIconUrl = fallbackIconUrl,
                size = 40.dp,
                iconPadding = 6.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.ifBlank { url },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = folder,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "Edit bookmark",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Remove bookmark",
                    tint = VeyraErrorRed.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Reusable browsing history row item.
 */
@Composable
fun VeyraHistoryItem(
    title: String,
    url: String,
    formattedDate: String,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    faviconState: FaviconState? = null,
    fallbackIconUrl: String? = null
) {
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VeyraFaviconIcon(
                siteUrl = url,
                siteTitle = title,
                faviconState = faviconState,
                fallbackIconUrl = fallbackIconUrl,
                size = 38.dp,
                iconPadding = 6.dp,
                cornerRadius = 11.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title.ifBlank { url },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Delete history entry",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Reusable download card showing file name, size/progress, status, and open/share/cancel/delete actions.
 */
@Composable
fun VeyraDownloadCard(
    fileName: String,
    sizeLabel: String,
    status: String,
    progressFraction: Float?,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCancelOrDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isInProgress = status.equals("Downloading", ignoreCase = true) || status.equals("Pending", ignoreCase = true)
    val isCompleted = status.equals("Completed", ignoreCase = true)
    val statusColor = when {
        isCompleted -> VeyraSuccessGreen
        status.equals("Failed", ignoreCase = true) || status.equals("Cancelled", ignoreCase = true) -> VeyraErrorRed
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$status • $sizeLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )
                }
                if (isCompleted) {
                    IconButton(onClick = onOpen, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = "Open downloaded file",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(40.dp)) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share downloaded file",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(onClick = onCancelOrDelete, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = if (isInProgress) Icons.Default.Close else Icons.Default.Delete,
                        contentDescription = if (isInProgress) "Cancel download" else "Delete download record",
                        tint = VeyraErrorRed.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (isInProgress) {
                if (progressFraction != null) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }
        }
    }
}

/**
 * Reusable settings row supporting either chevron click action or toggle switch.
 */
@Composable
fun VeyraSettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    leadingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val rowModifier = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = 56.dp)
        .let { base ->
            when {
                checked != null && onCheckedChange != null -> base.clickable { onCheckedChange(!checked) }
                onClick != null -> base.clickable(onClick = onClick)
                else -> base
            }
        }
        .padding(horizontal = 16.dp, vertical = 12.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            if (leadingContent != null) {
                leadingContent()
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailingBadge != null) {
            trailingBadge()
        }
        if (checked != null && onCheckedChange != null) {
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                )
            )
        } else {
            if (!trailingText.isNullOrBlank()) {
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Reusable high-contrast primary action button.
 */
@Composable
fun VeyraPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/**
 * Reusable 48dp accessible icon button.
 */
@Composable
fun VeyraIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    testTag: String? = null
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(21.dp)
        )
    }
}

/**
 * Ultra-thin 2dp #1A73E8 horizontal loading progress bar directly beneath the toolbar.
 */
@Composable
fun VeyraLoadingIndicator(
    progress: Int,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible) {
        if (progress <= 0) {
            LinearProgressIndicator(
                modifier = modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .testTag("browser_loading_progress_bar"),
                color = VeyraChromeBlue,
                trackColor = Color.Transparent
            )
        } else {
            val fraction = (progress / 100f).coerceIn(0.05f, 1f)
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.Transparent)
                    .testTag("browser_loading_progress_bar")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(2.dp)
                        .background(VeyraChromeBlue)
                )
            }
        }
    }
}

/**
 * Clean centered empty state with icon, title, message, and optional action button.
 */
@Composable
fun VeyraEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(6.dp))
            VeyraPrimaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

/**
 * Clean recoverable error state card/banner for network or engine errors.
 */
@Composable
fun VeyraErrorState(
    title: String,
    message: String,
    retryLabel: String = "Try Again",
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, VeyraErrorRed.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = VeyraErrorRed,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (onRetry != null) {
                Spacer(Modifier.height(4.dp))
                VeyraPrimaryButton(text = retryLabel, onClick = onRetry)
            }
        }
    }
}

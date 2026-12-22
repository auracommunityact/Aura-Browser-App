package com.example.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.homepage.data.CachedWeatherEntity
import com.example.homepage.weather.CitySearchResult
import com.example.homepage.weather.WeatherConditionCategory
import com.example.homepage.weather.WeatherUiState
import com.example.homepage.weather.WmoWeatherMapper
import com.example.ui.theme.VeyraChromeBlue
import kotlin.math.roundToInt

/**
 * Compact, single-row real-time Weather card designed specifically for VEYRA Homepage V2.
 * Supports Ready, Loading, PermissionRequired, LocationUnavailable, NetworkError, and Offline states.
 */
@Composable
fun CompactWeatherCard(
    state: WeatherUiState,
    onRequestLocationPermission: () -> Unit,
    onOpenCityPicker: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_weather_card")
    ) {
        when (state) {
            is WeatherUiState.Loading -> {
                if (state.cached != null) {
                    CompactWeatherReadyRow(
                        weather = state.cached,
                        isStaleOffline = false,
                        isRefreshing = true,
                        onOpenCityPicker = onOpenCityPicker,
                        onRefresh = onRefresh
                    )
                } else {
                    CompactWeatherLoadingSkeleton()
                }
            }

            is WeatherUiState.Ready -> {
                CompactWeatherReadyRow(
                    weather = state.weather,
                    isStaleOffline = state.isStaleOffline,
                    isRefreshing = state.isRefreshing,
                    onOpenCityPicker = onOpenCityPicker,
                    onRefresh = onRefresh
                )
            }

            is WeatherUiState.PermissionRequired -> {
                if (state.cached != null) {
                    CompactWeatherReadyRow(
                        weather = state.cached,
                        isStaleOffline = true,
                        isRefreshing = false,
                        onOpenCityPicker = onOpenCityPicker,
                        onRefresh = onRequestLocationPermission
                    )
                } else {
                    CompactWeatherActionRow(
                        icon = Icons.Default.LocationOn,
                        iconTint = VeyraChromeBlue,
                        title = "Local weather",
                        subtitle = "Allow approximate location or pick a city",
                        primaryLabel = "Allow",
                        primaryTag = "weather_allow_location_button",
                        onPrimaryClick = onRequestLocationPermission,
                        secondaryLabel = "City",
                        secondaryTag = "weather_choose_city_button",
                        onSecondaryClick = onOpenCityPicker,
                        stateTag = "home_weather_permission_state"
                    )
                }
            }

            is WeatherUiState.LocationUnavailable -> {
                if (state.cached != null) {
                    CompactWeatherReadyRow(
                        weather = state.cached,
                        isStaleOffline = true,
                        isRefreshing = false,
                        onOpenCityPicker = onOpenCityPicker,
                        onRefresh = onRefresh
                    )
                } else {
                    CompactWeatherActionRow(
                        icon = Icons.Default.LocationOff,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "Location unavailable",
                        subtitle = state.message,
                        primaryLabel = "Choose city",
                        primaryTag = "weather_choose_city_button",
                        onPrimaryClick = onOpenCityPicker,
                        secondaryLabel = "Retry",
                        secondaryTag = "weather_retry_button",
                        onSecondaryClick = onRefresh,
                        stateTag = "home_weather_unavailable_state"
                    )
                }
            }

            is WeatherUiState.NetworkError -> {
                if (state.cached != null) {
                    CompactWeatherReadyRow(
                        weather = state.cached,
                        isStaleOffline = true,
                        isRefreshing = false,
                        onOpenCityPicker = onOpenCityPicker,
                        onRefresh = onRefresh
                    )
                } else {
                    CompactWeatherActionRow(
                        icon = Icons.Default.CloudOff,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = "Weather offline",
                        subtitle = state.message,
                        primaryLabel = "Retry",
                        primaryTag = "weather_retry_button",
                        onPrimaryClick = onRefresh,
                        secondaryLabel = "City",
                        secondaryTag = "weather_choose_city_button",
                        onSecondaryClick = onOpenCityPicker,
                        stateTag = "home_weather_error_state"
                    )
                }
            }
        }
    }
}

/**
 * Compact Weather tile designed for the single horizontal control row
 * (AI Helper | Incognito Mode | Weather) directly below the main search bar.
 * Preserves all real-time weather states, offline caching badge, and callbacks.
 */
@Composable
fun HomeCompactWeatherControl(
    state: WeatherUiState,
    onRequestLocationPermission: () -> Unit,
    onOpenCityPicker: () -> Unit,
    onRefresh: () -> Unit,
    compactLayout: Boolean = false,
    modifier: Modifier = Modifier
) {
    val clickAction: () -> Unit = when (state) {
        is WeatherUiState.Ready -> onOpenCityPicker
        is WeatherUiState.Loading -> if (state.cached != null) onOpenCityPicker else onRefresh
        is WeatherUiState.PermissionRequired -> if (state.cached != null) onOpenCityPicker else onRequestLocationPermission
        is WeatherUiState.LocationUnavailable -> onOpenCityPicker
        is WeatherUiState.NetworkError -> if (state.cached != null) onOpenCityPicker else onRefresh
    }

    Surface(
        onClick = clickAction,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .heightIn(min = if (compactLayout) 62.dp else 56.dp)
            .testTag("home_weather_card")
    ) {
        when (state) {
            is WeatherUiState.Loading -> {
                if (state.cached != null) {
                    CompactRowWeatherReadyContent(
                        weather = state.cached,
                        isStaleOffline = false,
                        isRefreshing = true,
                        compactLayout = compactLayout
                    )
                } else {
                    CompactRowWeatherLoadingContent(compactLayout = compactLayout)
                }
            }

            is WeatherUiState.Ready -> {
                CompactRowWeatherReadyContent(
                    weather = state.weather,
                    isStaleOffline = state.isStaleOffline,
                    isRefreshing = state.isRefreshing,
                    compactLayout = compactLayout
                )
            }

            is WeatherUiState.PermissionRequired -> {
                if (state.cached != null) {
                    CompactRowWeatherReadyContent(
                        weather = state.cached,
                        isStaleOffline = true,
                        isRefreshing = false,
                        compactLayout = compactLayout
                    )
                } else {
                    CompactRowWeatherStatusContent(
                        icon = Icons.Default.LocationOn,
                        iconTint = VeyraChromeBlue,
                        label = "Weather",
                        caption = "Allow",
                        stateTag = "home_weather_permission_state",
                        compactLayout = compactLayout
                    )
                }
            }

            is WeatherUiState.LocationUnavailable -> {
                if (state.cached != null) {
                    CompactRowWeatherReadyContent(
                        weather = state.cached,
                        isStaleOffline = true,
                        isRefreshing = false,
                        compactLayout = compactLayout
                    )
                } else {
                    CompactRowWeatherStatusContent(
                        icon = Icons.Default.LocationOff,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "Weather",
                        caption = "Set city",
                        stateTag = "home_weather_unavailable_state",
                        compactLayout = compactLayout
                    )
                }
            }

            is WeatherUiState.NetworkError -> {
                if (state.cached != null) {
                    CompactRowWeatherReadyContent(
                        weather = state.cached,
                        isStaleOffline = true,
                        isRefreshing = false,
                        compactLayout = compactLayout
                    )
                } else {
                    CompactRowWeatherStatusContent(
                        icon = Icons.Default.CloudOff,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        label = "Weather",
                        caption = "Retry",
                        stateTag = "home_weather_error_state",
                        compactLayout = compactLayout
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactRowWeatherReadyContent(
    weather: CachedWeatherEntity,
    isStaleOffline: Boolean,
    isRefreshing: Boolean,
    compactLayout: Boolean
) {
    val (_, category) = WmoWeatherMapper.describe(weather.weatherCode)
    val weatherIcon = resolveWeatherIcon(category, weather.isDay)
    val iconTint = resolveWeatherTint(category, weather.isDay)
    val tempLabel = "${weather.temperatureC.roundToInt()}°"

    if (compactLayout) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp)
                .testTag("home_weather_ready_state"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = VeyraChromeBlue
                    )
                } else {
                    Icon(
                        imageVector = weatherIcon,
                        contentDescription = weather.conditionLabel,
                        tint = iconTint,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = tempLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        lineHeight = 15.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.testTag("home_weather_temperature")
                )
                if (isStaleOffline) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.testTag("home_weather_offline_badge")
                    ) {
                        Text(
                            text = "C",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 2.5.dp, vertical = 0.5.dp)
                        )
                    }
                }
            }
            Text(
                text = weather.displayLocation,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_weather_location")
            )
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("home_weather_ready_state"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isRefreshing) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = VeyraChromeBlue
            )
        } else {
            Icon(
                imageVector = weatherIcon,
                contentDescription = weather.conditionLabel,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = tempLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        lineHeight = 16.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.testTag("home_weather_temperature")
                )
                if (isStaleOffline) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.testTag("home_weather_offline_badge")
                    ) {
                        Text(
                            text = "Cached",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                lineHeight = 10.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = weather.displayLocation,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 13.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_weather_location")
            )
        }
    }
}

@Composable
private fun CompactRowWeatherStatusContent(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    caption: String,
    stateTag: String,
    compactLayout: Boolean
) {
    if (compactLayout) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp)
                .testTag(stateTag),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    lineHeight = 13.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(stateTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 15.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 13.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactRowWeatherLoadingContent(compactLayout: Boolean) {
    val transition = rememberInfiniteTransition(label = "compact_weather_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "compact_weather_shimmer_alpha"
    )
    val shimmerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = alpha)

    if (compactLayout) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .testTag("home_weather_loading"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(shimmerColor)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .height(9.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(shimmerColor)
            )
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("home_weather_loading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(shimmerColor)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(shimmerColor)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(9.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(shimmerColor)
            )
        }
    }
}

@Composable
private fun CompactWeatherReadyRow(
    weather: CachedWeatherEntity,
    isStaleOffline: Boolean,
    isRefreshing: Boolean,
    onOpenCityPicker: () -> Unit,
    onRefresh: () -> Unit
) {
    val (_, category) = WmoWeatherMapper.describe(weather.weatherCode)
    val weatherIcon = resolveWeatherIcon(category, weather.isDay)
    val iconTint = resolveWeatherTint(category, weather.isDay)
    val tempLabel = "${weather.temperatureC.roundToInt()}°"
    val feelsLikeLabel = weather.feelsLikeC?.let { "Feels ${it.roundToInt()}°" }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenCityPicker)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
            .testTag("home_weather_ready_state"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = weatherIcon,
                contentDescription = weather.conditionLabel,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }

        Text(
            text = tempLabel,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("home_weather_temperature")
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = weather.displayLocation,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .testTag("home_weather_location")
                )
                if (isStaleOffline) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.testTag("home_weather_offline_badge")
                    ) {
                        Text(
                            text = "Cached",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            val metaLine = buildString {
                append(weather.conditionLabel)
                if (!feelsLikeLabel.isNullOrBlank()) {
                    append(" • ")
                    append(feelsLikeLabel)
                }
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_weather_condition")
            )
        }

        IconButton(
            onClick = onOpenCityPicker,
            modifier = Modifier
                .size(44.dp)
                .testTag("weather_change_city_button")
        ) {
            Icon(
                imageVector = Icons.Default.EditLocationAlt,
                contentDescription = "Change weather city",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }

        IconButton(
            onClick = onRefresh,
            enabled = !isRefreshing,
            modifier = Modifier
                .size(44.dp)
                .testTag("weather_refresh_button")
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = VeyraChromeBlue
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh weather",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun CompactWeatherActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    primaryLabel: String,
    primaryTag: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    secondaryTag: String,
    onSecondaryClick: () -> Unit,
    stateTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(stateTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(
            onClick = onSecondaryClick,
            modifier = Modifier.testTag(secondaryTag)
        ) {
            Text(
                text = secondaryLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FilledTonalButton(
            onClick = onPrimaryClick,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.testTag(primaryTag)
        ) {
            Text(
                text = primaryLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun CompactWeatherLoadingSkeleton() {
    val transition = rememberInfiniteTransition(label = "weather_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "weather_shimmer_alpha"
    )
    val shimmerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = alpha)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("home_weather_loading"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(shimmerColor)
        )
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(shimmerColor)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(13.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(shimmerColor)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(11.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(shimmerColor)
            )
        }
    }
}

@Composable
fun WeatherCityPickerDialog(
    pickerState: CityPickerUiState,
    onQueryChange: (String) -> Unit,
    onSelectCity: (CitySearchResult) -> Unit,
    onUseDeviceLocation: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Weather location",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = pickerState.query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search any city (e.g., Bengaluru, Tokyo)") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weather_city_search_input")
                )

                OutlinedButton(
                    onClick = onUseDeviceLocation,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("weather_use_device_location_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Use device location")
                }

                if (pickerState.isSearching) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.4.dp,
                            color = VeyraChromeBlue
                        )
                    }
                } else if (!pickerState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = pickerState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else if (pickerState.results.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        items(pickerState.results, key = { "${it.id}_${it.latitude}_${it.longitude}" }) { city ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectCity(city) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                                    .testTag("weather_city_result_${city.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = VeyraChromeBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = city.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (city.displaySubtitle.isNotBlank()) {
                                        Text(
                                            text = city.displaySubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private fun resolveWeatherIcon(category: WeatherConditionCategory, isDay: Boolean): ImageVector {
    return when (category) {
        WeatherConditionCategory.CLEAR -> if (isDay) Icons.Default.WbSunny else Icons.Default.NightsStay
        WeatherConditionCategory.PARTLY_CLOUDY -> Icons.Default.WbCloudy
        WeatherConditionCategory.CLOUDY -> Icons.Default.Cloud
        WeatherConditionCategory.FOG -> Icons.Default.Air
        WeatherConditionCategory.DRIZZLE, WeatherConditionCategory.RAIN -> Icons.Default.WaterDrop
        WeatherConditionCategory.SNOW -> Icons.Default.AcUnit
        WeatherConditionCategory.THUNDERSTORM -> Icons.Default.Thunderstorm
    }
}

private fun resolveWeatherTint(category: WeatherConditionCategory, isDay: Boolean): Color {
    return when (category) {
        WeatherConditionCategory.CLEAR -> if (isDay) Color(0xFFF59E0B) else Color(0xFF8AB4F8)
        WeatherConditionCategory.PARTLY_CLOUDY -> Color(0xFF4285F4)
        WeatherConditionCategory.CLOUDY, WeatherConditionCategory.FOG -> Color(0xFF78909C)
        WeatherConditionCategory.DRIZZLE, WeatherConditionCategory.RAIN -> Color(0xFF1A73E8)
        WeatherConditionCategory.SNOW -> Color(0xFF38BDF8)
        WeatherConditionCategory.THUNDERSTORM -> Color(0xFF8B5CF6)
    }
}

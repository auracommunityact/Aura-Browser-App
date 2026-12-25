package com.example.ui.home

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Clean loading placeholder visually matching [DiscoverSkeletonCard] while a
 * Discover feed native ad loads asynchronously.
 */
@Composable
fun DiscoverNativeAdLoadingCard(
    slotKey: String,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "native_ad_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.30f,
        targetValue = 0.68f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "native_ad_skeleton_alpha"
    )
    val shimmer = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = alpha)
    val loadingDesc = stringResource(R.string.discover_ad_loading)

    Surface(
        shape = RoundedCornerShape(0.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = loadingDesc }
            .testTag("discover_native_ad_loading_$slotKey")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(shimmer)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(2.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.discover_ad_badge),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.discover_ad_sponsored),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(18.dp)
                        .background(shimmer)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.68f)
                        .height(13.dp)
                        .background(shimmer)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(shimmer)
                    )
                    Box(
                        modifier = Modifier
                            .width(100.dp)
                            .height(12.dp)
                            .background(shimmer)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .width(88.dp)
                            .height(36.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(shimmer)
                    )
                }
            }
        }
    }
}

/**
 * Official Google AdMob [NativeAdView] card styled to match VEYRA's Discover editorial feed.
 *
 * Registers every native ad asset directly with [NativeAdView] (headline, body, media,
 * icon, advertiser, call-to-action, and AdChoices overlay) and displays a clearly visible
 * "Ad" / "Sponsored" label. No manual click or impression simulation is performed.
 */
@Composable
fun DiscoverNativeAdCard(
    slotKey: String,
    nativeAd: NativeAd,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val cardDesc = stringResource(R.string.discover_ad_card_desc)
    val adBadgeText = stringResource(R.string.discover_ad_badge)
    val sponsoredText = stringResource(R.string.discover_ad_sponsored)
    val iconDesc = stringResource(R.string.discover_ad_icon_desc)

    Surface(
        shape = RoundedCornerShape(0.dp),
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = cardDesc }
            .testTag("discover_native_ad_card_$slotKey")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { context ->
                NativeAdViewHolder.create(
                    context = context,
                    adBadgeText = adBadgeText,
                    sponsoredText = sponsoredText,
                    iconDesc = iconDesc
                ).rootView
            },
            update = { nativeAdView ->
                val holder = nativeAdView.getTag(R.id.tag_native_ad_holder) as? NativeAdViewHolder
                    ?: return@AndroidView
                holder.applyTheme(colorScheme)
                holder.bind(nativeAd = nativeAd, sponsoredText = sponsoredText)
            }
        )
    }
}

/**
 * Simple 16:9 aspect-ratio container ensuring Google Mobile Ads [MediaView]
 * matches VEYRA's Discover image framing and satisfies video min-dimension policies.
 */
private class AspectRatioMediaContainer(
    context: Context,
    private val ratioWidth: Float = 16f,
    private val ratioHeight: Float = 9f
) : FrameLayout(context) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        if (widthSize > 0) {
            val computedHeight = (widthSize * (ratioHeight / ratioWidth)).toInt()
            val newHeightSpec = MeasureSpec.makeMeasureSpec(computedHeight, MeasureSpec.EXACTLY)
            super.onMeasure(widthMeasureSpec, newHeightSpec)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}

private class NativeAdViewHolder(
    val rootView: NativeAdView,
    private val mediaContainer: AspectRatioMediaContainer,
    private val mediaView: MediaView,
    private val topBarAdBadge: TextView,
    private val topBarSponsoredLabel: TextView,
    private val headlineView: TextView,
    private val bodyView: TextView,
    private val iconView: ImageView,
    private val advertiserView: TextView,
    private val footerSponsoredBadge: TextView,
    private val callToActionButton: Button,
    private val adChoicesView: AdChoicesView,
    private val dividerView: View,
    private val cardInnerColumn: LinearLayout
) {
    private var boundNativeAd: NativeAd? = null

    fun applyTheme(colorScheme: ColorScheme) {
        val ctx = rootView.context
        val surfaceLow = colorScheme.surfaceContainerLow.toArgb()
        val surfaceHigh = colorScheme.surfaceContainerHigh.toArgb()
        val onSurface = colorScheme.onSurface.toArgb()
        val onSurfaceVariant = colorScheme.onSurfaceVariant.toArgb()
        val primary = colorScheme.primary.toArgb()
        val onPrimary = colorScheme.onPrimary.toArgb()
        val primaryContainer = colorScheme.primaryContainer.toArgb()
        val onPrimaryContainer = colorScheme.onPrimaryContainer.toArgb()
        val outlineVariant = colorScheme.outlineVariant.toArgb()

        rootView.setBackgroundColor(surfaceLow)
        cardInnerColumn.setBackgroundColor(surfaceLow)
        mediaContainer.setBackgroundColor(surfaceHigh)
        dividerView.setBackgroundColor(outlineVariant)

        topBarAdBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = ctx.dp(2f).toFloat()
            setColor(primaryContainer)
        }
        topBarAdBadge.setTextColor(onPrimaryContainer)
        topBarSponsoredLabel.setTextColor(onSurfaceVariant)

        headlineView.setTextColor(onSurface)
        bodyView.setTextColor(onSurfaceVariant)
        advertiserView.setTextColor(onSurface)

        footerSponsoredBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = ctx.dp(2f).toFloat()
            setColor(surfaceHigh)
            setStroke(ctx.dp(0.75f), outlineVariant)
        }
        footerSponsoredBadge.setTextColor(onSurfaceVariant)

        iconView.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = ctx.dp(2f).toFloat()
            setColor(surfaceHigh)
        }

        callToActionButton.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = ctx.dp(4f).toFloat()
            setColor(primary)
        }
        callToActionButton.setTextColor(onPrimary)
    }

    fun bind(nativeAd: NativeAd, sponsoredText: String) {
        if (boundNativeAd === nativeAd) return
        boundNativeAd = nativeAd

        // Register official NativeAdView asset references
        rootView.mediaView = mediaView
        rootView.headlineView = headlineView
        rootView.bodyView = bodyView
        rootView.iconView = iconView
        rootView.advertiserView = advertiserView
        rootView.callToActionView = callToActionButton
        rootView.adChoicesView = adChoicesView

        // Media asset (hide container cleanly if creative supplies no media)
        val hasMedia = nativeAd.mediaContent != null &&
            (nativeAd.mediaContent?.hasVideoContent() == true || !nativeAd.images.isNullOrEmpty() || nativeAd.mediaContent?.aspectRatio != 0f)
        if (hasMedia) {
            mediaContainer.visibility = View.VISIBLE
            mediaView.mediaContent = nativeAd.mediaContent
        } else {
            mediaContainer.visibility = View.GONE
        }

        // Headline
        headlineView.text = nativeAd.headline.orEmpty()
        headlineView.visibility = if (nativeAd.headline.isNullOrBlank()) View.GONE else View.VISIBLE

        // Short description / body
        val body = nativeAd.body
        if (!body.isNullOrBlank()) {
            bodyView.text = body
            bodyView.visibility = View.VISIBLE
        } else {
            bodyView.visibility = View.GONE
        }

        // Advertiser / app icon
        val icon = nativeAd.icon?.drawable
        if (icon != null) {
            iconView.setImageDrawable(icon)
            iconView.visibility = View.VISIBLE
        } else {
            iconView.setImageDrawable(null)
            iconView.visibility = View.GONE
        }

        // Advertiser label (always keep explicit "Sponsored" visible alongside)
        val advertiser = nativeAd.advertiser?.takeIf { it.isNotBlank() }
            ?: nativeAd.store?.takeIf { it.isNotBlank() }
        if (!advertiser.isNullOrBlank()) {
            advertiserView.text = advertiser
            advertiserView.visibility = View.VISIBLE
            topBarSponsoredLabel.text = "$sponsoredText • $advertiser"
        } else {
            advertiserView.text = ""
            advertiserView.visibility = View.GONE
            topBarSponsoredLabel.text = sponsoredText
        }

        // Call-to-action button
        val cta = nativeAd.callToAction
        if (!cta.isNullOrBlank()) {
            callToActionButton.text = cta
            callToActionButton.visibility = View.VISIBLE
        } else {
            callToActionButton.visibility = View.GONE
        }

        // Finalize native ad registration so SDK tracks real impressions & clicks
        rootView.setNativeAd(nativeAd)
    }

    companion object {
        fun create(
            context: Context,
            adBadgeText: String,
            sponsoredText: String,
            iconDesc: String
        ): NativeAdViewHolder {
            val nativeAdView = NativeAdView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            // 1. Dedicated header bar with clear "Ad" badge, "Sponsored" label, and AdChoices overlay
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(16f), context.dp(10f), context.dp(8f), context.dp(10f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val topBarAdBadge = TextView(context).apply {
                text = adBadgeText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(context.dp(6f), context.dp(2f), context.dp(6f), context.dp(2f))
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = context.dp(8f)
                }
            }

            val topBarSponsoredLabel = TextView(context).apply {
                text = sponsoredText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val adChoicesView = AdChoicesView(context).apply {
                minimumWidth = context.dp(24f)
                minimumHeight = context.dp(24f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = context.dp(8f)
                }
            }

            headerRow.addView(topBarAdBadge)
            headerRow.addView(topBarSponsoredLabel)
            headerRow.addView(adChoicesView)

            val dividerView = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    context.dp(0.75f).coerceAtLeast(1)
                )
            }

            // 2. Main 16:9 MediaView matching DiscoverNewsCard's editorial hero image
            val mediaContainer = AspectRatioMediaContainer(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val mediaView = MediaView(context).apply {
                setImageScaleType(ImageView.ScaleType.CENTER_CROP)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            mediaContainer.addView(mediaView)

            // 3. Body content block matching DiscoverNewsCard padding and typography
            val contentBlock = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(context.dp(16f), context.dp(14f), context.dp(16f), context.dp(14f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val headlineView = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setLineSpacing(context.dp(2f).toFloat(), 1.0f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val bodyView = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setLineSpacing(context.dp(2f).toFloat(), 1.0f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = context.dp(8f)
                }
            }

            // 4. Footer attribution (icon + advertiser + Sponsored tag) and CTA button
            val footerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = context.dp(12f)
                }
            }

            val attributionRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginEnd = context.dp(12f)
                }
            }

            val iconView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = iconDesc
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(
                    context.dp(24f),
                    context.dp(24f)
                ).apply {
                    marginEnd = context.dp(8f)
                }
            }

            val advertiserColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val advertiserView = TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            val footerSponsoredBadge = TextView(context).apply {
                text = sponsoredText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setPadding(context.dp(5f), context.dp(1f), context.dp(5f), context.dp(1f))
                includeFontPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = context.dp(2f)
                }
            }

            advertiserColumn.addView(advertiserView)
            advertiserColumn.addView(footerSponsoredBadge)

            attributionRow.addView(iconView)
            attributionRow.addView(advertiserColumn)

            val callToActionButton = Button(context).apply {
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                minHeight = context.dp(48f)
                minimumHeight = context.dp(48f)
                minWidth = context.dp(88f)
                setPadding(context.dp(16f), context.dp(8f), context.dp(16f), context.dp(8f))
                setTextColor(Color.WHITE)
                stateListAnimator = null
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }

            footerRow.addView(attributionRow)
            footerRow.addView(callToActionButton)

            contentBlock.addView(headlineView)
            contentBlock.addView(bodyView)
            contentBlock.addView(footerRow)

            column.addView(headerRow)
            column.addView(dividerView)
            column.addView(mediaContainer)
            column.addView(contentBlock)

            nativeAdView.addView(column)

            val holder = NativeAdViewHolder(
                rootView = nativeAdView,
                mediaContainer = mediaContainer,
                mediaView = mediaView,
                topBarAdBadge = topBarAdBadge,
                topBarSponsoredLabel = topBarSponsoredLabel,
                headlineView = headlineView,
                bodyView = bodyView,
                iconView = iconView,
                advertiserView = advertiserView,
                footerSponsoredBadge = footerSponsoredBadge,
                callToActionButton = callToActionButton,
                adChoicesView = adChoicesView,
                dividerView = dividerView,
                cardInnerColumn = column
            )
            nativeAdView.setTag(R.id.tag_native_ad_holder, holder)
            return holder
        }
    }
}

private fun Context.dp(value: Float): Int =
    TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value,
        resources.displayMetrics
    ).toInt()

package com.shellrs.android.ads

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.shellrs.android.R

/** Loads the ad of [placement] while this shows and [active]: on showing it, and again once the ads are ready. */
@Composable
fun LoadsAd(ads: AdsModel, placement: AdPlacement, active: Boolean = true) {
    LaunchedEffect(placement, active, ads.ready, ads.covered) {
        if (active && !ads.covered) {
            ads.prepare(placement)
        }
    }
}

/** The ad of [placement] as an item of a list, between its sections: a native ad a card, a banner centred. */
fun LazyListScope.adItem(ads: AdsModel, placement: AdPlacement) {
    item(key = "ad-${placement.name}", contentType = "ad") {
        AdCard(ads, placement, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
    }
}

/**
 * The ad of [placement] on its own: a native ad a card of [container] (a list's cards' colour by
 * default), a banner as the SDK draws it. Nothing while there is no ad.
 */
@Composable
fun AdCard(
    ads: AdsModel,
    placement: AdPlacement,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    val ad = ads.ad(placement) ?: return
    when (val content = ad.content) {
        is NativeAd -> Card(
            modifier,
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = container),
        ) {
            NativeAdContent(content)
        }
        is AdView -> BannerAd(content, modifier)
    }
}

/** The native ad of [placement] as a card of a grid, as 状态's on a wide window: as its hosts' cards look. */
@Composable
fun AdGridCard(ads: AdsModel, placement: AdPlacement, modifier: Modifier = Modifier) {
    val content = ads.ad(placement)?.content as? NativeAd ?: return
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        NativeAdContent(content)
    }
}

/** A banner, its view kept by [AdsModel] so that a list's recomposing never loads another: moved into each frame that shows it. */
@Composable
private fun BannerAd(banner: AdView, modifier: Modifier) {
    AndroidView(
        factory = { FrameLayout(it) },
        update = { frame ->
            if (banner.parent !== frame) {
                (banner.parent as? ViewGroup)?.removeView(banner)
                frame.removeAllViews()
                frame.addView(banner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }
        },
        modifier = modifier.height(50.dp),
    )
}

/** The colours a native ad's words take, from the theme around it. */
private data class AdColors(val text: Int, val secondary: Int, val action: Int, val onAction: Int)

@Composable
private fun NativeAdContent(ad: NativeAd) {
    val scheme = MaterialTheme.colorScheme
    val colors = AdColors(scheme.onSurface.toArgb(), scheme.onSurfaceVariant.toArgb(), scheme.primary.toArgb(), scheme.onPrimary.toArgb())
    AndroidView(
        factory = { NativeAdCardView(it) },
        update = { it.show(ad, colors) },
        modifier = Modifier.fillMaxWidth(),
    )
}

/**
 * A native ad in the SDK's view of it (final, so held rather than extended), laid out as iOS's: its picture or video on the left, at least 120
 * by 120 as the SDK requires; beside it the 广告 mark and the advertiser, the headline, the body
 * and the action. The SDK puts its AdChoices mark in the top right corner of its view, whatever
 * view it is given for it: so that a card's rounded corner never clips it, the padding is outside
 * that view, and the first line keeps the corner free for it (谷歌广告 is about 49 wide). The SDK
 * handles the taps on the whole ad.
 */
@SuppressLint("ViewConstructor")
private class NativeAdCardView(context: Context) : FrameLayout(context) {
    private val ad = NativeAdView(context)
    private val media = MediaView(context)
    private val choices = AdChoicesView(context)
    private val badge = TextView(context)
    private val advertiser = TextView(context)
    private val headline = TextView(context)
    private val body = TextView(context)
    private val action = TextView(context)
    private var shown: NativeAd? = null

    init {
        val padding = dp(12)
        media.setImageScaleType(ImageView.ScaleType.FIT_CENTER)
        media.clipToOutline = true
        media.background = rounded(dp(8).toFloat(), 0x00000000)

        badge.text = context.getString(R.string.ads_badge)
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        badge.setTypeface(badge.typeface, Typeface.BOLD)
        badge.setTextColor(0xFFFFFFFF.toInt())
        // iOS's system orange.
        badge.background = rounded(dp(4).toFloat(), 0xFFFF9500.toInt())
        badge.setPadding(dp(4), dp(1), dp(4), dp(1))
        style(advertiser, 12f, lines = 1)
        style(headline, 16f, lines = 2)
        headline.setTypeface(headline.typeface, Typeface.BOLD)
        style(body, 13f, lines = 2)
        action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        action.setTypeface(action.typeface, Typeface.BOLD)
        action.setPadding(dp(12), dp(5), dp(12), dp(5))
        action.maxLines = 1

        val marks = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(badge, LinearLayout.LayoutParams(WRAP, WRAP))
            addView(advertiser, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = dp(6) })
            addView(choices, LinearLayout.LayoutParams(dp(CHOICES_WIDTH), dp(CHOICES_HEIGHT)).apply { marginStart = dp(4) })
        }
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(marks, LinearLayout.LayoutParams(MATCH, WRAP))
            addView(headline, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
            addView(body, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
            addView(action, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(8) })
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(media, LinearLayout.LayoutParams(dp(120), dp(120)))
            addView(words, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginStart = padding })
        }
        ad.addView(row, LayoutParams(MATCH, WRAP))
        setPadding(padding, padding, padding, padding)
        addView(ad, LayoutParams(MATCH, WRAP))

        ad.mediaView = media
        ad.headlineView = headline
        ad.bodyView = body
        ad.advertiserView = advertiser
        ad.callToActionView = action
        // Before the ad is set, or the SDK places the mark itself.
        ad.adChoicesView = choices
    }

    fun show(native: NativeAd, colors: AdColors) {
        advertiser.setTextColor(colors.secondary)
        headline.setTextColor(colors.text)
        body.setTextColor(colors.secondary)
        action.setTextColor(colors.onAction)
        action.background = rounded(dp(8).toFloat(), colors.action)
        if (shown === native) {
            return
        }
        headline.text = native.headline
        native.mediaContent?.let { media.mediaContent = it }
        show(advertiser, native.advertiser)
        show(body, native.body)
        show(action, native.callToAction)
        // Last: it registers the views above and makes the ad tappable.
        ad.setNativeAd(native)
        shown = native
    }

    private fun show(view: TextView, text: String?) {
        view.text = text
        view.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    private fun style(view: TextView, size: Float, lines: Int) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        view.maxLines = lines
        view.ellipsize = TextUtils.TruncateAt.END
    }

    private fun rounded(radius: Float, color: Int) = GradientDrawable().apply {
        cornerRadius = radius
        setColor(color)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

        /** The AdChoices mark's corner: 谷歌广告, the widest it shows, and its height. */
        const val CHOICES_WIDTH = 52
        const val CHOICES_HEIGHT = 16
    }
}

package com.shellrs.android.ads

import android.app.Activity
import android.app.Application
import android.util.Log
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.shellrs.android.BuildConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "ShellRS.Ads"

/**
 * AdMob banners and native ads, after Google's consent form (UMP) where the law asks for one: the
 * only file that talks to Google's SDKs, with the cards that show the ads (AdViews.kt). As iOS's
 * `GoogleAdsService`. The ads never use the advertising ID (the manifest takes the SDK's
 * permission out), as iOS's never ask for tracking.
 *
 * The consent form and a banner want the activity in front: [activity] gives it, or null while
 * the app is in the background.
 */
class GoogleAdsService private constructor(
    private val app: Application,
    private val activity: () -> Activity?,
    private val bannerUnit: String,
    private val nativeUnit: String,
) : AdsService {
    private val consent: ConsentInformation = UserMessagingPlatform.getConsentInformation(app)

    override val formats: Set<AdFormat> = buildSet {
        if (bannerUnit.isNotEmpty()) add(AdFormat.BANNER)
        if (nativeUnit.isNotEmpty()) add(AdFormat.NATIVE)
    }

    override suspend fun gatherConsent(): Boolean {
        val activity = activity()
        if (activity == null) {
            Log.i(TAG, "No activity in front for the consent form: asking again when the app comes forward")
            return consent.canRequestAds()
        }
        val parameters = ConsentRequestParameters.Builder().apply {
            // To see the form as a user in the EEA does: a debug build with -Pshellrs.umpDebugEea=true.
            if (BuildConfig.UMP_DEBUG_EEA) {
                setConsentDebugSettings(
                    ConsentDebugSettings.Builder(activity)
                        .setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
                        .build(),
                )
            }
        }.build()
        suspendCancellableCoroutine { done ->
            consent.requestConsentInfoUpdate(
                activity,
                parameters,
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                        error?.let { Log.w(TAG, "The consent form failed: ${it.message}") }
                        if (done.isActive) done.resume(Unit)
                    }
                },
                { error ->
                    // Offline, or the form would not load: what was agreed before holds.
                    Log.w(TAG, "Consent (UMP) failed: ${error.message}")
                    if (done.isActive) done.resume(Unit)
                },
            )
        }
        Log.i(TAG, "Consent status ${consent.consentStatus}, can request ads: ${consent.canRequestAds()}")
        return consent.canRequestAds()
    }

    override fun startSdk() {
        // Off the main thread, as Google advises: it may take a moment.
        Thread({ MobileAds.initialize(app) }, "ads-init").start()
        Log.i(TAG, "The ads SDK started")
    }

    override suspend fun load(format: AdFormat): Any = when (format) {
        AdFormat.BANNER -> loadBanner()
        AdFormat.NATIVE -> loadNative()
    }

    /**
     * One banner, the standard 320 by 50, which fits beside the hosts on every phone. After that
     * the SDK refreshes it itself, as the ad unit says, while it shows.
     */
    private suspend fun loadBanner(): AdView = suspendCancellableCoroutine { done ->
        val banner = AdView(activity() ?: app)
        banner.setAdSize(AdSize.BANNER)
        banner.adUnitId = bannerUnit
        banner.adListener = object : AdListener() {
            override fun onAdLoaded() {
                if (done.isActive) done.resume(banner)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                if (done.isActive) {
                    banner.destroy()
                    done.resumeWithException(AdLoadFailed(error.message))
                }
            }
        }
        done.invokeOnCancellation { banner.destroy() }
        banner.loadAd(AdRequest.Builder().build())
    }

    /** One native ad, its AdChoices mark in the top right corner as on iOS. */
    private suspend fun loadNative(): NativeAd = suspendCancellableCoroutine { done ->
        val loader = AdLoader.Builder(activity() ?: app, nativeUnit)
            .forNativeAd { ad ->
                if (done.isActive) done.resume(ad) else ad.destroy()
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (done.isActive) done.resumeWithException(AdLoadFailed(error.message))
                }
            })
            .withNativeAdOptions(NativeAdOptions.Builder().setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT).build())
            .build()
        loader.loadAd(AdRequest.Builder().build())
    }

    override fun release(content: Any) {
        when (content) {
            is NativeAd -> content.destroy()
            is AdView -> content.destroy()
        }
    }

    override val privacyOptionsRequired: Boolean
        get() = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    override fun showPrivacyOptions() {
        val activity = activity() ?: return
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            error?.let { Log.w(TAG, "The privacy options form failed: ${it.message}") }
        }
    }

    class AdLoadFailed(message: String) : Exception(message)

    companion object {
        /** This build's: none without an ad unit (-Pshellrs.noAds=true). */
        fun of(app: Application, activity: () -> Activity?): GoogleAdsService? {
            val banner = BuildConfig.BANNER_AD_UNIT
            val native = BuildConfig.NATIVE_AD_UNIT
            if (banner.isEmpty() && native.isEmpty()) {
                return null
            }
            return GoogleAdsService(app, activity, banner, native)
        }
    }
}

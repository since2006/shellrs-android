package com.shellrs.android.ads

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What an ad is: a banner the SDK draws itself, or a native ad laid out here. */
enum class AdFormat { BANNER, NATIVE }

/**
 * Where an ad goes, one each, as on iOS (docs/ADS.md there). Never over a terminal or its files,
 * nor in the forms and the settings, nor in a wide window's sidebar. A phone's 主机 has a banner,
 * a third of a native ad's height, so as not to push the hosts down; a wide window has room for a
 * native ad there. A phone's 状态 has none: it would come between the hosts' cards.
 */
enum class AdPlacement(val format: AdFormat) {
    /** A wide window's 状态, a card of its grid after the first host's. */
    WIDE_STATUS(AdFormat.NATIVE),

    /** A narrow window's 主机, after 最近连接. */
    HOSTS(AdFormat.BANNER),

    /** A wide window's 主机, after 最近连接. */
    WIDE_HOSTS(AdFormat.NATIVE),

    /** 终端, after the terminals, or under 没有打开的终端. */
    SESSIONS(AdFormat.NATIVE),

    /** A wide window's 终端 with none open, after the hosts connected lately. */
    START(AdFormat.NATIVE),
}

/** An ad, loaded: the SDK's banner view or native ad, opaque here so that the model runs without the SDK. */
class LoadedAd(val content: Any, val loadedAt: Long)

/** The ads SDK and its consent form, as the model needs them. */
interface AdsService {
    /** The formats the build has an ad unit for. */
    val formats: Set<AdFormat>

    /** Updates what the user agreed to, asking them where the law says it must; then whether ads may be requested. */
    suspend fun gatherConsent(): Boolean

    fun startSdk()

    suspend fun load(format: AdFormat): Any

    /** An ad no longer shown: what it holds goes. */
    fun release(content: Any)

    /** The law asks for a way to change the choice (the EEA, the UK and others). */
    val privacyOptionsRequired: Boolean

    fun showPrivacyOptions()
}

/**
 * The ads, as iOS's `AdsModel`: first Google's consent form where the law asks for it, then the SDK,
 * then one ad per placement, loaded when it is shown. No 去除广告 yet: it will be bought through
 * Google Play. Without a [service] (no ad unit in the build, or the tests) there is nothing at all:
 * no consent form, no SDK, no request to Google.
 */
class AdsModel(
    private val service: AdsService?,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Consent is settled and the SDK started: ads can be requested. */
    var ready by mutableStateOf(false)
        private set

    /**
     * The pages with ads are under something else: a phone's terminal over its tabs. They show none
     * meanwhile, so that no ad counts as seen where it cannot be.
     */
    var covered by mutableStateOf(false)

    /**
     * The law asks for a way to change the choice. The settings show none for now (the user's
     * decision, 2026-11): [showPrivacyOptions] stays for when they do.
     */
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    private val loaded = mutableStateMapOf<AdPlacement, LoadedAd>()
    private val loading = mutableSetOf<AdPlacement>()
    private val failedAt = mutableMapOf<AdPlacement, Long>()
    private var starting = false

    /** Whether this build has ads at all. */
    val available: Boolean
        get() = service != null

    fun ad(placement: AdPlacement): LoadedAd? = if (covered) null else loaded[placement]

    /** The app started or came forward: consent may not have been settled before, offline. */
    fun cameForward() {
        scope.launch { start() }
    }

    /**
     * Loads the ad of [placement], unless it has one still fresh, failed a moment ago, or the build
     * has no unit of its format.
     */
    suspend fun prepare(placement: AdPlacement) {
        val service = service ?: return
        if (!ready || placement in loading || placement.format !in service.formats) {
            return
        }
        val time = now()
        val shown = loaded[placement]
        if (shown != null && !expired(shown, placement, time)) {
            return
        }
        val failed = failedAt[placement]
        if (failed != null && time - failed < RETRY_MS) {
            return
        }
        loading += placement
        try {
            val content = service.load(placement.format)
            loaded[placement] = LoadedAd(content, now())
            failedAt -= placement
            shown?.let { service.release(it.content) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            failedAt[placement] = now()
            // An expired ad no longer counts: better none.
            if (shown != null && expired(shown, placement, now())) {
                loaded -= placement
                service.release(shown.content)
            }
        } finally {
            loading -= placement
        }
    }

    /** Google's form, to change what was agreed: for a 广告隐私设置 entry, which the settings don't have for now. */
    fun showPrivacyOptions() {
        service?.showPrivacyOptions()
    }

    /** Google asks not to show a native ad loaded over an hour ago; a banner refreshes itself, as its ad unit says. */
    private fun expired(ad: LoadedAd, placement: AdPlacement, time: Long): Boolean =
        placement.format == AdFormat.NATIVE && time - ad.loadedAt >= LIFETIME_MS

    private suspend fun start() {
        val service = service ?: return
        if (ready || starting) {
            return
        }
        starting = true
        try {
            val canRequest = service.gatherConsent()
            privacyOptionsRequired = service.privacyOptionsRequired
            if (canRequest) {
                service.startSdk()
                ready = true
            }
        } finally {
            starting = false
        }
    }

    companion object {
        /** How long a native ad shows: an hour, as Google asks. */
        const val LIFETIME_MS = 60 * 60 * 1000L

        /** After a failed load, how long before that placement tries again. */
        const val RETRY_MS = 60 * 1000L
    }
}

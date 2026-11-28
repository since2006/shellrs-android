package com.shellrs.android.ads

import com.shellrs.android.BuildConfig
import com.shellrs.android.TestMain
import com.shellrs.android.waitUntil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ads' rules, as iOS's AdsModelTests: with a stand-in for Google's SDK, which never runs in the tests. */
class AdsModelTest {
    private class FakeService(
        override val formats: Set<AdFormat> = AdFormat.entries.toSet(),
        var consent: Boolean = true,
    ) : AdsService {
        var asked = 0
        var started = 0
        val loads = mutableListOf<AdFormat>()
        val released = mutableListOf<Any>()
        var fails = false
        override var privacyOptionsRequired = false

        override suspend fun gatherConsent(): Boolean {
            asked += 1
            return consent
        }

        override fun startSdk() {
            started += 1
        }

        override suspend fun load(format: AdFormat): Any {
            loads += format
            if (fails) throw IllegalStateException("no fill")
            return "${format.name}-${loads.size}"
        }

        override fun release(content: Any) {
            released += content
        }

        override fun showPrivacyOptions() {}
    }

    private var time = 0L
    private val scope = CoroutineScope(SupervisorJob() + TestMain.dispatcher)

    private fun model(service: AdsService?) = AdsModel(service, scope) { time }

    @Test
    fun withoutAServiceNothingAtAll() = TestMain.run {
        val ads = model(null)
        assertFalse(ads.available)
        ads.cameForward()
        ads.prepare(AdPlacement.SESSIONS)
        assertFalse(ads.ready)
        assertNull(ads.ad(AdPlacement.SESSIONS))
    }

    @Test
    fun theSdkStartsOnlyOnceConsentAllowsIt() = TestMain.run {
        val service = FakeService(consent = false)
        val ads = model(service)
        ads.cameForward()
        waitUntil("asked") { service.asked == 1 }
        ads.prepare(AdPlacement.SESSIONS)
        assertFalse(ads.ready)
        assertEquals(0, service.started)
        assertTrue(service.loads.isEmpty())
        // Coming forward again, online this time.
        service.consent = true
        service.privacyOptionsRequired = true
        ads.cameForward()
        waitUntil("ready") { ads.ready }
        assertEquals(2, service.asked)
        assertEquals(1, service.started)
        assertTrue(ads.privacyOptionsRequired)
        // Once started, coming forward asks nothing more.
        ads.cameForward()
        kotlinx.coroutines.delay(100)
        assertEquals(2, service.asked)
        assertEquals(1, service.started)
    }

    @Test
    fun aNativeAdShowsForAnHourThenAnotherReplacesIt() = TestMain.run {
        val service = FakeService()
        val ads = model(service)
        ads.cameForward()
        waitUntil("ready") { ads.ready }
        ads.prepare(AdPlacement.SESSIONS)
        val first = ads.ad(AdPlacement.SESSIONS)!!.content
        assertEquals(listOf(AdFormat.NATIVE), service.loads)
        // Shown again within the hour: the same one.
        time += AdsModel.LIFETIME_MS - 1
        ads.prepare(AdPlacement.SESSIONS)
        assertSame(first, ads.ad(AdPlacement.SESSIONS)!!.content)
        time += 1
        ads.prepare(AdPlacement.SESSIONS)
        assertEquals(2, service.loads.size)
        assertEquals(listOf(first), service.released)
        // Each placement its own.
        ads.prepare(AdPlacement.START)
        assertEquals(3, service.loads.size)
    }

    @Test
    fun aBannerStaysAsItRefreshesItself() = TestMain.run {
        val service = FakeService()
        val ads = model(service)
        ads.cameForward()
        waitUntil("ready") { ads.ready }
        ads.prepare(AdPlacement.HOSTS)
        time += 3 * AdsModel.LIFETIME_MS
        ads.prepare(AdPlacement.HOSTS)
        assertEquals(listOf(AdFormat.BANNER), service.loads)
    }

    @Test
    fun aFailedPlacementWaitsAMinuteAndAnExpiredAdGoes() = TestMain.run {
        val service = FakeService()
        val ads = model(service)
        ads.cameForward()
        waitUntil("ready") { ads.ready }
        ads.prepare(AdPlacement.WIDE_HOSTS)
        val first = ads.ad(AdPlacement.WIDE_HOSTS)!!.content
        time += AdsModel.LIFETIME_MS
        service.fails = true
        ads.prepare(AdPlacement.WIDE_HOSTS)
        // Over an hour old: better none.
        assertNull(ads.ad(AdPlacement.WIDE_HOSTS))
        assertEquals(listOf(first), service.released)
        time += AdsModel.RETRY_MS - 1
        ads.prepare(AdPlacement.WIDE_HOSTS)
        assertEquals(2, service.loads.size)
        time += 1
        service.fails = false
        ads.prepare(AdPlacement.WIDE_HOSTS)
        assertEquals(3, service.loads.size)
        assertTrue(ads.ad(AdPlacement.WIDE_HOSTS) != null)
    }

    @Test
    fun aFormatWithoutAnAdUnitNeverLoads() = TestMain.run {
        val service = FakeService(formats = setOf(AdFormat.NATIVE))
        val ads = model(service)
        ads.cameForward()
        waitUntil("ready") { ads.ready }
        ads.prepare(AdPlacement.HOSTS)
        assertTrue(service.loads.isEmpty())
        assertNull(ads.ad(AdPlacement.HOSTS))
    }

    @Test
    fun noAdWhileTheTabsAreCovered() = TestMain.run {
        val service = FakeService()
        val ads = model(service)
        ads.cameForward()
        waitUntil("ready") { ads.ready }
        ads.prepare(AdPlacement.SESSIONS)
        ads.covered = true
        assertNull(ads.ad(AdPlacement.SESSIONS))
        ads.covered = false
        assertTrue(ads.ad(AdPlacement.SESSIONS) != null)
    }

    /** As iOS's debugBuildsAskForGoogleTestAdsOnly: the real ad units go only into release builds. */
    @Test
    fun debugBuildsAskForGoogleTestAdsOnly() {
        val testPublisher = "ca-app-pub-3940256099942544/"
        assertTrue(BuildConfig.BANNER_AD_UNIT, BuildConfig.BANNER_AD_UNIT.startsWith(testPublisher))
        assertTrue(BuildConfig.NATIVE_AD_UNIT, BuildConfig.NATIVE_AD_UNIT.startsWith(testPublisher))
    }
}

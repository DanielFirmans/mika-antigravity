package com.wangzan101.mika.wave4

import com.wangzan101.mika.deepwork.DeepWorkPhase
import com.wangzan101.mika.deepwork.DeepWorkPresets
import com.wangzan101.mika.deepwork.DeepWorkStore
import com.wangzan101.mika.downloads.EmbeddedMediaEngine
import com.wangzan101.mika.finance.FinanceStore
import com.wangzan101.mika.finance.WishlistStatus
import com.wangzan101.mika.habits.HabitStore
import com.wangzan101.mika.habits.NightlyJournalEntry
import com.wangzan101.mika.security.ScamRiskLevel
import com.wangzan101.mika.security.ScamShieldAnalyzer
import com.wangzan101.mika.security.ScamShieldState
import com.wangzan101.mika.settings.KeyCipher
import com.wangzan101.mika.study.FlashcardStore
import com.wangzan101.mika.translator.MlKitOfflineTranslator
import com.wangzan101.mika.translator.TranslateEngineMode
import com.wangzan101.mika.translator.TranslateStore
import com.wangzan101.mika.triggers.PlaceTriggerKind
import com.wangzan101.mika.triggers.PlaceTriggerRule
import com.wangzan101.mika.triggers.PlaceTriggerStore
import com.wangzan101.mika.vault.BiometricVaultManager
import com.wangzan101.mika.vault.VaultCategory
import com.wangzan101.mika.vault.VaultEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate

class Wave4And5FeatureTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun mlKitOfflineTranslatorAndConfigPersistence() {
        assertEquals("id", MlKitOfflineTranslator.mapLanguageCode("Indonesian"))
        assertEquals("en", MlKitOfflineTranslator.mapLanguageCode("English"))
        assertEquals("ja", MlKitOfflineTranslator.mapLanguageCode("Japanese"))

        val dir = temp.newFolder("translate-cfg")
        val store = TranslateStore(dir)
        store.update { it.copy(engineMode = TranslateEngineMode.MlKitOffline, targetLanguage = "Indonesian") }
        val reloaded = TranslateStore(dir)
        assertEquals(TranslateEngineMode.MlKitOffline, reloaded.config.value.engineMode)
        assertEquals("Indonesian", reloaded.config.value.targetLanguage)
    }

    @Test
    fun embeddedMediaEngineRecognizesSupportedLinksAndTorrents() {
        assertTrue(EmbeddedMediaEngine.isMediaSiteUrl("https://www.tiktok.com/@user/video/123"))
        assertTrue(EmbeddedMediaEngine.isMediaSiteUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(EmbeddedMediaEngine.isMediaSiteUrl("https://www.instagram.com/reel/abc"))
        assertFalse(EmbeddedMediaEngine.isMediaSiteUrl("https://example.com/archive.zip"))

        assertTrue(EmbeddedMediaEngine.isMagnetOrTorrentOrFtp("magnet:?xt=urn:btih:0123456789ABCDEF"))
        assertTrue(EmbeddedMediaEngine.isMagnetOrTorrentOrFtp("https://mirror.example.org/ubuntu.iso.torrent"))
        assertTrue(EmbeddedMediaEngine.isMagnetOrTorrentOrFtp("ftp://ftp.example.org/pub/file.bin"))
        assertFalse(EmbeddedMediaEngine.isMagnetOrTorrentOrFtp("https://example.com/file.pdf"))
    }

    @Test
    fun deepWorkStorePresetsAndSocialShield() {
        val dir = temp.newFolder("deepwork")
        val store = DeepWorkStore(dir)
        assertEquals(3, DeepWorkPresets.ALL.size)
        assertTrue(
            DeepWorkStore.isSocialPackageBlocked(
                phase = DeepWorkPhase.Focus,
                running = true,
                shieldEnabled = true,
                blockedPackages = store.current().blockedPackages,
                packageName = "com.whatsapp",
            ),
        )
        assertFalse(
            DeepWorkStore.isSocialPackageBlocked(
                phase = DeepWorkPhase.Break,
                running = true,
                shieldEnabled = true,
                blockedPackages = store.current().blockedPackages,
                packageName = "com.whatsapp",
            ),
        )
        assertFalse(
            DeepWorkStore.isSocialPackageBlocked(
                phase = DeepWorkPhase.Focus,
                running = false,
                shieldEnabled = true,
                blockedPackages = store.current().blockedPackages,
                packageName = "com.whatsapp",
            ),
        )
    }

    @Test
    fun placeTriggersMatchWifiAndGeofenceWithCooldown() {
        assertEquals("KantorWiFi", PlaceTriggerStore.cleanSsid("\"KantorWiFi\""))
        assertEquals("", PlaceTriggerStore.cleanSsid("<unknown ssid>"))

        val wifiRule = PlaceTriggerRule(
            id = "t1",
            name = "Kantor",
            kind = PlaceTriggerKind.WifiSsid,
            ssid = "MikaOffice",
            cooldownMinutes = 30,
            lastTriggeredAtMs = 1_000_000L,
        )
        assertTrue(PlaceTriggerStore.matchesWifi("mikaoffice", wifiRule))
        assertFalse(PlaceTriggerStore.matchesWifi("HomeWiFi", wifiRule))
        assertFalse(PlaceTriggerStore.isCooldownReady(wifiRule, nowMs = 1_500_000L))
        assertTrue(PlaceTriggerStore.isCooldownReady(wifiRule, nowMs = 3_000_000L))

        val geoRule = PlaceTriggerRule(
            id = "t2",
            name = "Home",
            kind = PlaceTriggerKind.Geofence,
            latitude = -6.2000,
            longitude = 106.8167,
            radiusMeters = 200,
        )
        assertTrue(PlaceTriggerStore.matchesGeofence(-6.2005, 106.8169, geoRule))
        assertFalse(PlaceTriggerStore.matchesGeofence(-6.2500, 106.9000, geoRule))
    }

    @Test
    fun habitStoreTracksStreaksAndJournals() {
        val dir = temp.newFolder("habits")
        val store = HabitStore(dir)
        val today = LocalDate.of(2026, 12, 11)
        val habit = store.addHabit("Olahraga", targetPerWeek = 5)
        store.setCheckin(habit.id, today.minusDays(2), done = true)
        store.setCheckin(habit.id, today.minusDays(1), done = true)
        val updated = store.setCheckin(habit.id, today, done = true)
        assertNotNull(updated)
        assertEquals(3, HabitStore.streakOf(updated!!, today))
        assertEquals(listOf(false, false, false, false, true, true, true), HabitStore.last7DaysDone(updated, today))

        store.saveJournal(
            NightlyJournalEntry(
                dateKey = today.toString(),
                mood = "Focused",
                wins = "Completed release tests",
                completedHabitsSnapshot = listOf("Olahraga"),
                updatedAtMs = 999L,
            ),
        )
        assertEquals(1, HabitStore(dir).current().journals.size)
    }

    @Test
    fun biometricVaultEncryptsAndWipesMemoryOnLock() {
        val dir = temp.newFolder("vault")
        val testCipher = object : KeyCipher {
            override fun encrypt(plain: ByteArray): ByteArray = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
            override fun decrypt(data: ByteArray): ByteArray = data.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
        assertEquals("mika-biometric-vault", BiometricVaultManager.KEY_ALIAS)

        val mgr = BiometricVaultManager(dir, testCipher)
        assertFalse(mgr.unlocked.value)
        mgr.unlockAfterBiometricAuth()
        assertTrue(mgr.unlocked.value)

        mgr.upsert(VaultEntry(id = "", title = "Bank PIN", category = VaultCategory.CardPin, secret = "123456"))
        assertEquals(1, mgr.entries.value.size)

        mgr.lock()
        assertFalse(mgr.unlocked.value)
        assertTrue(mgr.entries.value.isEmpty())

        val reloaded = BiometricVaultManager(dir, testCipher)
        reloaded.unlockAfterBiometricAuth()
        assertEquals(1, reloaded.entries.value.size)
        assertEquals("123456", reloaded.entries.value.first().secret)
    }

    @Test
    fun scamShieldDetectsApkBaitsAndPhishingLinksWithDefaultOn() {
        assertTrue(ScamShieldState().enabled)

        val apkHit = ScamShieldAnalyzer.inspect("Lihat surat undangan pernikahan resmi Undangan.apk")
        assertNotNull(apkHit)
        assertEquals(ScamRiskLevel.High, apkHit!!.first)

        val ipHit = ScamShieldAnalyzer.inspect("Segera verifikasi blokir rekening di http://192.168.10.22/otp")
        assertNotNull(ipHit)
        assertEquals(ScamRiskLevel.High, ipHit!!.first)

        val safe = ScamShieldAnalyzer.inspect("Rapat tim jam 14:00 di ruang meeting utama")
        assertNull(safe)
    }

    @Test
    fun financeWishlistCoolingOffAndImpulseSavings() {
        var now = 1_000_000L
        val dir = temp.newFolder("finance-wish")
        val store = FinanceStore(settingsDir = dir, clock = { now })

        val item = store.addWishlistItem(
            title = "Mechanical Keyboard",
            amount = 750_000.0,
            currencyCode = "IDR",
            coolingHours = 48,
        )
        assertNotNull(item)
        assertEquals(WishlistStatus.Cooling, item!!.status)
        assertFalse(item.isCoolingDone(now))
        assertEquals(48 * 3_600_000L, item.remainingCoolingMs(now))

        now += 24 * 3_600_000L
        assertEquals(0.5f, item.coolingProgress(now), 0.01f)
        assertFalse(item.isCoolingDone(now))

        val skipped = store.skipWishlistItem(item.id)
        assertEquals(WishlistStatus.Skipped, skipped?.status)
        assertEquals(750_000.0, store.current().impulseSavedTotalIdr, 0.01)
    }

    @Test
    fun flashcardSm2UpdatesIntervalsAndResetsOnLapse() {
        val dir = temp.newFolder("flashcards")
        val store = FlashcardStore(dir)
        val deck = store.createDeck("Kotlin", listOf("What is StateFlow?" to "Hot observable state holder"))
        val card = deck.cards.first()

        val good1 = FlashcardStore.applySm2(card, quality = 3, nowMs = 1_000L)
        assertEquals(1, good1.repetitions)
        assertEquals(1, good1.intervalDays)

        val good2 = FlashcardStore.applySm2(good1, quality = 4, nowMs = 2_000L)
        assertEquals(2, good2.repetitions)
        assertTrue(good2.intervalDays >= 3)

        val lapse = FlashcardStore.applySm2(good2, quality = 1, nowMs = 3_000L)
        assertEquals(0, lapse.repetitions)
        assertEquals(0, lapse.intervalDays)
    }
}

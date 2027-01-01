package com.example

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.QuranCard
import com.example.data.QuranDatabase
import com.example.data.SurahDurationManager
import com.example.ui.ScheduleUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
class ScheduleOverlapTest {

    @Test
    fun formatDurationExact_displaysExactHoursMinutesAndSecondsInArabic() {
        val oneHour42Min15Sec = ((1L * 3600L) + (42L * 60L) + 15L) * 1000L
        assertEquals("1 ساعة و 42 دقيقة و 15 ثانية", SurahDurationManager.formatDurationExact(oneHour42Min15Sec))

        val twoHours15Min = ((2L * 3600L) + (15L * 60L)) * 1000L
        assertEquals("2 ساعة و 15 دقيقة", SurahDurationManager.formatDurationExact(twoHours15Min))

        val thirtyMin = 30L * 60_000L
        assertEquals("30 دقيقة", SurahDurationManager.formatDurationExact(thirtyMin))

        val fortyFiveSec = 45_000L
        assertEquals("45 ثانية", SurahDurationManager.formatDurationExact(fortyFiveSec))

        assertEquals("", SurahDurationManager.formatDurationExact(0L))
    }

    @Test
    fun userScenario_cardAt730Lasting45MinOverlapsCardScheduledAt800_andReturnsName() {
        val cardA = QuranCard(
            id = 1,
            title = "سورة الكهف",
            clipboardText = "18",
            scheduledHour = 7,
            scheduledMinute = 30,
            scheduledPeriod = "صباح",
            scheduledDays = null,
            durationMs = 45L * 60_000L // 7:30 -> 8:15
        )

        val overlap = ScheduleUtils.findScheduleOverlap(
            editingCardId = null,
            candidateHour = 8,
            candidateMinute = 0,
            candidatePeriod = "صباح",
            candidateDays = null,
            candidateDurationMs = 15L * 60_000L,
            existingCards = listOf(cardA)
        )

        assertNotNull("Scheduling at 8:00 while a 45-min Surah started at 7:30 must detect overlap", overlap)
        assertEquals("سورة الكهف", overlap!!.conflictingCard.title)
        assertEquals("7:30 صباحاً", overlap.existingStartFormatted)
        assertEquals("8:15 صباحاً", overlap.existingEndFormatted)
    }

    @Test
    fun adjacentBoundary_cardEndingExactlyAt800DoesNotOverlap800Start() {
        val cardA = QuranCard(
            id = 1,
            title = "سورة يس",
            clipboardText = "36",
            scheduledHour = 7,
            scheduledMinute = 30,
            scheduledPeriod = "صباح",
            scheduledDays = null,
            durationMs = 30L * 60_000L // 7:30 -> 8:00
        )

        val overlap = ScheduleUtils.findScheduleOverlap(
            editingCardId = null,
            candidateHour = 8,
            candidateMinute = 0,
            candidatePeriod = "صباح",
            candidateDays = null,
            candidateDurationMs = 20L * 60_000L,
            existingCards = listOf(cardA)
        )

        assertNull("Ending at 8:00 and starting next at 8:00 should NOT conflict", overlap)
    }

    @Test
    fun fractionalMinutesRoundUpForOverlap_so30Min20SecStillPlayingAt800Overlaps() {
        val cardA = QuranCard(
            id = 1,
            title = "سورة الرحمن",
            clipboardText = "55",
            scheduledHour = 7,
            scheduledMinute = 30,
            scheduledPeriod = "صباح",
            scheduledDays = null,
            durationMs = (30L * 60_000L) + 20_000L // ends 8:00:20 -> rounds up to 8:01
        )

        val overlap = ScheduleUtils.findScheduleOverlap(
            editingCardId = null,
            candidateHour = 8,
            candidateMinute = 0,
            candidatePeriod = "صباح",
            candidateDays = null,
            candidateDurationMs = 10L * 60_000L,
            existingCards = listOf(cardA)
        )

        assertNotNull(overlap)
        assertEquals("سورة الرحمن", overlap!!.conflictingCard.title)
    }

    @Test
    fun dayOfWeekFiltering_separateDaysDoNotOverlap_everyDayOverlaps() {
        val fridayCard = QuranCard(
            id = 2,
            title = "سورة الجمعة",
            clipboardText = "62",
            scheduledHour = 7,
            scheduledMinute = 30,
            scheduledPeriod = "صباح",
            scheduledDays = Calendar.FRIDAY.toString(),
            durationMs = 45L * 60_000L
        )

        val saturdayCandidate = ScheduleUtils.findScheduleOverlap(
            editingCardId = null,
            candidateHour = 8,
            candidateMinute = 0,
            candidatePeriod = "صباح",
            candidateDays = Calendar.SATURDAY.toString(),
            candidateDurationMs = 10L * 60_000L,
            existingCards = listOf(fridayCard)
        )
        assertNull("Different days of week should not conflict", saturdayCandidate)

        val everyDayCandidate = ScheduleUtils.findScheduleOverlap(
            editingCardId = null,
            candidateHour = 8,
            candidateMinute = 0,
            candidatePeriod = "صباح",
            candidateDays = null,
            candidateDurationMs = 10L * 60_000L,
            existingCards = listOf(fridayCard)
        )
        assertNotNull("Every-day card overlaps Friday-only card", everyDayCandidate)
    }

    @Test
    fun midnightWraparound_lateFridayCardOverlapsEarlySaturdayCard() {
        val fridayLateCard = QuranCard(
            id = 3,
            title = "سورة البقرة",
            clipboardText = "2",
            scheduledHour = 11,
            scheduledMinute = 30,
            scheduledPeriod = "مساء",
            scheduledDays = Calendar.FRIDAY.toString(),
            durationMs = 60L * 60_000L // 11:30 PM Fri -> 12:30 AM Sat
        )

        val overlap = ScheduleUtils.findScheduleOverlap(
            editingCardId = null,
            candidateHour = 12,
            candidateMinute = 15,
            candidatePeriod = "صباح",
            candidateDays = Calendar.SATURDAY.toString(),
            candidateDurationMs = 15L * 60_000L,
            existingCards = listOf(fridayLateCard)
        )

        assertNotNull("Midnight wraparound from Friday 23:30 into Saturday 00:30 must conflict with Saturday 00:15", overlap)
        assertEquals("سورة البقرة", overlap!!.conflictingCard.title)
    }

    @Test
    fun editingExistingCard_excludesItselfFromOverlapCheck() {
        val existingCard = QuranCard(
            id = 10,
            title = "سورة الملك",
            clipboardText = "67",
            scheduledHour = 7,
            scheduledMinute = 30,
            scheduledPeriod = "صباح",
            scheduledDays = null,
            durationMs = 45L * 60_000L
        )

        val overlap = ScheduleUtils.findScheduleOverlap(
            editingCardId = 10,
            candidateHour = 7,
            candidateMinute = 45,
            candidatePeriod = "صباح",
            candidateDays = null,
            candidateDurationMs = 45L * 60_000L,
            existingCards = listOf(existingCard)
        )

        assertNull("Editing a card must not treat the same card's old schedule as a conflict", overlap)
    }

    @Test
    fun roomDatabase_storesAndReadsDurationMsOnVersion7() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val db = Room.inMemoryDatabaseBuilder(context, QuranDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.quranCardDao()
            val expectedDuration = 2_735_000L // 45 min 35 sec
            dao.insertCard(
                QuranCard(
                    title = "سورة الكهف",
                    clipboardText = "18",
                    scheduledHour = 7,
                    scheduledMinute = 30,
                    scheduledPeriod = "صباح",
                    durationMs = expectedDuration
                )
            )
            val cards = dao.getAllCards().first()
            assertEquals(1, cards.size)
            assertEquals(expectedDuration, cards[0].durationMs)

            dao.updateDuration(cards[0].id, 3_600_000L)
            val updated = dao.getAllCards().first()
            assertEquals(3_600_000L, updated[0].durationMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun roomMigration6To7_preservesExistingCardsAndDefaultsDurationMsToZero() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val dbName = "migration_test_v6_to_v7.db"
        context.deleteDatabase(dbName)

        // Create a real v6 SQLite database manually before letting Room v7 open & migrate it
        val v6Callback = object : SupportSQLiteOpenHelper.Callback(6) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `quran_cards` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`clipboardText` TEXT NOT NULL, " +
                        "`imageUri` TEXT, " +
                        "`presetResName` TEXT, " +
                        "`reciterIdentifier` TEXT, " +
                        "`notificationTriggerWord` TEXT, " +
                        "`youtubeUrl` TEXT, " +
                        "`sortOrder` INTEGER NOT NULL DEFAULT 0, " +
                        "`timestamp` INTEGER NOT NULL DEFAULT 0, " +
                        "`scheduledHour` INTEGER, " +
                        "`scheduledPeriod` TEXT, " +
                        "`scheduledMinute` INTEGER NOT NULL DEFAULT 0, " +
                        "`scheduledDays` TEXT)"
                )
                db.execSQL(
                    "INSERT INTO `quran_cards` (`id`, `title`, `clipboardText`, `scheduledHour`, `scheduledPeriod`, `scheduledMinute`) " +
                        "VALUES (1, 'سورة الفاتحة', '1', 7, 'صباح', 30)"
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(v6Callback)
                .build()
        )
        helper.writableDatabase.close()
        helper.close()

        val migration6to7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `quran_cards_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `clipboardText` TEXT NOT NULL, `imageUri` TEXT, `presetResName` TEXT, `reciterIdentifier` TEXT, `notificationTriggerWord` TEXT, `youtubeUrl` TEXT, `sortOrder` INTEGER NOT NULL DEFAULT 0, `timestamp` INTEGER NOT NULL DEFAULT 0, `scheduledHour` INTEGER, `scheduledPeriod` TEXT, `scheduledMinute` INTEGER NOT NULL DEFAULT 0, `scheduledDays` TEXT, `durationMs` INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("INSERT INTO `quran_cards_new` (`id`, `title`, `clipboardText`, `imageUri`, `presetResName`, `reciterIdentifier`, `notificationTriggerWord`, `youtubeUrl`, `sortOrder`, `timestamp`, `scheduledHour`, `scheduledPeriod`, `scheduledMinute`, `scheduledDays`) SELECT `id`, `title`, `clipboardText`, `imageUri`, `presetResName`, `reciterIdentifier`, `notificationTriggerWord`, `youtubeUrl`, `sortOrder`, `timestamp`, `scheduledHour`, `scheduledPeriod`, `scheduledMinute`, `scheduledDays` FROM `quran_cards`")
                db.execSQL("DROP TABLE `quran_cards`")
                db.execSQL("ALTER TABLE `quran_cards_new` RENAME TO `quran_cards`")
            }
        }

        val migratedDb = Room.databaseBuilder(context, QuranDatabase::class.java, dbName)
            .addMigrations(migration6to7)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val cards = migratedDb.quranCardDao().getAllCards().first()
                assertEquals(1, cards.size)
                assertEquals("سورة الفاتحة", cards[0].title)
                assertEquals(7, cards[0].scheduledHour)
                assertEquals(30, cards[0].scheduledMinute)
                assertEquals(0L, cards[0].durationMs)
            }
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}

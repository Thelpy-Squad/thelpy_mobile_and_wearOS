package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import pl.thelpy.core.common.weekStart
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.json
import pl.thelpy.core.data.sync.MomentStatsUploader
import pl.thelpy.core.data.sync.SyncRequester
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.Feelings
import pl.thelpy.core.model.MomentBucket
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.testing.fakes.FakeSettingsStore
import java.time.Instant
import java.time.LocalDate

/**
 * T-053: the two sources of P27 ("Co zobaczy terapeuta") are exactly what goes out — `observeBuckets` gives the rows
 * of `PUT /patient/moment-stats`, `buildSharePayload` what sharing sends — on the real Room repositories.
 */
class SessionPreviewSourcesTest : DataTest() {
    private val moments by lazy {
        LocalMomentRepository(db, db.momentDao(), db.momentBucketDao(), db.noteContentDao(), SyncRequester {}, clock)
    }
    private val notes by lazy {
        LocalNotesRepository(db, db.noteCycleDao(), db.noteContentDao(), sender, clock)
    }
    private val settings = FakeSettingsStore(AppSettings(consents = Consents(momentCounters = true)))
    private val uploader by lazy { MomentStatsUploader(api(), db.momentBucketDao(), settings, io) }
    private val sender = RecordingSharedNoteSender()
    private val sessionId = "9c4a1b2d-3e5f-4a6b-8c7d-e9f0a1b2c3d4"

    @Test
    fun previewBuckets_areTheRowsTheUploadSends() =
        runTest {
            respond = { json(204) }
            moments.record(MomentSource.WATCH, Instant.parse("2026-03-03T08:12:00Z"))
            moments.record(MomentSource.WATCH, Instant.parse("2026-03-03T08:40:00Z"))
            moments.record(MomentSource.MANUAL, Instant.parse("2026-03-03T13:32:00Z"))
            val deleted = moments.record(MomentSource.MANUAL, Instant.parse("2026-03-04T19:00:00Z"))
            moments.delete(deleted.id) // A zero row: sent so the server forgets it, hidden by P27.
            val week = weekStart(LocalDate.of(2026, 3, 3))

            val preview = moments.observeBuckets(week, week.plusDays(6)).first()
            uploader.upload().getOrThrow()

            val sent =
                Json
                    .parseToJsonElement(requests.single().bodyText)
                    .jsonObject
                    .getValue("buckets")
                    .jsonArray
                    .map { it.jsonObject.toBucket() }
            assertEquals(sent, preview)
            assertEquals(0, preview.last().count)
        }

    @Test
    fun previewNote_isWhatSharingSends() =
        runTest {
            val cycle = notes.ensureActiveCycle(sessionId)
            notes.saveSection("week", "Co się wydarzyło w tym tygodniu", "Dużo pracy")
            notes.saveSection("feelings", "Jakie uczucia były obecne", " ")
            notes.addItem(momentId = "m-1", feeling = null, label = "Wt 09:12 · Telefon od szefa")
            notes.addItem(momentId = null, feeling = Feelings.UNEASE, label = "Niepokój")

            val preview = notes.buildSharePayload(cycle.id)
            notes.share(cycle.id, sessionId).getOrThrow()

            assertEquals(sessionId to preview, sender.sent.single())
        }

    private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content

    private fun JsonObject.toBucket(): MomentBucket =
        MomentBucket(
            date = LocalDate.parse(string("date")),
            partOfDay = enumValueOf(string("partOfDay")),
            source = enumValueOf(string("source")),
            count = string("count").toInt(),
        )
}

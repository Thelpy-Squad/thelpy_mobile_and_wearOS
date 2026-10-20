package pl.thelpy.core.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.MediaType.Companion.toMediaType
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.testing.di.InMemoryDatabaseFactory
import pl.thelpy.core.testing.jvm.TestClock
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Base for repository tests: a fresh in-memory database (Robolectric), a [TestClock] and a [MockWebServer] behind the
 * generated Retrofit APIs with the production JSON configuration.
 */
@RunWith(RobolectricTestRunner::class)
abstract class DataTest {
    protected val clock = TestClock()
    protected val io = Dispatchers.IO
    protected lateinit var db: ThelpyDatabase
    protected val server = MockWebServer()
    protected val requests = CopyOnWriteArrayList<RecordedRequest>()
    private lateinit var retrofit: Retrofit

    /** Answers every request; defaults to `500`. */
    @Volatile
    protected var respond: (RecordedRequest) -> MockResponse = { problem(500, "INTERNAL_ERROR") }

    @Before
    fun setUpData() {
        db = InMemoryDatabaseFactory().create(ApplicationProvider.getApplicationContext())
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return respond(request)
                }
            }
        server.start()
        retrofit =
            Retrofit
                .Builder()
                .baseUrl(server.url("/api/v1/"))
                .addConverterFactory(NetworkJson.production.asConverterFactory("application/json".toMediaType()))
                .build()
    }

    @After
    fun tearDownData() {
        db.close()
        server.close()
    }

    protected inline fun <reified T : Any> api(): T = retrofitForTest().create(T::class.java)

    protected fun retrofitForTest(): Retrofit = retrofit

    protected val RecordedRequest.path: String get() = url.encodedPath

    protected val RecordedRequest.bodyText: String get() = body?.utf8() ?: ""
}

internal fun json(
    code: Int,
    body: String = "",
): MockResponse =
    MockResponse
        .Builder()
        .code(code)
        .addHeader("Content-Type", if (code in 200..299) "application/json" else "application/problem+json")
        .body(body)
        .build()

internal fun problem(
    status: Int,
    code: String,
): MockResponse = json(status, """{"type":"about:blank","title":"Error","status":$status,"code":"$code"}""")

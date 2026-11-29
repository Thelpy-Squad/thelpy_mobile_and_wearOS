package pl.thelpy.core.network.events

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.thelpy.core.common.AppError
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.network.NetworkJson
import pl.thelpy.core.network.di.BaseUrl
import pl.thelpy.core.network.di.NetworkFactory
import pl.thelpy.core.network.error.problemCodeOf
import pl.thelpy.core.network.error.problemToAppError
import pl.thelpy.core.network.generated.model.PatientEventPayload
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `GET /patient/events` (D-099): the backend's Server-Sent Events stream of change notifications. Read with the
 * authenticated OkHttp client (token refresh and `401 PATIENT_DELETED` handled by the authenticator); events carry
 * no patient content and nothing is sent but the request itself.
 */
@Singleton
public class PatientEventStream
    @Inject
    internal constructor(
        client: OkHttpClient,
        @BaseUrl private val origin: String,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        // The server pings every 25 s, so a silent minute means a dead connection.
        private val streamClient: OkHttpClient =
            client
                .newBuilder()
                .readTimeout(
                    READ_TIMEOUT_S,
                    TimeUnit.SECONDS,
                ).build()

        /**
         * Opens the stream and emits each event until the server closes it, then completes. Events this client cannot
         * read are skipped; an unknown type arrives with `type = unknown_default_open_api`. Fails with
         * [AppError.Network] for I/O errors and the mapped [AppError] for an HTTP error (`404`: the server has no
         * stream). Cancelling the collector closes the connection.
         */
        public fun events(): Flow<PatientEventPayload> =
            callbackFlow {
                val call = streamClient.newCall(request())
                launch(ioDispatcher) {
                    val failure =
                        try {
                            read(call) { trySendBlocking(it) }
                            null
                        } catch (e: IOException) {
                            if (call.isCanceled()) null else AppError.Network(e)
                        } catch (e: AppError) {
                            e
                        }
                    close(failure)
                }
                awaitClose { call.cancel() }
            }

        private fun request(): Request =
            Request
                .Builder()
                .url(NetworkFactory.apiBaseUrl(origin) + PATH)
                .header("Accept", "text/event-stream")
                .build()

        private fun read(
            call: okhttp3.Call,
            emit: (PatientEventPayload) -> Unit,
        ) {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw problemToAppError(response.code, problemCodeOf(response.body.string()))
                }
                val parser = SseParser { _, data -> decodeOrNull(data)?.let(emit) }
                val source = response.body.source()
                // Blocks until the server sends a line or closes the stream (`null`).
                generateSequence { source.readUtf8Line() }.forEach(parser::line)
            }
        }

        private fun decodeOrNull(data: String): PatientEventPayload? =
            try {
                NetworkJson.production.decodeFromString(PatientEventPayload.serializer(), data)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }

        private companion object {
            const val PATH = "patient/events"
            const val READ_TIMEOUT_S = 60L
        }
    }

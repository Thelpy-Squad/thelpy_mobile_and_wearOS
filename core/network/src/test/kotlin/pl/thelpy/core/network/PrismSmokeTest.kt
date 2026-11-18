package pl.thelpy.core.network

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import pl.thelpy.core.network.auth.AuthEvents
import pl.thelpy.core.network.auth.AuthInterceptor
import pl.thelpy.core.network.auth.AuthTokens
import pl.thelpy.core.network.auth.TokenAuthenticator
import pl.thelpy.core.network.di.NetworkFactory
import pl.thelpy.core.network.error.bodyOrThrow
import pl.thelpy.core.network.generated.api.AuthApi
import pl.thelpy.core.network.generated.api.ConfigApi
import pl.thelpy.core.network.generated.api.TasksApi
import pl.thelpy.core.network.generated.model.LinkDeviceRequest

/**
 * T-040 smoke test against Prism serving the contract examples (`scripts/mock-server.sh --smoke`). Runs only when
 * the Gradle property `thelpy.prismUrl` (origin, e.g. `http://127.0.0.1:4010/`) is set; skipped in the normal gate.
 * Uses the production HTTP stack and JSON, so it proves the contract examples decode with the generated DTOs.
 */
class PrismSmokeTest {
    private val origin: String = System.getProperty(PRISM_URL_PROPERTY).orEmpty()

    @Test
    fun linkConfigAndTasksDecode() =
        runTest {
            assumeTrue("Prism not configured (-P$PRISM_URL_PROPERTY)", origin.isNotBlank())
            val store = FakeAuthTokenStore(initial = null)
            val authless = NetworkFactory.authlessClient(AuthInterceptor(store), emptyList())
            val refreshApi =
                NetworkFactory.retrofit(origin, NetworkFactory.refreshClient(authless)).create(AuthApi::class.java)
            val client =
                NetworkFactory.authenticatedClient(
                    authless,
                    TokenAuthenticator(store, refreshApi, AuthEvents()),
                )
            val retrofit = NetworkFactory.retrofit(origin, client)

            val link =
                retrofit
                    .create(
                        AuthApi::class.java,
                    ).linkPatient(LinkDeviceRequest(code = "K7M4QX"))
                    .bodyOrThrow()
            assertEquals("P-27", link.alias)
            store.update(AuthTokens(accessToken = link.accessToken, refreshToken = link.refreshToken))

            val config = retrofit.create(ConfigApi::class.java).getPatientConfig().bodyOrThrow()
            assertEquals("P-27", config.alias)
            assertEquals("Marta Wiśniewska", config.therapistDisplayName)
            assertEquals(true, config.widgetWellbeingRating)

            val tasks =
                retrofit
                    .create(TasksApi::class.java)
                    .getPatientTasks()
                    .bodyOrThrow()
                    .tasks
            assertTrue(tasks.isNotEmpty())
        }

    private companion object {
        const val PRISM_URL_PROPERTY = "thelpy.prismUrl"
    }
}

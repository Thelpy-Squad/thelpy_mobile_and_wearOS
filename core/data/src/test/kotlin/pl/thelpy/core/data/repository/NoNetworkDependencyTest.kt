package pl.thelpy.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.data.sync.OutboxUploader
import java.lang.reflect.Modifier

/**
 * SPEC §7.1 / PLAN T-026: private data has no remote code path. The repositories of ratings, notes (except the
 * explicit share), moments (except the bucket outbox, which is a separate uploader) and sensor data must not receive
 * anything that can talk to the server.
 */
class NoNetworkDependencyTest {
    private val networkPackages = listOf("pl.thelpy.core.network", "retrofit2", "okhttp3", "java.net", "javax.net")

    /** Our own types that can reach the server. */
    private val networkCapable: List<Class<*>> =
        listOf(
            OutboxUploader::class.java,
            SharedNoteSender::class.java,
            SessionRepository::class.java,
            ConfigRepository::class.java,
            TaskRepository::class.java,
            HelplineRepository::class.java,
        )

    private fun dependenciesOf(type: Class<*>): List<Class<*>> =
        type.declaredConstructors.flatMap { it.parameterTypes.toList() } +
            type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.map { it.type }

    private fun Class<*>.isNetwork(): Boolean =
        networkPackages.any { name.startsWith("$it.") } || networkCapable.any { it.isAssignableFrom(this) }

    private fun assertLocal(
        type: Class<*>,
        allowed: Set<Class<*>> = emptySet(),
    ) {
        val offending = dependenciesOf(type).filter { it.isNetwork() && it !in allowed }.map { it.name }.distinct()
        assertEquals("${type.simpleName} must not depend on network types", emptyList<String>(), offending)
    }

    @Test
    fun ratingRepositoryIsLocalOnly() {
        assertLocal(LocalRatingRepository::class.java)
    }

    @Test
    fun momentRepositoryIsLocalOnly() {
        // Buckets are uploaded by MomentStatsUploader, never by the repository itself.
        assertLocal(LocalMomentRepository::class.java)
    }

    @Test
    fun sensorRepositoryIsLocalOnly() {
        assertLocal(LocalSensorRepository::class.java)
    }

    @Test
    fun notesRepositoryReachesTheServerOnlyThroughTheShareSender() {
        assertLocal(LocalNotesRepository::class.java, allowed = setOf(SharedNoteSender::class.java))
        assertTrue(dependenciesOf(LocalNotesRepository::class.java).contains(SharedNoteSender::class.java))
    }

    @Test
    fun theCheckDetectsNetworkDependencies() {
        // Guard against a check that can never fail.
        val offending = dependenciesOf(OfflineFirstTaskRepository::class.java).filter { it.isNetwork() }
        assertTrue(offending.any { it.name.startsWith("pl.thelpy.core.network.") })
    }
}

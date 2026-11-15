package pl.thelpy.core.network

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.network.generated.model.TaskDefinition
import pl.thelpy.core.network.generated.model.TaskKind
import java.time.LocalDate
import java.util.UUID

class NetworkJsonTest {
    private val task =
        """
        {"id":"5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e02","title":"t","description":"d","kind":"ONCE",
         "daysOfWeek":null,"dueDate":"2026-03-05","reminderTime":null,"active":true}
        """.trimIndent()

    @Test
    fun decodesContextualTypes() {
        val decoded = NetworkJson.production.decodeFromString(TaskDefinition.serializer(), task)

        assertEquals(UUID.fromString("5d6e7f80-1a2b-4c3d-8e4f-5a6b7c8d9e02"), decoded.id)
        assertEquals(LocalDate.of(2026, 3, 5), decoded.dueDate)
        assertEquals(TaskKind.ONCE, decoded.kind)
        assertNull(decoded.daysOfWeek)
    }

    @Test
    fun productionToleratesNewFieldsAndEnumValues() {
        val newer =
            task
                .replace(
                    "\"ONCE\"",
                    "\"MONTHLY\"",
                ).replace("\"active\":true", "\"active\":true,\"color\":\"x\"")

        val decoded = NetworkJson.production.decodeFromString(TaskDefinition.serializer(), newer)

        assertEquals(TaskKind.unknown_default_open_api, decoded.kind)
    }

    @Test(expected = SerializationException::class)
    fun strictRejectsUnknownKeys() {
        NetworkJson.strict.decodeFromString(
            TaskDefinition.serializer(),
            task.replace("\"active\":true", "\"active\":true,\"x\":1"),
        )
    }
}

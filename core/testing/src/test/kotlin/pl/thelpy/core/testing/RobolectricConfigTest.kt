package pl.thelpy.core.testing

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.config.ConfigurationRegistry

/** The shared `robolectric.properties` (src/main/resources) is picked up. */
@RunWith(AndroidJUnit4::class)
class RobolectricConfigTest {
    @Test
    fun usesHighestSdkAndNativeGraphics() {
        assertEquals(36, Build.VERSION.SDK_INT)
        assertEquals(GraphicsMode.Mode.NATIVE, ConfigurationRegistry.get(GraphicsMode.Mode::class.java))
    }
}

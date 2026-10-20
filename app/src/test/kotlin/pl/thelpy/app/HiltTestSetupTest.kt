package pl.thelpy.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import javax.inject.Inject

/**
 * Template for app-level Robolectric tests with Hilt (T-008): `@HiltAndroidTest`, `HiltTestApplication`, `HiltAndroidRule`.
 * Bindings that cannot run on the JVM are swapped with `@TestInstallIn` modules from `:core:testing`.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
class HiltTestSetupTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    @ApplicationContext
    lateinit var context: Context

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun injectsFromTheTestComponent() {
        assertTrue(context.applicationContext is HiltTestApplication)
    }
}

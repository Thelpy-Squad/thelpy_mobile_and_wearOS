package pl.thelpy.app.demo

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Sample data of the demo build (D-103): a few weeks of ratings, moments and a note, so the recording does not show
 * empty screens. Bound only in the demo build (`src/demo`, mockRelease with `-Pthelpy.demo=true`); every other build
 * has none.
 */
internal interface DemoData {
    /** Fills the local data once per install; later calls do nothing. Never throws. */
    suspend fun seedOnce()
}

@Module
@InstallIn(SingletonComponent::class)
internal interface DemoDataModule {
    @BindsOptionalOf
    fun demoData(): DemoData
}

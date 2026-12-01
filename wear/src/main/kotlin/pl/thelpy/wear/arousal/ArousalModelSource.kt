package pl.thelpy.wear.arousal

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Arousal field test (debug builds only): the text of the model file. Throws IOException when it cannot be read. */
internal fun interface ArousalModelSource {
    fun read(): String
}

/** The model shipped in the debug assets, [ASSET]. */
internal class AssetArousalModelSource
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : ArousalModelSource {
        override fun read(): String =
            context.assets
                .open(ASSET)
                .bufferedReader()
                .use { it.readText() }

        companion object {
            const val ASSET: String = "arousal/app_field.json"
        }
    }

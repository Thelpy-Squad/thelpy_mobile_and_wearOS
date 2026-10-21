package pl.thelpy.app.debug.export

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.data.repository.LocalDataEraser
import javax.inject.Inject

/**
 * "Usuń wszystkie moje dane" also removes the CSV of sensor windows that the last debug export left in the app cache
 * (T-075 privacy audit: delete-all erases everything stored on the phone). Debug builds only, like the export.
 */
internal class DebugExportEraser
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : LocalDataEraser {
        override suspend fun erase() {
            withContext(ioDispatcher) { DebugExportFileProvider.exportDirectory(context).deleteRecursively() }
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal interface DebugExportModule {
    @Binds
    @IntoSet
    fun exportEraser(impl: DebugExportEraser): LocalDataEraser
}

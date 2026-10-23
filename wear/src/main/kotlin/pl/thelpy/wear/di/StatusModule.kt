package pl.thelpy.wear.di

import dagger.Binds
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pl.thelpy.wear.link.PhonePresence
import pl.thelpy.wear.link.SenderPhonePresence
import pl.thelpy.wear.service.DefaultDeleteWatchData
import pl.thelpy.wear.service.DeleteWatchData
import pl.thelpy.wear.ui.DebugTools

/**
 * Status screen bindings (W-011). [DebugTools] is optional: only debug builds bind it (src/debug `DebugToolsModule`),
 * so release builds carry no debug panel.
 */
@Module
@InstallIn(SingletonComponent::class)
internal interface StatusModule {
    @Binds
    fun phonePresence(presence: SenderPhonePresence): PhonePresence

    /** "Usuń dane z zegarka" (W-012). */
    @Binds
    fun deleteWatchData(delete: DefaultDeleteWatchData): DeleteWatchData

    @BindsOptionalOf
    fun debugTools(): DebugTools
}

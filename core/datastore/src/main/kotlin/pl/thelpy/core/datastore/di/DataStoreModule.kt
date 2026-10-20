package pl.thelpy.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.datastore.DataStoreDatabaseKeyStore
import pl.thelpy.core.datastore.DataStoreLocalStoreCleaner
import pl.thelpy.core.datastore.DataStoreSessionStore
import pl.thelpy.core.datastore.DataStoreSettingsStore
import pl.thelpy.core.datastore.DatabaseKeyDataStore
import pl.thelpy.core.datastore.DatabaseKeyStore
import pl.thelpy.core.datastore.LocalStoreCleaner
import pl.thelpy.core.datastore.SessionDataStore
import pl.thelpy.core.datastore.SessionDocument
import pl.thelpy.core.datastore.SessionStore
import pl.thelpy.core.datastore.SettingsDataStore
import pl.thelpy.core.datastore.SettingsDocument
import pl.thelpy.core.datastore.SettingsStore
import pl.thelpy.core.datastore.createDatabaseKeyDataStore
import pl.thelpy.core.datastore.createSessionDataStore
import pl.thelpy.core.datastore.createSettingsDataStore
import pl.thelpy.core.datastore.crypto.CryptoProvider
import java.io.File
import javax.inject.Singleton

/** Stores and their encrypted DataStores. Needs `@IoDispatcher CoroutineDispatcher` (bound in `:app`). */
@Module
@InstallIn(SingletonComponent::class)
internal object DataStoreModule {
    @Provides
    @Singleton
    @SessionDataStore
    fun sessionDataStore(
        @ApplicationContext context: Context,
        crypto: CryptoProvider,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<SessionDocument> =
        createSessionDataStore(crypto, CoroutineScope(ioDispatcher + SupervisorJob())) {
            context.dataStoreFile(SESSION_FILE)
        }

    @Provides
    @Singleton
    @SettingsDataStore
    fun settingsDataStore(
        @ApplicationContext context: Context,
        crypto: CryptoProvider,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<SettingsDocument> =
        createSettingsDataStore(crypto, CoroutineScope(ioDispatcher + SupervisorJob())) {
            context.dataStoreFile(SETTINGS_FILE)
        }

    /** Wrapped SQLCipher key (T-070); plain bytes on disk are the Keystore-encrypted blob. */
    @Provides
    @Singleton
    @DatabaseKeyDataStore
    fun databaseKeyDataStore(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<ByteArray> =
        createDatabaseKeyDataStore(CoroutineScope(ioDispatcher + SupervisorJob())) {
            context.dataStoreFile(DATABASE_KEY_FILE)
        }

    private const val SESSION_FILE = "thelpy_session.json.enc"
    private const val SETTINGS_FILE = "thelpy_settings.json.enc"
    private const val DATABASE_KEY_FILE = "thelpy_database_key.enc"
}

/** Same location as `androidx.datastore.dataStoreFile`: `files/datastore/<name>`. */
private fun Context.dataStoreFile(name: String): File = File(applicationContext.filesDir, "datastore/$name")

@Module
@InstallIn(SingletonComponent::class)
internal interface StoreBindingsModule {
    @Binds
    fun sessionStore(impl: DataStoreSessionStore): SessionStore

    @Binds
    fun settingsStore(impl: DataStoreSettingsStore): SettingsStore

    @Binds
    fun localStoreCleaner(impl: DataStoreLocalStoreCleaner): LocalStoreCleaner

    @Binds
    fun databaseKeyStore(impl: DataStoreDatabaseKeyStore): DatabaseKeyStore
}

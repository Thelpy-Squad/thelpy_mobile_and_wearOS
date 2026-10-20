package pl.thelpy.core.testing.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import pl.thelpy.core.database.DatabaseFactory
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.di.DatabaseFactoryModule

/**
 * In-memory, unencrypted [ThelpyDatabase] for Robolectric tests (no SQLCipher native libraries on the JVM).
 * Main-thread queries are allowed so tests may call blocking APIs directly.
 */
public class InMemoryDatabaseFactory : DatabaseFactory {
    override fun create(context: Context): ThelpyDatabase =
        Room
            .inMemoryDatabaseBuilder(context.applicationContext, ThelpyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
}

/** Hilt tests on the JVM: the file (later SQLCipher) database is replaced by [InMemoryDatabaseFactory] (T-025). */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseFactoryModule::class])
public object TestDatabaseModule {
    @Provides
    public fun databaseFactory(): DatabaseFactory = InMemoryDatabaseFactory()
}

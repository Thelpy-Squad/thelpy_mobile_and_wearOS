# `:core:database`

Room database `thelpy.db` (SPEC §7.3), encrypted with SQLCipher (`net.zetetic:sqlcipher-android`, T-070, SPEC §12).
Everything in it is private and never leaves the phone.

## Encryption key

| Step | Where |
| --- | --- |
| 32 random bytes (`SecureRandom`), created on the first database access | `DatabaseKeyStore` (`:core:datastore`) |
| Wrapped with AES-256-GCM by a non-exportable Android Keystore key, stored as `files/datastore/thelpy_database_key.enc` | `KeystoreCryptoProvider`, `DataStoreDatabaseKeyStore` |
| Exposed to this module as a blocking `DatabaseKeyProvider` | `StoredDatabaseKeyProvider` (`:core:data`) |
| Resolved lazily when Room opens its first connection (a query thread, never while Hilt builds the database) | `KeyedOpenHelperFactory` |
| Passed to SQLCipher as a raw key `x'<64 hex>'` (no PBKDF2: the key is already random) | `SqlCipherDatabaseFactory` |

If no key can be read (first run, or the Keystore key is gone, e.g. after a restore on another device), the old
database file is deleted and a new key is created: a file without its key cannot be opened anyway.

## Existing dev installs

Builds before T-070 wrote a plaintext `thelpy.db`. On the first start of an encrypted build there is no key yet, so
that file is deleted automatically: ratings, notes, moments and sensor data are lost, while the session and settings
(DataStore) stay.
If a dev device still shows database errors after updating (e.g. a manually copied database), reinstall the app:
`adb uninstall pl.thelpy.app.mock` / `pl.thelpy.app`.

## Tests

SQLCipher has no native library on the JVM. Robolectric tests use `InMemoryDatabaseFactory` (`:core:testing`),
installed for Hilt tests by `TestDatabaseModule` (`@TestInstallIn` replacing `DatabaseFactoryModule`).
`KeyedOpenHelperFactoryTest` covers the key flow with the framework SQLite factory as the delegate,
`DatabaseKeyStoreTest` (`:core:datastore`) the wrapping with `FakeCryptoProvider`.

The packaged native library is checked on the built APK:

```bash
./gradlew :app:checkRemoteReleaseSqlCipherLibs -Pthelpy.baseUrl=https://api.example.invalid/
./gradlew :app:checkMockDebugSqlCipherLibs
```

Opening a real encrypted database needs a device (on-device check, `needs-human`).

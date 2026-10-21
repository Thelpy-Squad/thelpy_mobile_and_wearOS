# R8 keep rules for the release build (SPEC §2.2, §12), R8 full mode.
# Libraries ship their own consumer rules, and T-083 checked each against the merged configuration and mapping:
# - Hilt/Dagger: entry points; @LazyClassKey ViewModel keys are adapted by -identifiernamestring (dagger r8.pro) and
#   the generated per-module META-INF/proguard rules reach the app.
# - Room (_Impl loaded by name), WorkManager (worker names persisted): names kept by room-runtime / work-runtime rules.
# - kotlinx.serialization (DTOs, watch messages, type-safe navigation routes): Companion + serializer() kept.
# - Retrofit 3 (full-mode interface, return type and Continuation rules), OkHttp, SQLCipher (net.zetetic.** kept for
#   JNI), play-services-wearable, DataStore.
# So no app-specific keep rule is needed. `:app:checkRemoteReleaseCheckR8Output` (in `:app:checkReleaseBuild`) fails
# the gate if a runtime-looked-up name is renamed, a serializer lookup is lost or debug code ships.
# Add app-specific rules here with a comment naming the task that needed them.

# T-072 release logging off (SPEC §12): our code never calls android.util.Log (detekt) and plants no Timber tree in
# release; these rules also drop log calls (and the computation of their messages) left in libraries and in our code.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int) return false;
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static int println(...);
}
-assumenosideeffects class timber.log.Timber {
    public static void v(...);
    public static void d(...);
    public static void i(...);
    public static void w(...);
    public static void e(...);
    public static void wtf(...);
    public static void log(...);
}
-assumenosideeffects class timber.log.Timber$Forest {
    public void v(...);
    public void d(...);
    public void i(...);
    public void w(...);
    public void e(...);
    public void wtf(...);
    public void log(...);
}

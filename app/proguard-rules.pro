# R8 keep rules for the release build (SPEC §2.2, §12).
# Libraries ship their own consumer rules (Hilt, Room, WorkManager, kotlinx.serialization incl. type-safe navigation
# routes, Retrofit incl. suspend functions, OkHttp, SQLCipher); T-072 found no app-specific keep rule to add.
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

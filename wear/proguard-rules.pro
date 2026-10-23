# R8 keep rules of the watch's release build (W-012), R8 full mode.
# Libraries ship their own consumer rules, and W-012 checked them against the mapping (`:wear:checkSimReleaseR8Output`):
# - kotlinx.serialization: the @Serializable wire types of :core:model (SensorBatch, MomentMarkEvent, SensorBatchAck, ...)
#   keep Companion + serializer() through the library's rules; the R8 output check fails the gate if one is lost.
# - Hilt/Dagger: generated components, entry points and `Hilt_*` bases are referenced directly; @AndroidEntryPoint
#   classes are manifest components.
# - Room: room-runtime keeps the `OutboxDatabase_Impl` name it loads reflectively.
# - Manifest entry points (MainActivity, WearApplication, AckListenerService (WearableListenerService),
#   MarkMomentTileService (TileService), MarkMomentActivity, SensingService, BootReceiver): kept by AAPT2's generated
#   rules; their names are asserted by the R8 output check.
# - play-services-wearable, DataStore, Wear Compose, Tiles/ProtoLayout: their own consumer rules.
# The Samsung Health Sensor SDK (samsung flavor) has its own file: proguard-samsung.pro.
# Add rules here with a comment naming the task that needed them.

# W-012: no sensor values in release logs (M9 brief §7). Our code calls no logger at all (detekt `ForbiddenImport` /
# `ForbiddenMethodCall` + `NoLoggingInReleaseSourcesTest`); these rules also drop log calls left in libraries, and the
# computation of their messages, from the release dex.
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

# Samsung Health Sensor SDK 1.4.1 (samsung flavor, W-010/W-012). The .aar's consumer rules keep its public API
# (HealthTrackingService, HealthTracker, DataPoint, ValueKey, ...), but not its Binder/AIDL proxies and parcelables,
# which talk to the Health Sensor Service on the watch by class and method name. The whole SDK is ~60 KB and cannot be
# run on a device here, so it is kept as is instead of guessing a narrower set.
-keep class com.samsung.android.service.health.tracking.** { *; }

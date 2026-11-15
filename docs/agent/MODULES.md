# Modules

Hand-written (T-003). Source: SPEC §2.1 (modules, packages) and CLAUDE.md "Architecture" (allowed dependencies).
`checkModuleBoundaries` (T-006; rules in `build-logic/.../boundaries/ModuleBoundaries.kt`, keep in sync with
this file) enforces the dependency rules on production configurations
(`api`, `implementation`, `compileOnly`, `runtimeOnly` and variant/flavor forms). Test configurations may use
`:core:testing*`.

| Gradle path | Type | Package | Convention plugins | May depend on (production) |
| --- | --- | --- | --- | --- |
| `:app` | Android app (flavors `mock`/`remote`) | `pl.thelpy.app` | `thelpy.android.application`, `.hilt`, `.test` | `:feature:*`, `:core:designsystem`, `:core:data`, `:core:model`, `:core:common`, `:core:notifications`, `:core:sensors`, `:core:network` (last three: DI wiring, mock flavor, debug menu only) |
| `:feature:onboarding` | Android lib | `pl.thelpy.feature.onboarding` | `thelpy.android.feature` | `:core:data`, `:core:designsystem`, `:core:model`, `:core:common` |
| `:feature:today` | Android lib | `pl.thelpy.feature.today` | `thelpy.android.feature` | same as above |
| `:feature:rating` | Android lib | `pl.thelpy.feature.rating` | `thelpy.android.feature` | same as above |
| `:feature:moments` | Android lib | `pl.thelpy.feature.moments` | `thelpy.android.feature` | same as above |
| `:feature:tasks` | Android lib | `pl.thelpy.feature.tasks` | `thelpy.android.feature` | same as above |
| `:feature:notes` | Android lib | `pl.thelpy.feature.notes` | `thelpy.android.feature` | same as above |
| `:feature:help` | Android lib | `pl.thelpy.feature.help` | `thelpy.android.feature` | same as above |
| `:feature:settings` | Android lib | `pl.thelpy.feature.settings` | `thelpy.android.feature` | same as above |
| `:feature:calendar` | Android lib | `pl.thelpy.feature.calendar` | `thelpy.android.feature` | same as above |
| `:core:data` | Android lib | `pl.thelpy.core.data` | `thelpy.android.library`, `.hilt`, `.test` | `:core:network`, `:core:database`, `:core:datastore`, `:core:sensors`, `:core:sensing`, `:core:notifications`, `:core:model`, `:core:common` |
| `:core:notifications` | Android lib | `pl.thelpy.core.notifications` | `thelpy.android.library`, `.hilt` | `:core:model`, `:core:common`, `:core:designsystem` |
| `:core:sensors` | Android lib | `pl.thelpy.core.sensors` | `thelpy.android.library`, `.hilt` | `:core:model`, `:core:common` (+ `play-services-wearable`, the only allowed Play Services artifact) |
| `:core:network` | Android lib | `pl.thelpy.core.network` | `thelpy.android.library`, `.hilt`, `kotlin.plugin.serialization` | `:core:model`, `:core:common` |
| `:core:database` | Android lib | `pl.thelpy.core.database` | `thelpy.android.library`, `.hilt`, `.room` | `:core:model`, `:core:common` |
| `:core:datastore` | Android lib | `pl.thelpy.core.datastore` | `thelpy.android.library`, `.hilt` | `:core:model`, `:core:common` |
| `:core:designsystem` | Android lib | `pl.thelpy.core.designsystem` | `thelpy.android.library.compose`, `.test` | nothing project-internal |
| `:core:sensing` | JVM | `pl.thelpy.core.sensing` | `thelpy.jvm.library` | `:core:model`, `:core:common` |
| `:core:common` | JVM | `pl.thelpy.core.common` | `thelpy.jvm.library` | `:core:model` |
| `:core:model` | JVM | `pl.thelpy.core.model` | `thelpy.jvm.library` | nothing |
| `:core:testing-jvm` | JVM (test helpers) | `pl.thelpy.core.testing.jvm` | `thelpy.jvm.library` | `:core:model`, `:core:common` |
| `:core:testing` | Android lib (test helpers) | `pl.thelpy.core.testing` | `thelpy.android.library` | anything; re-exports `:core:testing-jvm` (`api`) |
| `:wear` | Wear OS app (flavors `sim`/`samsung`, M9) | `pl.thelpy.wear` | `thelpy.wear.application` (Wear Compose, Hilt, serialization, tests with `:core:testing-jvm`) | `:core:model`, `:core:common`. Nothing may depend on `:wear` (or `:app`), not even `:core:testing`. |

```
:app ─────────────► :feature:* , :core:designsystem, :core:data, :core:model, :core:common,
                     :core:notifications, :core:sensors, :core:network
:feature:*  ──────► :core:data, :core:designsystem, :core:model, :core:common   (NOTHING else, never another feature)
:core:data  ──────► :core:network, :core:database, :core:datastore, :core:sensors, :core:sensing,
                     :core:notifications, :core:model, :core:common
:core:notifications ► :core:model, :core:common, :core:designsystem
:core:sensors ────► :core:model, :core:common
:core:network, :core:database, :core:datastore ► :core:model, :core:common
:core:sensing (JVM) ► :core:model, :core:common
:core:common (JVM) ► :core:model
:core:model (JVM) ► nothing
:core:testing-jvm (JVM, test helpers) ► :core:model, :core:common
:core:testing (Android, test helpers) ► anything; re-exports :core:testing-jvm
:wear (Wear OS app) ► :core:model, :core:common   (nothing depends on :wear or :app)
```

Upward calls go through interfaces declared in the lower module, implemented in `:core:data`, bound in `:app`
(e.g. `TaskDoneHandler` in `:core:notifications`, `SensorBatchSink` in `:core:sensors`).
Feature dependencies are added by the `thelpy.android.feature` convention plugin; feature `build.gradle.kts`
files must not add project dependencies.

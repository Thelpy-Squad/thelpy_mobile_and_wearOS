# Navigation (T-030)

How screens are wired. Read this before adding or replacing a screen so parallel screen tasks do not collide.
Map and screen list: SPEC §5.1–§5.2.

## Structure

```
ThelpyNavHost (:app, pl.thelpy.app.navigation)
├─ OnboardingGraph  P01–P05  onboardingGraph()   :feature:onboarding   start when no session
├─ OnboardingSetupGraph P06–P09 (same call)     :feature:onboarding   start when linked, onboarding not completed
├─ MainGraph (:app)                                                   start when linked and onboarding completed
│   ├─ TodayRoute             todayGraph()        :feature:today      start of MainGraph, tab "Dziś"
│   ├─ RatingGraph + P14      ratingGraph()       :feature:rating
│   ├─ CalendarRoute          calendarGraph()     :feature:calendar   from Dziś and P14 (D-097)
│   ├─ Moments P16–P19        momentsGraph()      :feature:moments
│   ├─ TherapyRoute, P22      tasksGraph()        :feature:tasks      tab "Terapia"
│   ├─ NotesRoute, P26, P27   notesGraph()        :feature:notes      tab "Notes"
│   ├─ Profile P29–P31        settingsGraph()     :feature:settings
│   └─ WatchPairingRoute (P06) watchPairingScreen() :feature:onboarding  from P29, outside the onboarding (D-083)
└─ HelpRoute                  helpGraph()         :feature:help       root level: reachable with and without session
```

- Routes are `@Serializable` objects/classes, `public`, in `pl.thelpy.feature.<x>.navigation`. Arguments are route
  properties (read them with `entry.toRoute<XxxRoute>()` or `SavedStateHandle.toRoute<XxxRoute>()` in the ViewModel).
- Features never import other features. Each `xxxGraph()` takes the `NavController` (navigation inside the feature)
  and callbacks for every exit that leaves the feature; `:app` (`ThelpyNavHost.kt`) wires the callbacks.
- Every screen draws its own `ThelpyTopBar`. Help and Profile come in as `onOpenHelp` / `onOpenProfile` (P28 itself
  hides both; onboarding screens show none).
- Root decision: `ThelpyAppViewModel` (`:app`) maps `SessionRepository.state` → `AppSession`,
  `SettingsRepository.settings.onboardingCompleted` → `onboardingCompleted` and `ConfigRepository.widgets` → tabs; it
  also calls `ConfigRepository.refresh()` each time the phone becomes linked. The start destination (`AppStart`:
  `ONBOARDING` / `SETUP` / `MAIN`) is decided once, when session and settings have been read (`AppUiState.Loading`
  paints the splash background until then). Afterwards:
  - onboarding finishes itself on P09 (stores `onboardingCompleted`, T-043) through `onFinished` → `navigateToMain()`
    (clears the back stack);
  - `SignedOut` (sign-out, delete-all) or `Expired` while anything of `MainGraph` or `OnboardingSetupGraph` is on the
    back stack → back stack cleared, `OnboardingGraph` (or `LinkRoute(sessionExpired = true)` for `Expired`). Screens
    never navigate after delete-all; the session change does it.
  - `Expired` also replaces the back stack with `LinkRoute(sessionExpired = true)` when P03 is not on it yet (an
    activity started after the expiry). That P03 shows the expiry banner and has no back arrow (T-045).

## Routes

| Screen | Route | Owner module (task) | Notes |
| --- | --- | --- | --- |
| P01 | `WelcomeRoute` | onboarding (T-031) | start of `OnboardingGraph` |
| P02 | `BeforeYouStartRoute` | onboarding (T-031) | "Zobacz numery pomocy" → `onOpenHelp` |
| P03 | `LinkRoute(sessionExpired = false)` | onboarding (T-031, T-045) | after linking navigate to `LinkedRoute` |
| P04 | `QrScanRoute` | onboarding (T-031, T-080) | |
| P05 | `LinkedRoute` | onboarding (T-031) | "Dalej" → `OnboardingSetupGraph` (P06) |
| P06–P09 | `WatchRoute`, `ConsentsRoute`, `AppLockRoute`, `LearningRoute` | onboarding (T-043) | in `OnboardingSetupGraph` (start `WatchRoute`); P07 → `onOpenDataSent`; P09 stores `onboardingCompleted` → `onFinished` |
| P10 (+P20, P32) | `TodayRoute` | today (T-032) | tab; P20 snackbar and P32 banner are states, not routes |
| P11 | `RatingFeelingsRoute` | rating (T-033) | start of `RatingGraph`; deep link `thelpy://rating` |
| P12 | `RatingFaceRoute` | rating (T-033) | |
| P13 | `RatingSavedRoute` | rating (T-033) | "Wróć do Dziś" → `onFinished` (pops to `TodayRoute`) |
| P14 | `RatingHistoryRoute` | rating (T-044) | outside `RatingGraph` |
| P16 | `MomentDescribeRoute(momentId)` | moments (T-035b) | deep link `thelpy://moment/{momentId}`; may become a `dialog<…>`/sheet destination |
| P17 | — (sub-tab "Momenty" of `NotesRoute`) | moments (T-035b, T-050) | public `MomentsTabContent` passed into `notesGraph(momentsContent = …)` by `:app`; Dziś "Zobacz momenty" → `navigateToNotesTab(NotesTab.MOMENTS)` (`showNotesTab` sets the sub-tab in the entry's `SavedStateHandle`) |
| P18 | `MomentDetailRoute(momentId)` | moments (T-064) | |
| P19 | `MomentSettingsRoute` | moments (T-064) | |
| P21 | `TherapyRoute` | tasks (T-041) | tab; "Co zobaczy terapeuta" → `onOpenSessionPreview` |
| P22 | `TaskRoute(taskId)` | tasks (T-041) | deep link `thelpy://task/{taskId}` |
| P24 (+P25) | `NotesRoute` | notes (T-050, T-052) | tab with sub-tabs Notatka / Momenty / Archiwum (`NotesTab`, from widgets); P25 is a sheet shown by the screen, not a route; archive rows → `ArchivedCycleRoute` |
| P26 | `ArchiveRoute`, `ArchivedCycleRoute(cycleId)` | notes (T-053) | |
| P27 | `SessionPreviewRoute` | notes (T-053) | also from P21 |
| P28 | `HelpRoute` | help (T-034) | root level; deep link `thelpy://help`; back only |
| P29 | `ProfileRoute` | settings (T-073) | profile icon of every top bar; "Ustawienia momentów" → `onOpenMomentSettings` (P19); "Połącz zegarek (ponownie)" → `onPairWatch` (`WatchPairingRoute`, D-083) |
| P06 from P29 | `WatchPairingRoute` | onboarding (D-083) | in `MainGraph`; P06 with a back arrow, "Gotowe" when connected, no skip; back/"Gotowe" pop to P29; P07–P09 and `onboardingCompleted` untouched |
| P30 | `DataSentRoute` | settings (T-073) | also from P07; P29–P31 show Help but no Profile icon |
| P31 | `DeleteDataRoute` | settings (T-073) | full-screen step (not a window dialog); success → session `SignedOut` → onboarding |
| Kalendarz | `CalendarRoute` | calendar (D-097) | Dziś calendar card `onOpenCalendar` and P14 "Zobacz kalendarz" (`ratingGraph(onOpenCalendar)`); "Oceń dzień" → `onRateToday` (`RatingGraph`); back pops |
| P15, P23 | — | notifications (T-042, T-063) | system notifications; they open deep links |

`:app` routes: `MainGraph`. Tabs: `TopLevelTab` (`TODAY` → `TodayRoute`, `NOTES` → `NotesRoute`, `THERAPY` →
`TherapyRoute`).

## Bottom bar

`topLevelTabsFor(widgets)`: Dziś always; Notes if `NOTES` or `MOMENTS`; Terapia if `HOMEWORK`; any other type
(reserved INSIGHT/EXERCISES/QUESTIONNAIRES, UNKNOWN) adds nothing. The bar (`AppScaffold`) is shown only on a tab root
and only with ≥ 2 tabs, so the `single-widget` scenario has no bar. It takes the navigation-bar inset; screens pad
their own content with `navigationBarsPadding()` (consumed while the bar is shown). If the open tab gets disabled,
the app returns to Dziś. Tab roots use a large top bar (`ThelpyTopBar(large = true)`).

## Deep links

Scheme `thelpy://`, hosts `help`, `rating`, `moment`, `task` (intent filter on `MainActivity`, `VIEW` + `DEFAULT`,
not `BROWSABLE`). Declared on the destination with `navDeepLink<Route>(basePath = …_DEEP_LINK)`; the constants live
next to the routes. `MainActivity` is `singleTop`; new intents go to `navController.handleDeepLink`. A deep link into
`MainGraph` without a session falls back to onboarding. Notifications (T-042/T-063) should build a `PendingIntent`
with `Intent(ACTION_VIEW, Uri.parse("thelpy://task/$id"))` targeted at `MainActivity`.

## Replacing a placeholder (screen tasks)

1. In your feature, add `XxxRoute` composable (`hiltViewModel()` → stateless `XxxScreen(state, onEvent)`), and in
   `navigation/XxxNavigation.kt` replace the `PlaceholderScreen(...)` call of your destination with it. Keep the route
   class name and package; add route properties only if the screen needs arguments (update the table above).
2. Need a new exit to another feature? Add a callback parameter to your `xxxGraph()` and wire it in
   `app/.../navigation/ThelpyNavHost.kt` (the only shared file — keep the edit to your own call to minimise conflicts).
3. Shared state across a flow: scope the ViewModel to the nested graph entry
   (`navController.getBackStackEntry<RatingGraph>()` / `<OnboardingGraph>()`).
4. When no destination of a module uses `PlaceholderScreen` any more, delete `navigation/PlaceholderScreen.kt` and the
   `<module>_placeholder_*` strings.
5. Tests: `app/src/testMock/.../AppNavigationTest.kt` asserts SPEC texts (P01 "Zaczynamy", headings "Dziś", "Terapia",
   "Pomoc w kryzysie", the "Pomoc" button, tab labels). Real screens must keep them; if a SPEC change breaks one,
   update the test in the same commit.

## Planned (not built yet)

- T-071: app lock overlays the host; it does not use a route. While locked, `ThelpyApp` composes only `AppLockScreen`
  (`pl.thelpy.app.lock`); the `NavController` sits above the lock and the content is kept in a `SaveableStateHolder`,
  so the back stack and saved state survive; `thelpy://` intents that arrive while locked are applied after unlocking.

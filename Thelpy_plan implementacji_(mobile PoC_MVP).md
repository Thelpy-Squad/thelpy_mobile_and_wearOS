# Thelpy — plan implementacji (mobile PoC → MVP)

Oct 16, 2026 · @wojtek

## Założenia i zakres

Budujemy PoC aplikacji mobilnej na danych z mocka do **31.10**, na tej samej architekturze, która ma unieść MVP na oddanie **7.12.2026**. Kod z PoC nie jest wyrzucany: mocki są podmieniane na prawdziwy backend i zegarek bez zmian w warstwie UI.

**Decyzje, na których stoi plan**

- Natywna aplikacja Android w Kotlinie (Jetpack Compose), później aplikacja Wear OS na Galaxy Watch 8/9.
- Backend Spring Boot (Java), aplikacja webowa terapeuty w React + TypeScript, kontrakt OpenAPI jako źródło prawdy dla wszystkich trzech.
- **Dane z zegarka przechowujemy wyłącznie na telefonie pacjenta.** Na serwer trafiają tylko agregaty (liczba momentów w przedziałach dnia).
- **Pseudonimizacja na serwerze:** pacjent to UUID i alias nadany przez terapeutę (np. P-27); żadnych imion, maili ani numerów telefonu.
- Notes, oceny samopoczucia i opisy momentów zostają na telefonie; notes trafia na serwer tylko wtedy, gdy pacjent udostępni go w dniu sesji.
- Bez AI w aplikacji, bez analityki i raportów awarii (Q21), bez kopii zapasowej w MVP (Q17).
- Widżety włącza terapeuta; aplikacja buduje nawigację i ekran Dziś z configu serwera.

**Zakres etapów**

|  | PoC (do 31.10) | MVP (do 7.12) |
| --- | --- | --- |
| Cel | Udowodnić architekturę i sterowanie widżetami z configu | Pilotażowe widżety na prawdziwym BE i zegarku |
| Źródło danych | Flavor `mock`: fixtures JSON przez `MockInterceptor` | Flavor `remote`: Spring Boot |
| Zegarek | Symulator sygnału + przycisk „symuluj moment” | Aplikacja Wear OS + Samsung Health Sensor SDK |
| Ekrany | Łączenie kodem, Dziś, ocena samopoczucia, pomoc | Wszystkie z batchy B1–B5 (pilot) |
| Baza lokalna | Room bez szyfrowania | Room + SQLCipher, retencja danych z sensorów |
| Poza zakresem | Synchronizacja, powiadomienia, zegarek | Kopia zapasowa, Wgląd, ćwiczenia, kwestionariusze (B7) |

### Podział odpowiedzialności

| Obszar | Właściciel | Uwagi |
| --- | --- | --- |
| Aplikacja mobilna (`:app`, `:core:*`, `:feature:*`) | Wojtek (sam) | Cały klient Android, design system w Compose, odbiór danych z zegarka |
| Aplikacja Wear OS (`:wear`) | Do ustalenia: zespół albo Wojtek | Rekomendacja: zespół — moduł jest izolowany, a mobile solo ma już pełny zakres |
| Algorytm wykrywania momentów (`:core:sensing`) | Zespół | Czysty Kotlin za interfejsem zdefiniowanym przez mobile; kalibracja na nagraniach |
| Backend (Spring Boot) | Zespół | Implementuje kontrakt OpenAPI |
| Aplikacja webowa (React) | Zespół | Konsumuje ten sam kontrakt |
| Kontrakt OpenAPI | Wspólny | Zmiany tylko przez PR z review obu stron |

**Styki między ludźmi** — cztery kontrakty ustalone w tygodniu 1, żeby nikt na nikogo nie czekał:

1. `contracts/openapi.yaml` — mobile ↔ backend ↔ web.
2. Format paczek z zegarka (`SensorBatch`, `MomentMarkEvent`) w `:core:model` — zegarek ↔ telefon.
3. Interfejs `StressDetector` + wektory testowe w `:core:sensing` — algorytm ↔ aplikacja.
4. Wspólne fixtures i dane demo (pacjent P-27) — mocki w aplikacji, seed backendu i MSW w webie mają te same dane.

Kod aplikacji, zegarka i algorytmu żyje w jednym repozytorium Android; `CODEOWNERS` przypisuje `:wear` i `:core:sensing` do zespołu, a resztę do Wojtka, więc PR-y trafiają do właściwej osoby.

## Architektura mobilna

Moduły od pierwszego dnia, ale lekko: każdy nowy moduł to kilka linii dzięki convention plugins w `build-logic`. Podział pozwala trzem osobom pracować równolegle i wymusza granice, które chronią prywatność danych.

&#91;embedded content: moduły Gradle · 5 warstw, zależności tylko w dół\]

**Zasady zależności**

- Feature zależy tylko od `:core:data`, `:core:designsystem`, `:core:model` i `:core:common`; nigdy od `:core:network`, `:core:database` ani od innych feature'ów.
- DTO nie wychodzą poza `:core:network`, encje Room poza `:core:database`; UI zna tylko modele z `:core:model`.
- `:core:sensing` i `:core:model` to moduły JVM bez Androida: algorytm i modele są testowalne bez emulatora i współdzielone z `:wear`.
- `:core:sensors` zawiera `SensorDataSource` z dwiema implementacjami: symulator (PoC) i odbiór z zegarka (MVP).
- DI przez Hilt; każdy moduł core wystawia własny `@Module`, a flavory `mock`/`remote` podmieniają tylko klienta HTTP.

**Stack:** Kotlin, Jetpack Compose + Material 3, Navigation Compose (type-safe), Hilt, Retrofit + OkHttp + kotlinx.serialization, Room (+ SQLCipher w MVP), DataStore, WorkManager, CameraX + ZXing, androidx.biometric.

## Przepływ danych

Telefon jest jedynym miejscem, gdzie leżą dane z zegarka i treści pacjenta. Na serwer trafiają tylko liczniki i to, co pacjent sam udostępni, a serwer zna pacjenta wyłącznie pod pseudonimem.

&#91;embedded content: przepływ danych · zegarek, telefon, serwer, web\]

W PoC zegarek zastępuje symulator w `:core:sensors`, a serwer — `MockInterceptor`; strzałki i granice danych zostają bez zmian.

## Warstwa danych

Room jest jedynym źródłem prawdy dla UI: ekrany czytają `Flow` z bazy, a sieć tylko ją odświeża (offline-first). Własność każdego typu danych jest ustalona z góry i wymuszona architekturą: repozytorium danych prywatnych po prostu nie ma implementacji zdalnej.

### Własność danych

| Dane | Źródło prawdy | Co idzie na serwer | Repozytorium |
| --- | --- | --- | --- |
| Config: widżety, sesje, sekcje notesu, numery pomocy | Serwer, cache w Room | — (tylko odczyt) | `ConfigRepository` |
| Zadania domowe | Serwer (definicje), telefon (wykonania) | Wykonanie: data + opcjonalna notatka | `TaskRepository` |
| Oceny samopoczucia (uczucia + buźka) | **Tylko telefon** | Nic | `RatingRepository` |
| Notes | **Tylko telefon** | Cała notatka, tylko gdy pacjent udostępni ją w dniu sesji | `NotesRepository` |
| Momenty (czas, opis, uczucia) | **Tylko telefon** | Licznik: dzień × pora dnia × źródło | `MomentRepository` |
| Surowe dane z zegarka (IBI, EDA, ruch) | **Tylko telefon** | Nic | `SensorRepository` |
| Okna HRV i linia bazowa | **Tylko telefon** | Nic | `SensorRepository` |
| Tożsamość urządzenia, tokeny | Telefon (DataStore) | Tylko w nagłówku `Authorization` | `SessionRepository` |

### Schemat Room (MVP)

| Encja | Kluczowe pola | Uwagi |
| --- | --- | --- |
| `config_cache` | `version`, `json`, `fetchedAt` | Cały config jako JSON; nieznane typy widżetów ignorowane przy parsowaniu |
| `task` | `id`, `title`, `description`, `kind` (ONCE/RECURRING), `days`, `dueDate`, `reminderTime`, `active` | Nadpisywane przy odświeżeniu z serwera |
| `task_completion` | `id` (UUID), `taskId`, `date`, `note`, `syncState` | Outbox: PENDING → SYNCED |
| `rating` | `date` (PK), `face` (1–5), `createdAt`, `updatedAt` | Lokalne |
| `rating_feeling` | `date`, `feeling` | 1..n uczuć na dzień |
| `note_cycle` | `id`, `sessionId`, `startedAt`, `archivedAt`, `shareMode` | Jedna notatka na cykl między sesjami (Q11) |
| `note_section` | `cycleId`, `sectionKey`, `text`, `updatedAt` | Sekcje z configu + własne terapeuty |
| `note_item` | `cycleId`, `momentId?`, `feeling?`, `addedAt` | Elementy „Zabierz na sesję” |
| `moment` | `id`, `startedAt`, `source` (WATCH/MANUAL), `status`, `description`, `takeToSession`, `detectorVersion` | Lokalne |
| `moment_feeling` | `momentId`, `feeling` |  |
| `moment_bucket_outbox` | `date`, `partOfDay`, `source`, `count`, `syncState` | Jedyne dane o momentach wysyłane na serwer |
| `ibi_sample` | `ts`, `ibiMs`, `status` | Surowe, retencja 7 dni |
| `sensor_window` | `windowStart`, `rmssd`, `meanHr`, `edaLevel?`, `motion`, `valid` | Okna 60 s co 30 s, retencja na czas terapii |
| `baseline` | `computedAt`, `rmssdMedian`, `rmssdMad`, `hrMedian`, `hrMad`, `daysOfData` | Przeliczana raz na dobę |

### Retencja i rozmiar

- IBI przy 1 Hz to ok. 86 tys. wierszy na dobę, czyli kilka MB. Surowe próbki usuwamy po 7 dniach (`RetentionWorker` raz na dobę), zostają okna i momenty.
- Po zakończeniu terapii dane zostają tylko do odczytu, a „Usuń wszystkie moje dane” czyści bazę, DataStore i wysyła `DELETE` na serwer (Q32).

### Synchronizacja

- Wzorzec outbox: zapis lokalny natychmiast, `SyncWorker` (WorkManager, wymaga sieci, backoff wykładniczy) wysyła rekordy `PENDING`.
- Liczniki momentów wysyłane jako idempotentny `PUT` całego tygodnia, więc powtórzenie nie dubluje danych.
- Config odświeżany przy starcie aplikacji i co 6 h (`ConfigRefreshWorker`); wersja w odpowiedzi pozwala pominąć zapis bez zmian.
- PoC: bez synchronizacji, repozytoria czytają z mocka i zapisują do Room.

## Sieć i kontrakt

Kontrakt `contracts/openapi.yaml` jest jedynym źródłem prawdy dla aplikacji, backendu i weba. Pierwsza wersja (v0) powstaje w tygodniu 1, zanim ktokolwiek napisze endpoint.

### Endpointy pacjenta (v1)

| Metoda i ścieżka | Cel | PoC |
| --- | --- | --- |
| `POST /api/v1/patient/link` | Kod lub QR → `patientId`, `accessToken`, `refreshToken` | Mock |
| `POST /api/v1/patient/token/refresh` | Odświeżenie tokenu | Mock |
| `GET /api/v1/patient/config` | Widżety, sesje, sekcje notesu, numery pomocy, `version` | Mock |
| `GET /api/v1/patient/tasks` | Aktywne zadania domowe | Mock |
| `POST /api/v1/patient/tasks/{id}/completions` | Wykonanie zadania (data, notatka) | — |
| `PUT /api/v1/patient/moment-stats/{weekStart}` | Liczniki momentów: dzień × pora dnia × źródło | — |
| `PUT /api/v1/patient/sessions/{id}/shared-note` | Udostępnienie notesu; serwer przyjmuje tylko w dniu sesji | — |
| `DELETE /api/v1/patient` | Usunięcie danych pacjenta na serwerze | — |

### Generowanie i warstwy

- `:core:network` generuje DTO i interfejs Retrofit z yamla (openapi-generator, `kotlin`, `jvm-retrofit2`, `kotlinx_serialization`) w zadaniu Gradle przed kompilacją.
- DTO nie wychodzą poza `:core:network`; `:core:data` mapuje je na modele z `:core:model`.
- `AuthInterceptor` dodaje token, `TokenAuthenticator` odświeża go przy 401, a przy nieudanym odświeżeniu aplikacja wraca do ekranu łączenia.

### Flavory i mocki

| Flavor | Źródło | Do czego |
| --- | --- | --- |
| `mock` | `MockInterceptor` zwraca fixtures z `src/mock/assets/api/*.json` | PoC, rozwój UI, demo na obronie bez sieci |
| `remote` | Prawdziwy Spring Boot; zanim powstanie — Prism na yamlu | Integracja i MVP |

- Mock działa na poziomie OkHttp, więc w PoC działa cały prawdziwy stos: Retrofit, serializacja, mapowanie, Room.
- Ukryte menu debug (tylko `debug`): opóźnienie sieci, wymuszenie błędu 500 lub braku sieci, wybór scenariusza fixtures (np. „tylko 1 widżet”, „dzień sesji”, „terapia zakończona”).
- CI waliduje fixtures względem schematu z yamla, żeby mocki nie rozjechały się z kontraktem.

### Konwencje kontraktu

- Daty i czas: ISO-8601 z offsetem; dni bez godziny jako `date` (`2026-11-21`); strefa domyślna Europe/Warsaw.
- JSON w camelCase, ID jako UUID w stringu, enumy jako stringi z obsługą `Unknown` po stronie klienta.
- Jawne `nullable` i `required` w schemacie.
- Błędy w formacie RFC 7807 (Problem Details) z polem `code` do tłumaczeń w aplikacji.
- Wersjonowanie przez prefiks `/api/v1`.

## Zegarek i wykrywanie momentów

Przetwarzanie sygnału odbywa się na telefonie, nie na zegarku i nie na serwerze. Zegarek tylko zbiera i przesyła próbki, a algorytm żyje w czystym Kotlinie (`:core:sensing`), więc da się go testować bez urządzenia.

### Jedno źródło, dwie implementacje

```kotlin
interface SensorDataSource {
    val samples: Flow<SensorBatch>   // IBI, EDA, ruch z timestampami
    val connection: StateFlow<WatchConnection>
}
```

- **PoC: `SimulatedSensorSource`** — generator IBI z szumem, okresami ruchu i epizodami napięcia; scenariusze w menu debug („spokojny dzień”, „3 momenty”, „bieg do autobusu”) oraz przycisk „symuluj moment”.
- **MVP: `WearSensorSource`** — `WearableListenerService` odbiera paczki z zegarka i zapisuje je do Room.

### Aplikacja Wear OS (MVP)

- Samsung Health Sensor SDK, trackery ciągłe: tętno z IBI (1 Hz), EDA (Galaxy Watch 8+), akcelerometr (25 Hz → na zegarku liczona tylko wariancja w oknie 1 s). Temperatura skóry poza MVP.
- Pomiar w foreground service typu `health` z dyskretnym powiadomieniem; na tarczy nic o stresie.
- Paczki co 60 s przez Wearable Data Layer (`MessageClient`), bufor w lokalnej bazie zegarka, gdy telefon jest poza zasięgiem; potwierdzenie odbioru usuwa paczkę.
- Kafelek „Oznacz moment” wysyła zdarzenie natychmiast, niezależnie od paczek.
- Modele danych dzielone z telefonem przez `:core:model`.
- SDK nie działa na emulatorze: do rozwoju potrzebny fizyczny Galaxy Watch i tryb deweloperski Health Platform; dystrybucja poza tym trybem wymaga Samsung Partner Program.

### Algorytm v1 (bez AI, jawne progi)

1. **Czyszczenie IBI:** odrzucamy wartości spoza 300–2000 ms i skoki > 20% względem poprzedniego interwału (artefakty).
2. **Okna:** 60 s z krokiem 30 s; liczymy RMSSD, średnie tętno, poziom ruchu i (jeśli jest) poziom EDA. Okno z < 70% poprawnych próbek jest nieważne.
3. **Filtr ruchu:** okno z ruchem powyżej progu jest pomijane (aktywność fizyczna, a nie stres).
4. **Linia bazowa:** z pierwszych 7 dni okien w spoczynku liczymy medianę i MAD dla RMSSD i tętna; potem aktualizacja krocząca z 14 dni. Przez 7 dni aplikacja jest w okresie nauki i momenty są tylko ręczne (P09).
5. **Kandydat na moment:** co najmniej 2 kolejne ważne okna, w których RMSSD < mediana − k·MAD i tętno > mediana + m·MAD; wzrost EDA wzmacnia decyzję, ale nie jest wymagany.
6. **Ograniczenia:** przerwa 30 min po momencie, limit powiadomień z ustawień pacjenta (domyślnie 3 dziennie), ciche godziny, tryb „tylko zapisuj, nie pytaj”.

Parametry k, m i progi ruchu zaczynają od wartości startowych (np. k = 1,5, m = 1,5) i są kalibrowane w testach z ochotnikami. Każdy moment zapisuje `detectorVersion`, żeby dało się porównywać wersje algorytmu.

### Współpraca z zespołem algorytmu

Algorytm buduje zespół, ale musi działać na telefonie, więc granicę wyznacza interfejs w czystym Kotlinie:

```kotlin
interface StressDetector {
    val version: String
    fun process(windows: List<SensorWindow>, baseline: Baseline?): List<MomentCandidate>
    fun computeBaseline(history: List<SensorWindow>): Baseline
}
```

- **Mobile dostarcza** (T1–T2): interfejs i modele w `:core:model`, `NaiveStressDetector` (prosty próg) jako zastępstwo do PoC, symulator sygnału oraz w buildzie debug eksport nagranych okien do CSV (tylko na urządzeniach zespołu i ochotników, za zgodą).
- **Zespół dostarcza** (T4–T6): prototyp i kalibrację w Pythonie (np. NeuroKit2) na nagraniach z CSV, implementację `StressDetector` w `:core:sensing` oraz wektory testowe: te same dane wejściowe muszą dać te same momenty w Pythonie i w Kotlinie (testy „golden” w CI).
- Kroki 1–3 algorytmu (czyszczenie IBI, okna, filtr ruchu) mogą zostać po stronie mobile, jeśli zespół skupi się na linii bazowej i decyzji o momencie — do ustalenia w T1.
- Aplikacja nie wie, która implementacja działa: Hilt podmienia `NaiveStressDetector` na właściwą bez zmian w UI.

## UI i nawigacja

### Design system w Compose (`:core:designsystem`)

- `ThelpyTheme` mapuje tokeny z design systemu Thelpy na `ColorScheme` (jasny i ciemny), `Typography` (Figtree w `res/font`, style display…caption) i `Shapes` (radius 8/16/24/full). Dodatkowe tokeny (`tension-*`, `accent`, `outline-strong`) w `ThelpyColors` przez `CompositionLocal`.
- Komponenty C01–C26 jako composables o tych samych nazwach i parametrach co w design systemie: `ThelpyButton`, `HelpButton`, `EmotionGroup`, `FaceScale`, `WidgetCard`, `MomentCard`, `TensionChart` (Canvas), `TaskItem`, `NoteSection`, `HelplineRow`…
- Każdy komponent ma `@Preview` w jasnym, ciemnym i z czcionką 200%; te same previews służą jako screenshot testy.
- Ikony: Material Symbols Rounded (wagi 300) jako `ImageVector`; ilustracje jako wektory w `res/drawable`.

### Nawigacja sterowana configiem

- Type-safe Navigation Compose (`@Serializable` routes). Każdy moduł feature wystawia `NavGraphBuilder.xxxGraph()`, a `:app` składa je w `ThelpyNavHost`.
- Graf główny: `Onboarding` (brak połączenia) albo `Main` (pacjent połączony); decyzja z `SessionRepository`.
- Zakładki dolnej nawigacji wynikają z configu: Dziś zawsze; Notes, gdy włączony notes lub momenty; Terapia, gdy włączone zadania; Wgląd i Ćwiczenia po pilotażu. Zmiana configu przebudowuje nawigację bez restartu.
- Pomoc i Profil są trasami najwyższego poziomu dostępnymi z każdego ekranu, niezależnie od configu; Pomoc ma też deep link z kafelka zegarka.
- Powiadomienia otwierają konkretne trasy przez deep linki (`thelpy://moment/{id}`, `thelpy://task/{id}`).

### Wzorzec ekranu

```kotlin
@HiltViewModel
class RatingViewModel @Inject constructor(
    private val ratings: RatingRepository,
) : ViewModel() {
    val state: StateFlow<RatingUiState> = ratings.observeToday()
        .map { RatingUiState.Content(it) }
        .stateIn(viewModelScope, WhileSubscribed(5_000), RatingUiState.Loading)

    fun onEvent(event: RatingEvent) { /* ... */ }
}
```

- Każdy ekran: `Route` (podłącza ViewModel) + bezstanowy `Screen(state, onEvent)` testowany i podglądany bez Hilta.
- `UiState` jako sealed interface: `Loading`, `Content`, `Error` (z akcją „Spróbuj ponownie”), opcjonalnie `Empty`.
- Jednorazowe efekty (snackbar, nawigacja) przez `Channel` → `Flow`, nie przez stan.
- Teksty wyłącznie w `strings.xml` (polski, Q20), plurals dla liczb momentów i zadań.

## Moduły feature

Numery ekranów (P, W) odpowiadają planowi mockupów. Każdy moduł zależy tylko od `:core:data`, `:core:model`, `:core:designsystem` i `:core:common`.

| Moduł | Ekrany | Dane (repozytoria) | PoC | MVP |
| --- | --- | --- | --- | --- |
| `:feature:onboarding` | P01–P09: powitanie, „zanim zaczniesz”, kod, QR, połączono, zegarek, zgody, blokada, pierwszy tydzień | `SessionRepository`, `ConfigRepository` | Kod z mocka (K7M-4QX ok, reszta błąd); P01–P05 | QR (CameraX + ZXing), parowanie zegarka, zgody, blokada aplikacji |
| `:feature:today` | P10, P20 | `ConfigRepository`, `RatingRepository`, `MomentRepository`, `TaskRepository` | Siatka widżetów z configu, karta sesji, „Oznacz moment” | Stany okresu nauki, terapii zakończonej, dzień sesji |
| `:feature:rating` | P11–P14 | `RatingRepository` (tylko lokalnie) | Pełny flow: uczucia → buźka → zapis w Room; historia 7 dni | Historia 30 dni, przypomnienie o 20:00 (Q18) |
| `:feature:moments` | P15–P19 | `MomentRepository`, `SensorRepository` | Lista i opis momentów z symulatora | Wykrywanie z zegarka, powiadomienia, ustawienia limitów, sync liczników |
| `:feature:tasks` | P21–P23 | `TaskRepository` | Lista z mocka, odhaczanie lokalne | Zadania jednorazowe i cykliczne, przypomnienia, outbox wykonań |
| `:feature:notes` | P24–P27 | `NotesRepository` (tylko lokalnie + udostępnienie) | — | Notes z sekcjami, „Zabierz na sesję”, archiwum, decyzja w dniu sesji, podgląd „Co zobaczy terapeuta” |
| `:feature:help` | P28 | `ConfigRepository` + numery wbudowane w aplikację | Ekran z numerami (fixture), działa offline | Numery z configu z fallbackiem lokalnym |
| `:feature:settings` | P29–P32 | `SessionRepository`, wszystkie repozytoria (usuwanie) | — | Profil, zgody, „Co jest wysyłane”, usunięcie danych, terapia zakończona |

### Kluczowe reguły biznesowe w kodzie

- **Dzień sesji:** `SessionClock` (wstrzykiwany, żeby testy mogły ustawić datę) decyduje, czy dziś jest dzień sesji. Tylko wtedy aplikacja pokazuje arkusz P25 i pozwala udostępnić notes. Serwer egzekwuje to samo niezależnie.
- **Archiwizacja notesu:** po godzinie rozpoczęcia sesji bieżący `note_cycle` przechodzi do archiwum (tylko odczyt) i zaczyna się nowy.
- **Ocena dnia:** jedna na dzień, edytowalna do północy; pominięte dni zostają puste (do decyzji promotora, Q29).
- **Widżety:** nieznany typ z configu jest ignorowany; wyłączenie widżetu ukrywa UI, ale nie usuwa lokalnych danych.

## Praca w tle, powiadomienia, bezpieczeństwo

### Praca w tle (`:core:data`, `:core:notifications`)

| Zadanie | Mechanizm | Kiedy |
| --- | --- | --- |
| `ConfigRefreshWorker` | WorkManager, okresowy | Start aplikacji + co 6 h |
| `SyncWorker` (outbox) | WorkManager, jednorazowy z wymogiem sieci | Po każdym zapisie do outboxu |
| `DetectionWorker` | Wywoływany po zapisie paczki z zegarka | Co ok. 60 s, gdy przychodzą dane |
| `BaselineWorker`, `RetentionWorker` | WorkManager, okresowy | Raz na dobę, w nocy |
| Przypomnienia (ocena, zadania) | AlarmManager z oknem czasowym albo WorkManager z opóźnieniem | Godzina z ustawień ± kilka minut |

- Bez dokładnych alarmów: od Androida 14 uprawnienie `SCHEDULE_EXACT_ALARM` jest domyślnie odmawiane, a przypomnienie o 20:03 zamiast 20:00 niczego nie psuje.
- Telefon nie potrzebuje foreground service: dane z zegarka przychodzą przez `WearableListenerService`. Foreground service działa tylko na zegarku.

### Powiadomienia

- Kanały: „Przypomnienia” (ocena dnia, zadania) i „Momenty” (ciche, bez dźwięku); pacjent może wyłączyć każdy osobno.
- Na ekranie blokady tylko wersja publiczna bez treści („Thelpy · Masz chwilę?”), pełna treść po odblokowaniu (`VISIBILITY_PRIVATE` + `publicVersion`).
- Uprawnienie `POST_NOTIFICATIONS` pytane w onboardingu (P07) z wyjaśnieniem, nie przy pierwszym uruchomieniu.
- Akcje w powiadomieniach: „Opisz teraz” / „Później” dla momentów, „Zrobione” dla zadań.

### Bezpieczeństwo na urządzeniu

- **Baza:** Room + SQLCipher (`sqlcipher-android`). Klucz bazy losowy (32 bajty), zaszyfrowany kluczem AES z Android Keystore i trzymany w DataStore. W PoC baza bez szyfrowania, ale już za `DatabaseFactory`, więc włączenie to jedna zmiana.
- **Tokeny:** DataStore szyfrowany kluczem z Keystore (nie `EncryptedSharedPreferences`, które jest przestarzałe).
- **Kopia zapasowa wyłączona:** `allowBackup="false"` i `dataExtractionRules` wykluczające wszystko, żeby dane nie trafiły do chmury Google (Q17).
- **Blokada aplikacji:** `BiometricPrompt` z fallbackiem na PIN urządzenia, domyślnie włączona, blokada po 5 min w tle.
- **`FLAG_SECURE`** na ekranach notesu, momentów i oceny: brak zrzutów ekranu i podglądu w ostatnich aplikacjach.
- **Sieć:** tylko HTTPS (`network_security_config`); w buildzie debug wyjątek dla lokalnego Prism/BE na `10.0.2.2`.
- **Logi:** Timber i logowanie OkHttp tylko w `debug`; w `release` R8 i zero logów z danymi. Bez Firebase i bibliotek analitycznych (Q21).
- **Wear OS:** uprawnienia do czujników i typ foreground service zgodnie z wymaganiami SDK Samsunga i wersji Wear OS na zegarku (do sprawdzenia przy spike'u zegarka).

## Testy, jakość, CI

| Poziom | Narzędzia | Co obejmuje | Od kiedy |
| --- | --- | --- | --- |
| Unit: algorytm | JUnit 5 (czysty JVM) | `:core:sensing`: czyszczenie IBI, okna, linia bazowa, wykrywanie na syntetycznych sygnałach z zadanymi epizodami | Tydzień 4 |
| Unit: ViewModele | JUnit, Turbine, `kotlinx-coroutines-test`, fake repozytoria z `:core:testing` | Stany `UiState` i zdarzenia każdego ekranu | PoC |
| Repozytoria i baza | Room in-memory + Robolectric, MockWebServer | Mapowanie DTO, outbox, retencja, migracje Room | PoC |
| UI | Compose UI Test | Flow: łączenie kodem, ocena dnia, oznaczenie i opis momentu, zadanie, notes w dniu sesji | PoC (2 flow) |
| Screenshot | Roborazzi | Komponenty design systemu i kluczowe ekrany, jasny/ciemny/200% czcionki | PoC |
| Kontrakt | Walidacja fixtures względem `openapi.yaml` | Zgodność mocków z kontraktem | PoC |
| Urządzenie | Fizyczny telefon + Galaxy Watch | Test 8 h transmisji, bateria, wykrywanie u ochotników | Tydzień 5–6 |

**Jakość kodu**

- Version catalog (`libs.versions.toml`) i convention plugins w `build-logic`: `thelpy.android.application`, `thelpy.android.library`, `thelpy.android.feature`, `thelpy.android.compose`, `thelpy.hilt`, `thelpy.jvm.library`.
- ktlint + detekt (z regułami Compose) w CI; Android Lint z `warningsAsErrors` dla bezpieczeństwa i dostępności.
- Sprawdzanie granic modułów: feature nie może zależeć od `:core:network` ani `:core:database` (reguła w convention pluginie).
- Pokrycie logiki (ViewModele, `:core:data`, `:core:sensing`) ≥ 70% przez Kover.

**CI (GitHub Actions)**

- Na każdym PR: generowanie DTO z kontraktu, build `mockDebug`, ktlint, detekt, lint, testy unit i screenshot (porównanie z baseline).
- Na `main`: dodatkowo APK `mockDebug` i `remoteRelease` jako artefakty do pobrania przez zespół i promotora.
- Ochrona `main`: PR + 1 review + zielone CI; Conventional Commits i małe PR-y związane z zadaniami w GitHub Projects.

## Harmonogram do 7.12

PoC mobilny kończymy 31.10, funkcje MVP zamrażamy 21.11, a ostatnie dwa tygodnie są na testy, poprawki i dokumentację. Kontrakt v0 w pierwszym tygodniu odblokowuje równoległą pracę wszystkich strumieni.

&#91;embedded content: harmonogram · 7 tygodni, 6 strumieni, 3 kamienie milowe\]

### Mobile tydzień po tygodniu

| Tydzień | Zakres | Wynik tygodnia |
| --- | --- | --- |
| T1 · 19–25.10 | Repo i `build-logic`, szkielet modułów, `ThelpyTheme` z tokenów, nawigacja, Hilt, flavory, `MockInterceptor`, CI | Pusta aplikacja z theme i dolnym paskiem z mocka buduje się w CI |
| T2 · 26.10–1.11 | Łączenie kodem (P01–P05), Dziś z widżetami z configu (P10), ocena samopoczucia (P11–P13, Room), ekran pomocy (P28), symulator momentów | **PoC:** demo na flavorze `mock` |
| T3 · 2–8.11 | Flavor `remote` na BE/Prism, token i refresh, zadania domowe + przypomnienia (P21–P23), outbox i `SyncWorker` | Zadania działają na prawdziwym backendzie |
| T4 · 9–15.11 | Notes z sekcjami, „Zabierz na sesję”, archiwum, dzień sesji (P24–P27); historia ocen (P14) | Pełny cykl tygodnia między sesjami |
| T5 · 16–22.11 | Momenty z zegarka (P15–P20), powiadomienia, liczniki na serwer, ustawienia i prywatność (P29–P32) | **Feature freeze:** wszystkie widżety pilotażu |
| T6 · 23–29.11 | SQLCipher, blokada aplikacji, retencja, testy z terapeutami i ochotnikami, poprawki z testów | Wersja testowa u użytkowników |
| T7 · 30.11–7.12 | Stabilizacja, ostatnie poprawki, APK `remoteRelease`, dokumentacja techniczna | **Oddanie** |

### Definicja ukończenia PoC (31.10)

- [ ] Wszystkie moduły z diagramu istnieją (choćby puste) i budują się w CI; reguła granic modułów działa.
- [ ] `ThelpyTheme` z tokenami w jasnym i ciemnym motywie; co najmniej 8 komponentów design systemu z previews.
- [ ] Pacjent łączy się kodem K7M-4QX (mock), zły kod pokazuje błąd, token zapisuje się w DataStore.
- [ ] Dolna nawigacja i ekran Dziś budowane z configu; scenariusz „tylko 1 widżet” ukrywa zakładki.
- [ ] Ocena samopoczucia zapisuje się w Room i jest widoczna po restarcie aplikacji.
- [ ] Ekran pomocy działa bez sieci.
- [ ] Testy ViewModeli dla onboardingu, Dziś i oceny; 2 testy UI flow.
- [ ] APK `mockDebug` do pobrania z CI.

### Definicja ukończenia MVP (7.12)

- [ ] Wszystkie ekrany pilotażu z batchy B1–B5 na flavorze `remote`.
- [ ] Dane z Galaxy Watch zapisywane na telefonie, momenty wykrywane algorytmem v1 i opisywane przez pacjenta.
- [ ] Na serwer trafiają wyłącznie: liczniki momentów, wykonania zadań i notes udostępniony w dniu sesji (sprawdzone w bazie serwera).
- [ ] Baza zaszyfrowana SQLCipher, kopia zapasowa wyłączona, blokada aplikacji działa.
- [ ] Usunięcie danych czyści telefon i serwer.
- [ ] Testy z terapeutami i ochotnikami przeprowadzone, wyniki (SUS, test transmisji, test baterii) opisane.
- [ ] Kryteria z fiszki projektowej spełnione lub odchylenia opisane w dokumentacji.

## Backend — założenia

Jeden serwis Spring Boot obsługuje aplikację mobilną i webową; serwer zna pacjentów wyłącznie pod pseudonimem i nie przechowuje danych z zegarka.

- **Stack:** Spring Boot 3 (Java 21), Spring Security, Spring Data JPA, PostgreSQL, Flyway, Bucket4j (rate limiting).
- **Contract-first:** openapi-generator z generatorem `spring` (`interfaceOnly=true`) — kontrolery implementują wygenerowane interfejsy z `contracts/openapi.yaml`.
- **Dwa łańcuchy bezpieczeństwa:** `/api/v1/patient/**` (token urządzenia: krótki access JWT + refresh token) i `/api/v1/therapist/**` (e-mail i hasło, sesja w cookie `httpOnly` + CSRF). Role `PATIENT` i `THERAPIST`.
- **Moduły domenowe:** `auth`, `linking` (jednorazowe kody i QR, ważność 24 h, rate limiting), `patients` (alias, status terapii), `config` (widżety, sesje, sekcje notesu, numery pomocy), `tasks`, `momentstats`, `sessionview`, `sharednotes`.
- **Pseudonimizacja:** pacjent = UUID + alias nadany przez terapeutę; brak imienia, maila i telefonu. Momenty tylko jako liczniki dzień × pora dnia × źródło, bez dokładnych godzin. Udostępniony notes powiązany z UUID, nie z osobą.
- **Reguły po stronie serwera:** terapeuta widzi tylko swoich pacjentów; widok sesji i przyjęcie notesu tylko w dniu sesji (strefa Europe/Warsaw); usunięcie pacjenta kasuje wszystkie jego dane.
- **Logi:** bez treści żadań i odpowiedzi; identyfikatory zamiast danych.
- **Testy:** JUnit + Testcontainers (PostgreSQL), testy kontraktu względem yamla.
- **Dane demo:** seed z terapeutką, pacjentem P-27, zadaniami i tygodniem momentów — te same co fixtures w aplikacji.
- **Deploy:** `docker-compose` (Spring Boot + PostgreSQL + statyczna aplikacja webowa za nginx); obraz budowany w GitHub Actions.

**Główne endpointy terapeuty:** logowanie, lista i dodawanie pacjentów, generowanie kodu łączenia, konfiguracja widżetów i sesji, CRUD zadań domowych, widok sesji (statystyka momentów, wykonanie zadań, udostępniony notes), zakończenie terapii.

## Aplikacja webowa — założenia

Prosta aplikacja dla terapeuty (ekrany T01–T07), której najważniejszym ekranem jest widok sesji czytelny w 30 sekund.

- **Stack:** React + TypeScript + Vite, React Router, TanStack Query do danych z API.
- **Klient API:** typy z kontraktu (`openapi-typescript`) + `openapi-fetch`; zero ręcznie pisanych typów odpowiedzi.
- **UI:** tokeny z design systemu Thelpy jako zmienne CSS (jasny motyw), komponenty C26 (panel boczny, tabela pacjentów, karty statystyk, wykres dni, mapa pora dnia × dzień, edytor zadań, przełączniki widżetów); dostępne prymitywy (np. Radix) dla dialogów i przełączników; wykresy jako proste SVG albo Recharts.
- **Auth:** sesja w cookie `httpOnly` ustawianym przez backend, token CSRF w nagłówku; brak tokenów w localStorage.
- **Mocki:** do czasu backendu MSW (Mock Service Worker) na tych samych fixtures co aplikacja mobilna albo Prism.
- **Reguły UI:** widok sesji przed dniem sesji pokazuje stan zablokowany (dane i tak nie przychodzą z API); pacjenci tylko pod aliasem.
- **Testy:** Vitest + Testing Library dla logiki i komponentów, jeden test e2e (Playwright) dla ścieżki: logowanie → nowy pacjent → kod → konfiguracja → widok sesji.
- **Deploy:** statyczny build serwowany przez nginx w tym samym `docker-compose` co backend (jeden origin, bez problemów z CORS i cookie).

## Ryzyka i otwarte decyzje

| Ryzyko | Wpływ | Co robimy |
| --- | --- | --- |
| Brak fizycznego Galaxy Watch 8/9 na czas | Blokuje cały moduł zegarka (SDK nie działa na emulatorze) | Potwierdzić dostęp do min. 2 zegarków w tygodniu 1; do tego czasu symulator |
| Health Platform / SDK w trybie deweloperskim | Instalacja tylko na urządzeniach zespołu i ochotników | Na ZPI wystarczy; Partner Program dopiero przed wdrożeniem |
| Bateria zegarka przy pomiarze ciągłym | Pacjent zdejmuje zegarek, brak danych | Test 8 h w tygodniu 5; plan B: pomiar w oknach (np. 5 min co 15 min) |
| Algorytm daje dużo fałszywych momentów | Irytujące powiadomienia, spadek zaufania | Konserwatywne progi startowe, limit dzienny, kalibracja na ochotnikach |
| Rozjazd kontraktu między trzema klientami | Utracone dni na integracji | Kontrakt v0 w tygodniu 1, generowanie kodu, walidacja fixtures w CI |
| Harmonogram 7 tygodni | Obcięcie zakresu na końcu | Feature freeze 21.11; notes i ustawienia mogą zejść do wersji minimalnej |

**Mobile w jednej osobie.** Największe ryzyko harmonogramu: cały klient (ok. 30 ekranów, baza, sync, powiadomienia, bezpieczeństwo) robi jedna osoba w 7 tygodni. Zabezpieczenia: Wear OS po stronie zespołu; komponenty design systemu robione raz i używane wszędzie; ustalona kolejność cięcia zakresu, gdyby T5 się przesunął — najpierw archiwum notesu i podgląd „Co zobaczy terapeuta”, potem historia 30 dni, na końcu ustawienia limitów momentów (zostają wartości domyślne).

**Do decyzji**

- [ ] Dostęp do zegarków: ile sztuk i od kiedy.
- [ ] `minSdk` aplikacji telefonu: sprawdzić wymagania pary telefon + Galaxy Watch 8/9 (propozycja: 30).
- [ ] Czy oceny samopoczucia trafiają do widoku sesji (obecnie tylko na telefonie, Q16).
- [ ] Pominięte dni w ocenie samopoczucia (Q29, pytanie do promotora).
- [ ] Kiedy dokładnie odblokowuje się widok sesji: od północy czy np. 2 h przed sesją.
- [ ] Lista ok. 15 uczuć — akceptacja terapeutów (potrzebna do PoC, na razie robocza).
- [ ] Układ listy uczuć: przewijane wiersze czy przepływ (po makiecie P11).

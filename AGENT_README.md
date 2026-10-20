# Thelpy — autonomiczny agent do aplikacji mobilnej

Ten zestaw uruchamia Claude Code w pętli. Każda iteracja to świeża sesja, która robi **jedno zadanie** z `docs/agent/PLAN.md`, commituje i kończy. Potem harness sprawdza HEAD bramką jakości (`scripts/verify.sh`) i decyduje, czy jechać dalej.

Pamięcią agenta jest repozytorium: `PROGRESS.md`, `DECISIONS.md`, `BLOCKERS.md` i historia gita.

## Co jest w paczce

| Plik | Rola |
| --- | --- |
| `CLAUDE.md` | Stałe zasady: prywatność, graf modułów, konwencje, komendy. Claude Code wczytuje go automatycznie. |
| `docs/agent/LOOP.md` | Protokół jednej iteracji. To jest prompt przekazywany agentowi. |
| `docs/agent/SPEC.md` | Specyfikacja: tokeny, komponenty, ekrany, model danych, kontrakt API, fixtures, sensing. |
| `docs/agent/PLAN.md` | 66 zadań w M0–M8 z zależnościami i kryteriami akceptacji. |
| `docs/agent/PROGRESS.md` | Status zadań (jedyne źródło prawdy o postępie). |
| `docs/agent/DECISIONS.md`, `BLOCKERS.md` | Decyzje agenta i rzeczy dla człowieka. |
| `scripts/agent-loop.sh` | Harness: preflight, iteracje, bramka na czystym HEAD, push, warunki stopu. |
| `scripts/verify.sh` + `verify-tasks*.txt` | Bramka jakości. Skrypt jest chroniony, a listy zadań Gradle agent może tylko rozszerzać. |
| `.claude/settings.json` | Uprawnienia. Dozwolone: gradle, commit, `stash push/apply`. Zabronione: push, reset, amend, `stash drop`, edycja harnessu, sekrety. |
| `.gitignore`, `settings.gradle.kts` | Startowe pliki, żeby pierwszy `./gradlew help` działał. |

## Wymagania

- **JDK 21** oraz **Android SDK** (cmdline-tools, najnowsza stabilna platforma i build-tools), z ustawionym `ANDROID_HOME`.
- **Gradle wrapper.**
  - Jeśli `gradle` jest w PATH, harness sam wygeneruje wrapper przy pierwszym starcie.
  - Jeśli nie ma: `sdk install gradle` albo `brew install gradle`, ewentualnie skopiuj `gradlew`, `gradlew.bat` i `gradle/wrapper/` z dowolnego świeżego projektu z Android Studio.
  - Agent nie tworzy wrappera sam, bo to pliki chronione.
- Ustawione `git config user.name` i `git config user.email`.
- **Claude Code** zalogowany i aktualny (`claude update`), z obsługą `--permission-mode auto` i `--permission-prompts none`.
- **macOS:** `brew install coreutils` (daje `gtimeout`). Bez tego iteracje nie mają limitu czasu.
- Opcjonalnie Node/npm, do Prism w T-040.
- Emulator nie jest potrzebny: testy UI idą na Robolectric + Roborazzi.

## Start

```bash
mkdir thelpy-android && cd thelpy-android
cp -r ../thelpy-agent-kit/. .
git init && git add -A && git commit -m "chore: agent kit"
git switch -c agent/mobile          # agent pracuje na branchu, main mergujesz sam po review
./scripts/agent-loop.sh
```

Zmienne środowiskowe:
- `MAX_ITER` (domyślnie 80), `MAX_TURNS` (250), `ITER_TIMEOUT` (5400 s).
- `MODEL`, `EFFORT`.
- `PAUSE_AT_MILESTONES` (1).
- `PUSH_BRANCH` (np. `agent/mobile`). Push robi skrypt, nie agent, i tylko dla zielonych iteracji.

**Bezpieczeństwo:**
- Tryb `auto` blokuje ryzykowne akcje klasyfikatorem, a `--permission-prompts none` odrzuca wszystko, co wymagałoby pytania.
- Najlepiej uruchamiać pętlę w osobnym kontenerze lub VM.
- `PERMISSION_ARGS=--dangerously-skip-permissions` używaj tylko w odizolowanym kontenerze bez Twoich kluczy.

## Jak działa iteracja

1. Agent czyta `PROGRESS.md`, `BLOCKERS.md` i wynik bramki dla HEAD, po czym wybiera pracę w tej kolejności:
   - naprawa czerwonego builda,
   - zadanie `in_progress`,
   - pierwsze `todo` w kolejności z PLAN, które ma spełnione zależności.
2. Implementuje zadanie razem z testami, odpala `verify.sh`, aktualizuje `PROGRESS.md` i `DECISIONS.md`, commituje i zapisuje status w `.agent/status`.
3. Harness robi resztę:
   - chowa niezacommitowane resztki do `git stash` (`harness-wip iter-N`), niczego nie kasuje;
   - sprawdza, czy agent nie ruszał harnessu ani nie usuwał wpisów z bramki;
   - odpala bramkę na czystym HEAD i ewentualnie pushuje.
4. Zadania, które w części wymagają człowieka (zegarek, urządzenie, backend), kończą się jako `done` z notką `needs-human: …` i wpisem w `BLOCKERS.md`, więc nie blokują reszty planu.

## Obserwowanie i sterowanie

- **Na żywo:** `tail -f .agent/loop.log`.
- **Postęp:** `docs/agent/PROGRESS.md`; **zmiany:** `git log --oneline`.
- **Logi iteracji:** `.agent/logs/iter-N.jsonl` (stream, przetrwa timeout) i `.err`.
- **Zatrzymanie po bieżącej iteracji:** `touch .agent/STOP`. Usuń ten plik przed ponownym startem.
- **Kiedy pętla sama staje:**
  - wszystko zrobione (sprawdzane z `PROGRESS.md`);
  - potrzebny człowiek;
  - milestone M3/M7/M8 — przejrzyj wtedy raport w `docs/agent/reports/`;
  - 3 czerwone bramki z rzędu;
  - 3 iteracje bez postępu;
  - 2 zablokowane zadania z rzędu (zwykle problem ze środowiskiem: SDK, sieć);
  - naruszenie chronionych plików.
- **Blokery:** rzeczy dla Ciebie są w `BLOCKERS.md`. Po rozwiązaniu oznacz blocker jako `resolved`, zmień zadanie w `PROGRESS.md` z `blocked` na `todo`, zacommituj i uruchom pętlę ponownie.
- **Stashe:** `git stash list` pokazuje odłożoną pracę. Agent ich nie usuwa; posprzątaj po milestone.
- **Zmiana zakresu:** edytuj `SPEC.md` albo `PLAN.md`, dodaj wiersz w `PROGRESS.md` i zacommituj.
- **Pojedyncza iteracja ręcznie:** `claude --permission-mode auto`, a potem „Wykonaj jedną iterację według docs/agent/LOOP.md”.

## Granice odpowiedzialności

Agent buduje wyłącznie aplikację na telefon.

- `:wear` (aplikacja na zegarek) i właściwy algorytm w `:core:sensing` należą do zespołu. Agent robi tylko:
  - interfejsy (`StressDetector`, `SensorBatchSink`),
  - symulator,
  - `NaiveStressDetector`,
  - odbiornik Data Layer,
  - runner testów „golden”.
- Żeby zegarek gadał z telefonem, aplikacja `:wear` musi mieć **ten sam `applicationId` (`pl.thelpy.app`) i ten sam klucz debug**. Szczegóły w B-002.
- Kontrakt `contracts/openapi.yaml`:
  - agent pisze go w T-010 i poprawia do T-023, jeśli generator albo fixtures wykażą błąd;
  - później zmiany idą przez zespół (B-001).

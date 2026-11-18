package pl.thelpy.core.designsystem.component

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme

// Samples of the T-015/T-016 components, used by the Roborazzi baselines, NoErrorColorTest and the T-017 catalog.

internal val WidgetCardSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("widget_card_empty", "Empty") {
            WidgetCard(
                icon = ThelpyIcons.Check,
                title = "Samopoczucie",
                meta = "Jeszcze bez oceny na dziś",
                state = WidgetCardState.Empty,
                actionLabel = "Oceń dzień",
            )
        },
        ShowcaseSample("widget_card_in_progress", "InProgress") {
            WidgetCard(
                icon = ThelpyIcons.Session,
                title = "Zadania na dziś",
                meta = "1 z 2",
                state = WidgetCardState.InProgress,
                actionLabel = "Zobacz zadania",
            ) {
                Text(
                    text = "Oddech 4-7-8 · 21:00",
                    style = ThelpyTheme.typography.body,
                    color = ThelpyTheme.colors.textPrimary,
                )
            }
        },
        ShowcaseSample("widget_card_done", "Done") {
            WidgetCard(
                icon = ThelpyIcons.Check,
                title = "Samopoczucie",
                meta = "Ocena zapisana o 21:10",
                state = WidgetCardState.Done,
                actionLabel = "Historia",
            )
        },
        ShowcaseSample("widget_card_learning", "Learning") {
            WidgetCard(
                icon = ThelpyIcons.Watch,
                title = "Momenty",
                meta = "Zegarek poznaje Twój spokój",
                state = WidgetCardState.Learning,
                actionLabel = "Oznacz moment",
            )
        },
    )

internal val SessionCardSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("session_card_locked", "Locked") {
            SessionCard(
                dateLabel = "czwartek, 5 marca",
                timeLabel = "17:00",
                relativeLabel = "za 3 dni",
                viewStatus = SessionViewStatus.Locked,
                therapistName = "Marta Wiśniewska",
            )
        },
        ShowcaseSample("session_card_today", "Today") {
            SessionCard(
                dateLabel = "czwartek, 5 marca",
                timeLabel = "17:00",
                relativeLabel = "dziś",
                viewStatus = SessionViewStatus.Today,
                therapistName = "Marta Wiśniewska",
            )
        },
    )

internal val MomentCardSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("moment_card_to_describe", "ToDescribe") {
            MomentCard(
                time = "08:47",
                source = MomentCardSource.Watch,
                status = MomentCardStatus.ToDescribe,
                series = SampleTensionSeries,
                onClick = {},
            )
        },
        ShowcaseSample("moment_card_described", "Described") {
            MomentCard(
                time = "14:32",
                source = MomentCardSource.Manual,
                status = MomentCardStatus.Described,
                note = "Spotkanie z mamą",
                onClick = {},
            )
        },
        ShowcaseSample("moment_card_for_session", "ForSession") {
            MomentCard(
                time = "09:12",
                source = MomentCardSource.Watch,
                status = MomentCardStatus.ForSession,
                series = SampleTensionSeries,
                note = "Telefon od szefa",
                feelings = listOf("niepokój", "złość"),
            )
        },
    )

internal val TaskItemSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("task_item_todo", "Todo") {
            TaskItem(
                title = "Oddech 4-7-8",
                recurrenceLabel = "Codziennie",
                reminderLabel = "21:00",
                state = TaskItemState.Todo,
                onToggle = {},
                onOpen = {},
            )
        },
        ShowcaseSample("task_item_done", "Done") {
            TaskItem(
                title = "Spacer bez telefonu",
                recurrenceLabel = "pn, śr, pt",
                state = TaskItemState.Done,
                onToggle = {},
            )
        },
        ShowcaseSample("task_item_waiting", "Waiting") {
            TaskItem(
                title = "Zapisz jedną sytuację, w której udało się powiedzieć „nie”",
                recurrenceLabel = "Do czwartku",
                state = TaskItemState.Waiting,
                onToggle = {},
            )
        },
    )

internal val HelplineRowSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("helpline_row_emphasized", "Emphasized") {
            HelplineRow(
                name = "Numer alarmowy",
                number = "112",
                availability = "Gdy zagrożone jest zdrowie lub życie",
                emphasized = true,
                onCall = {},
            )
        },
        ShowcaseSample("helpline_row_chat", "With chat") {
            HelplineRow(
                name = "Centrum Wsparcia dla Osób Dorosłych w Kryzysie Psychicznym",
                number = "800 70 22 22",
                availability = "Całodobowo",
                chatLabel = "centrumwsparcia.pl",
                onCall = {},
            )
        },
    )

internal val EmptyStateSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("empty_state_action", "With action") {
            EmptyState(
                title = "Nic tu jeszcze nie ma",
                body = "Zadania od terapeuty pojawią się tutaj.",
                actionLabel = "Wróć do Dziś",
            )
        },
        ShowcaseSample("empty_state_title", "Title only") { EmptyState(title = "Nic tu jeszcze nie ma") },
    )

internal val ThelpyBannerSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("banner_neutral", "Neutral") {
            ThelpyBanner(text = "Thelpy nie jest monitorowane i nie jest usługą ratunkową.")
        },
        ShowcaseSample("banner_privacy", "Privacy") {
            ThelpyBanner(
                text = "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.",
                tone = BannerTone.Privacy,
            )
        },
        ShowcaseSample("banner_learning", "Learning") {
            ThelpyBanner(
                title = "Pierwszy tydzień",
                text = "Przez 7 dni zegarek poznaje Twój spokój. Do tego czasu oznaczaj momenty ręcznie.",
                tone = BannerTone.Learning,
            )
        },
    )

internal val ThelpySnackbarSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("snackbar_action", "With action") {
            ThelpySnackbar(message = "Zapisano moment z 14:32", actionLabel = "Opisz")
        },
        ShowcaseSample("snackbar_message", "Message") { ThelpySnackbar(message = "Zapisano ocenę na dziś") },
    )

internal val ThelpyBottomSheetSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("bottom_sheet_content", "Content (without the modal window)") {
            ThelpyBottomSheetContent(
                title = "Dziś sesja o 17:00",
                subtitle = "Co zrobić z notesem?",
                // The sheet body scrolls itself: bound it so it also works inside a scrolling catalog page.
                modifier = Modifier.heightIn(max = SHEET_SAMPLE_MAX_HEIGHT),
                actions = {
                    ThelpyButton(text = "Pokaż w widoku sesji", onClick = {}, fullWidth = true)
                    ThelpyButton(
                        text = "Otworzę na sesji",
                        onClick = {},
                        variant = ThelpyButtonVariant.Tonal,
                        fullWidth = true,
                    )
                },
            ) {
                ThelpyBanner(
                    text = "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.",
                    tone = BannerTone.Privacy,
                )
            }
        },
    )

/** Every state of the T-015 content components; one Roborazzi baseline per entry. */
internal val ContentSamples: List<ShowcaseSample> =
    WidgetCardSamples + SessionCardSamples + MomentCardSamples + TaskItemSamples + HelplineRowSamples +
        EmptyStateSamples + ThelpyBannerSamples + ThelpySnackbarSamples + ThelpyBottomSheetSamples

internal val TensionChartSamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("tension_chart_axis", "Axis and marker") {
            TensionChart(series = SampleTensionSeries, markerIndex = 15, timeLabel = "14:32")
        },
        ShowcaseSample("tension_chart_muted", "Muted minutes (wrist moved)") {
            TensionChart(
                series = SampleTensionSeries,
                muted = SampleMutedTension,
                markerIndex = 15,
                timeLabel = "14:32",
            )
        },
        ShowcaseSample("tension_chart_compact", "Compact (no axis)") {
            TensionChart(series = SampleTensionSeries, markerIndex = 15, showAxis = false)
        },
        ShowcaseSample("tension_chart_extremes", "Extremes, no marker") {
            TensionChart(series = List(31) { if (it % 2 == 0) 0f else 1f })
        },
        ShowcaseSample("tension_chart_empty", "No data") { TensionChart(series = emptyList()) },
    )

internal val MoodHistorySamples: List<ShowcaseSample> =
    listOf(
        ShowcaseSample("mood_history_week", "Week") { MoodHistory(days = SampleWeekMoods) },
        ShowcaseSample("mood_history_month", "Month") {
            MoodHistory(days = SampleMonthMoods, mode = MoodHistoryMode.Month)
        },
        ShowcaseSample("mood_history_faces", "All faces") {
            MoodHistory(days = (1..5).map { DayMood(label = it.toString(), face = it) } + DayMood("–", null))
        },
        ShowcaseSample("mood_history_sessions", "Week with a visit (D-097)") {
            MoodHistory(days = SampleWeekMoodsWithSession)
        },
        ShowcaseSample("mood_calendar_days", "Calendar days and legend (D-097)") { MoodCalendarShowcase() },
    )

/** Every T-016 data viz sample; one Roborazzi baseline per entry. */
internal val DataVizSamples: List<ShowcaseSample> = TensionChartSamples + MoodHistorySamples

private val SHEET_SAMPLE_MAX_HEIGHT = 720.dp

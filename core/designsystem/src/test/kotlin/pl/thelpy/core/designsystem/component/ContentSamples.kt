package pl.thelpy.core.designsystem.component

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Every state of the T-015 content components, keyed by screenshot name (fixture persona P-27 data only). */
internal val ContentSamples: List<Pair<String, @Composable () -> Unit>> =
    listOf(
        "widget_card_empty" to {
            WidgetCard(
                icon = ContentIcons.Check,
                title = "Samopoczucie",
                meta = "Jeszcze bez oceny na dziś",
                state = WidgetCardState.Empty,
                actionLabel = "Oceń dzień",
            )
        },
        "widget_card_in_progress" to {
            WidgetCard(
                icon = ContentIcons.Session,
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
        "widget_card_done" to {
            WidgetCard(
                icon = ContentIcons.Check,
                title = "Samopoczucie",
                meta = "Ocena zapisana o 21:10",
                state = WidgetCardState.Done,
                actionLabel = "Historia",
            )
        },
        "widget_card_learning" to {
            WidgetCard(
                icon = ContentIcons.Watch,
                title = "Momenty",
                meta = "Zegarek poznaje Twój spokój",
                state = WidgetCardState.Learning,
                actionLabel = "Oznacz moment",
            )
        },
        "session_card_locked" to {
            SessionCard(
                dateLabel = "czwartek, 5 marca",
                timeLabel = "17:00",
                relativeLabel = "za 3 dni",
                viewStatus = SessionViewStatus.Locked,
                therapistName = "Marta Wiśniewska",
            )
        },
        "session_card_today" to {
            SessionCard(
                dateLabel = "czwartek, 5 marca",
                timeLabel = "17:00",
                relativeLabel = "dziś",
                viewStatus = SessionViewStatus.Today,
                therapistName = "Marta Wiśniewska",
            )
        },
        "moment_card_to_describe" to {
            MomentCard(
                time = "08:47",
                source = MomentCardSource.Watch,
                status = MomentCardStatus.ToDescribe,
                series = SampleTensionSeries,
                onClick = {},
            )
        },
        "moment_card_described" to {
            MomentCard(
                time = "14:32",
                source = MomentCardSource.Manual,
                status = MomentCardStatus.Described,
                note = "Spotkanie z mamą",
                onClick = {},
            )
        },
        "moment_card_for_session" to {
            MomentCard(
                time = "09:12",
                source = MomentCardSource.Watch,
                status = MomentCardStatus.ForSession,
                series = SampleTensionSeries,
                note = "Telefon od szefa",
                feelings = listOf("niepokój", "złość"),
            )
        },
        "task_item_todo" to {
            TaskItem(
                title = "Oddech 4-7-8",
                recurrenceLabel = "Codziennie",
                reminderLabel = "21:00",
                state = TaskItemState.Todo,
                onToggle = {},
                onOpen = {},
            )
        },
        "task_item_done" to {
            TaskItem(
                title = "Spacer bez telefonu",
                recurrenceLabel = "pn, śr, pt",
                state = TaskItemState.Done,
                onToggle = {},
            )
        },
        "task_item_waiting" to {
            TaskItem(
                title = "Zapisz jedną sytuację, w której udało się powiedzieć „nie”",
                recurrenceLabel = "Do czwartku",
                state = TaskItemState.Waiting,
                onToggle = {},
            )
        },
        "helpline_row_emphasized" to {
            HelplineRow(
                name = "Numer alarmowy",
                number = "112",
                availability = "Gdy zagrożone jest zdrowie lub życie",
                emphasized = true,
                onCall = {},
            )
        },
        "helpline_row_chat" to {
            HelplineRow(
                name = "Centrum Wsparcia dla Osób Dorosłych w Kryzysie Psychicznym",
                number = "800 70 22 22",
                availability = "Całodobowo",
                chatLabel = "centrumwsparcia.pl",
                onCall = {},
            )
        },
        "empty_state_action" to {
            EmptyState(
                title = "Nic tu jeszcze nie ma",
                body = "Zadania od terapeuty pojawią się tutaj.",
                actionLabel = "Wróć do Dziś",
            )
        },
        "empty_state_title" to { EmptyState(title = "Nic tu jeszcze nie ma") },
        "banner_neutral" to { ThelpyBanner(text = "Thelpy nie jest monitorowane i nie jest usługą ratunkową.") },
        "banner_privacy" to {
            ThelpyBanner(
                text = "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.",
                tone = BannerTone.Privacy,
            )
        },
        "banner_learning" to {
            ThelpyBanner(
                title = "Pierwszy tydzień",
                text = "Przez 7 dni zegarek poznaje Twój spokój. Do tego czasu oznaczaj momenty ręcznie.",
                tone = BannerTone.Learning,
            )
        },
        "snackbar_action" to { ThelpySnackbar(message = "Zapisano moment z 14:32", actionLabel = "Opisz") },
        "snackbar_message" to { ThelpySnackbar(message = "Zapisano ocenę na dziś") },
        "bottom_sheet_content" to {
            ThelpyBottomSheetContent(
                title = "Dziś sesja o 17:00",
                subtitle = "Co zrobić z notesem?",
                actions = {
                    CardActionButton(text = "Pokaż w widoku sesji", onClick = {})
                    CardActionButton(text = "Otworzę na sesji", onClick = {})
                },
            ) {
                ThelpyBanner(
                    text = "Tylko dla Ciebie — terapeuta nie widzi notatki w tygodniu.",
                    tone = BannerTone.Privacy,
                )
            }
        },
    )

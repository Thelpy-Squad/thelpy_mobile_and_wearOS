package pl.thelpy.feature.today

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.thelpy.core.designsystem.component.BannerTone
import pl.thelpy.core.designsystem.component.EmptyState
import pl.thelpy.core.designsystem.component.SessionCard
import pl.thelpy.core.designsystem.component.SessionViewStatus
import pl.thelpy.core.designsystem.component.ThelpyBanner
import pl.thelpy.core.designsystem.component.ThelpyButton
import pl.thelpy.core.designsystem.component.ThelpyButtonVariant
import pl.thelpy.core.designsystem.component.ThelpySnackbarHost
import pl.thelpy.core.designsystem.component.ThelpyTopBar
import pl.thelpy.core.designsystem.component.WidgetCard
import pl.thelpy.core.designsystem.component.WidgetCardState
import pl.thelpy.core.designsystem.icon.ThelpyIcons
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * P10 Dziś with the P20 snackbar (moment marked → "Opisz" opens [onDescribeMoment]) and the P32 banner state.
 * Every other exit leaves the feature through a callback.
 */
@Composable
@Suppress("LongParameterList") // One callback per exit to another feature.
internal fun TodayRoute(
    onOpenHelp: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenRating: () -> Unit,
    onOpenMoments: () -> Unit,
    onOpenTherapy: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenCalendar: () -> Unit,
    onDescribeMoment: (momentId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TodayViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val describe by rememberUpdatedState(onDescribeMoment)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is TodayEffect.MomentMarked -> {
                    launch {
                        val result =
                            snackbarHostState.showSnackbar(
                                message = resources.getString(R.string.today_moment_saved, formatTime(effect.time)),
                                actionLabel = resources.getString(R.string.today_moment_describe),
                                duration = SnackbarDuration.Long,
                            )
                        if (result == SnackbarResult.ActionPerformed) describe(effect.momentId)
                    }
                }

                TodayEffect.MarkMomentFailed -> {
                    launch { snackbarHostState.showSnackbar(resources.getString(R.string.today_moment_failed)) }
                }
            }
        }
    }
    TodayScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onEvent = { event ->
            when (event) {
                TodayEvent.OpenHelp -> onOpenHelp()
                TodayEvent.OpenProfile -> onOpenProfile()
                TodayEvent.OpenRating -> onOpenRating()
                TodayEvent.OpenMoments -> onOpenMoments()
                TodayEvent.OpenTherapy -> onOpenTherapy()
                TodayEvent.OpenNotes -> onOpenNotes()
                TodayEvent.OpenCalendar -> onOpenCalendar()
                TodayEvent.MarkMoment, TodayEvent.Retry -> viewModel.onEvent(event)
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun TodayScreen(
    state: TodayUiState,
    onEvent: (TodayEvent) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Column(modifier = modifier.fillMaxSize().background(ThelpyTheme.colors.background)) {
        ThelpyTopBar(
            title = stringResource(R.string.today_title),
            large = true,
            onHelp = { onEvent(TodayEvent.OpenHelp) },
            onProfile = { onEvent(TodayEvent.OpenProfile) },
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state) {
                TodayUiState.Loading -> Unit
                TodayUiState.Error -> TodayError(onRetry = { onEvent(TodayEvent.Retry) })
                is TodayUiState.Content -> TodayContent(content = state, onEvent = onEvent)
            }
            ThelpySnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(ThelpyTheme.spacing.s),
            )
        }
    }
}

@Composable
private fun TodayError(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = ThelpyTheme.spacing.screenHorizontal, vertical = ThelpyTheme.spacing.xl),
    ) {
        // One announced unit: TalkBack reads the message when it appears (the retry button stays separate).
        EmptyState(
            title = stringResource(R.string.today_error),
            actionLabel = stringResource(R.string.today_retry),
            onAction = onRetry,
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun TodayContent(
    content: TodayUiState.Content,
    onEvent: (TodayEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(
                    start = ThelpyTheme.spacing.screenHorizontal,
                    end = ThelpyTheme.spacing.screenHorizontal,
                    top = ThelpyTheme.spacing.s,
                    bottom = ThelpyTheme.spacing.section,
                ),
        verticalArrangement = Arrangement.spacedBy(ThelpyTheme.spacing.cardGap),
    ) {
        Text(
            text =
                stringResource(
                    if (content.greeting ==
                        TodayGreeting.Day
                    ) {
                        R.string.today_greeting_day
                    } else {
                        R.string.today_greeting_evening
                    },
                ),
            style = ThelpyTheme.typography.display,
            color = ThelpyTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() }.padding(bottom = ThelpyTheme.spacing.s),
        )
        if (content.therapyEnded) {
            ThelpyBanner(text = stringResource(R.string.today_therapy_ended), tone = BannerTone.Neutral)
        }
        if (content.learning) {
            ThelpyBanner(text = stringResource(R.string.today_learning_banner), tone = BannerTone.Learning)
        }
        content.session?.let { session -> TodaySessionCard(session) }
        if (content.cards.isEmpty()) {
            EmptyState(title = stringResource(R.string.today_no_widgets))
        }
        val actions = !content.therapyEnded
        content.cards.forEach { card ->
            when (card) {
                is TodayCard.Rating -> {
                    RatingCard(card, onEvent.takeIf { actions })
                    // Read-only calendar (D-097): it stays reachable after the therapy ended.
                    if (content.week.isNotEmpty()) CalendarCard(content.week, onEvent)
                }

                is TodayCard.Moments -> {
                    MomentsCard(card, onEvent.takeIf { actions })
                }

                is TodayCard.Tasks -> {
                    TasksCard(card, onEvent.takeIf { actions })
                }

                is TodayCard.Notes -> {
                    NotesCard(card, onEvent.takeIf { actions })
                }
            }
        }
        if (content.canMarkMoment) {
            ThelpyButton(
                text = stringResource(R.string.today_mark_moment),
                onClick = { onEvent(TodayEvent.MarkMoment) },
                variant = ThelpyButtonVariant.Tonal,
                icon = ThelpyIcons.Manual,
                fullWidth = true,
                modifier = Modifier.padding(top = ThelpyTheme.spacing.s),
            )
        }
    }
}

@Composable
private fun TodaySessionCard(
    session: TodaySession,
    modifier: Modifier = Modifier,
) {
    val relative =
        when (session.daysUntil) {
            0L -> {
                stringResource(R.string.today_session_today)
            }

            1L -> {
                stringResource(R.string.today_session_tomorrow)
            }

            else -> {
                polishPluralStringResource(
                    R.plurals.today_session_in_days,
                    session.daysUntil.toInt(),
                    session.daysUntil,
                )
            }
        }
    SessionCard(
        dateLabel = formatSessionDate(session.date),
        timeLabel = formatTime(session.time),
        relativeLabel = relative,
        viewStatus = if (session.viewToday) SessionViewStatus.Today else SessionViewStatus.Locked,
        therapistName = session.therapistName,
        modifier = modifier,
    )
}

@Composable
private fun RatingCard(
    card: TodayCard.Rating,
    onEvent: ((TodayEvent) -> Unit)?,
) {
    val face = card.face
    WidgetCard(
        icon = ThelpyIcons.Today,
        title = stringResource(R.string.today_rating_title),
        state = if (face == null) WidgetCardState.Empty else WidgetCardState.Done,
        meta =
            if (face == null) {
                stringResource(R.string.today_rating_empty)
            } else {
                stringResource(R.string.today_rating_done, stringResource(faceLabel(face)))
            },
        actionLabel =
            onEvent?.let {
                stringResource(if (face == null) R.string.today_rating_action else R.string.today_rating_action_edit)
            },
        onAction = { onEvent?.invoke(TodayEvent.OpenRating) },
    )
}

@Composable
private fun MomentsCard(
    card: TodayCard.Moments,
    onEvent: ((TodayEvent) -> Unit)?,
) {
    WidgetCard(
        icon = ThelpyIcons.Moment,
        title = stringResource(R.string.today_moments_title),
        state =
            when {
                card.learning -> WidgetCardState.Learning
                card.toDescribe > 0 -> WidgetCardState.InProgress
                else -> WidgetCardState.Empty
            },
        meta =
            when {
                card.toDescribe > 0 -> {
                    polishPluralStringResource(R.plurals.today_moments_to_describe, card.toDescribe, card.toDescribe)
                }

                card.learning -> {
                    stringResource(R.string.today_moments_learning)
                }

                else -> {
                    stringResource(R.string.today_moments_none)
                }
            },
        actionLabel = onEvent?.let { stringResource(R.string.today_moments_action) },
        onAction = { onEvent?.invoke(TodayEvent.OpenMoments) },
    )
}

@Composable
private fun TasksCard(
    card: TodayCard.Tasks,
    onEvent: ((TodayEvent) -> Unit)?,
) {
    WidgetCard(
        icon = ThelpyIcons.Therapy,
        title = stringResource(R.string.today_tasks_title),
        state =
            when {
                card.total > 0 && card.done == card.total -> WidgetCardState.Done
                card.done > 0 -> WidgetCardState.InProgress
                else -> WidgetCardState.Empty
            },
        meta =
            if (card.total == 0) {
                stringResource(R.string.today_tasks_none)
            } else {
                stringResource(R.string.today_tasks_progress, card.done, card.total)
            },
        actionLabel = onEvent?.let { stringResource(R.string.today_tasks_action) },
        onAction = { onEvent?.invoke(TodayEvent.OpenTherapy) },
    )
}

@Composable
private fun NotesCard(
    card: TodayCard.Notes,
    onEvent: ((TodayEvent) -> Unit)?,
) {
    val snippet = card.snippet
    WidgetCard(
        icon = ThelpyIcons.Notes,
        title = stringResource(R.string.today_notes_title),
        state = if (snippet == null) WidgetCardState.Empty else WidgetCardState.InProgress,
        meta = stringResource(if (snippet == null) R.string.today_notes_empty else R.string.today_notes_private),
        actionLabel = onEvent?.let { stringResource(R.string.today_notes_action) },
        onAction = { onEvent?.invoke(TodayEvent.OpenNotes) },
        content =
            snippet?.let {
                {
                    Text(
                        text = it,
                        style = ThelpyTheme.typography.body,
                        color = ThelpyTheme.colors.textPrimary,
                        maxLines = SNIPPET_MAX_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
    )
}

private const val SNIPPET_MAX_LINES = 3

/** Labels of faces 1 (Bardzo trudny) … 5 (Dobry), as in the rating flow. */
private val FACE_LABELS =
    listOf(
        R.string.today_face_1,
        R.string.today_face_2,
        R.string.today_face_3,
        R.string.today_face_4,
        R.string.today_face_5,
    )

private fun faceLabel(face: Int): Int = FACE_LABELS[(face - 1).coerceIn(FACE_LABELS.indices)]

@Preview(name = "light")
@Preview(name = "dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "font 2x", fontScale = 2f)
@Composable
private fun TodayScreenPreview() {
    ThelpyTheme {
        TodayScreen(state = TodayPreviewData.noRating, onEvent = {})
    }
}

@Preview(name = "therapy ended")
@Composable
private fun TodayScreenEndedPreview() {
    ThelpyTheme {
        TodayScreen(state = TodayPreviewData.therapyEnded, onEvent = {})
    }
}

/** Sample states for previews and screenshot tests (persona P-27, SPEC §9.2). */
internal object TodayPreviewData {
    private val session =
        TodaySession(
            date = LocalDate.of(2026, 3, 5),
            time = LocalTime.of(17, 0),
            daysUntil = 3,
            viewToday = false,
            therapistName = "Marta Wiśniewska",
        )

    private val monday: LocalDate = LocalDate.of(2026, 3, 2)

    /** Monday 2 March 2026 … Sunday 8 March; the session on Thursday; [todayFace] on Monday (today). */
    private fun week(todayFace: Int?): List<TodayWeekDay> =
        DayOfWeek.entries.map { day ->
            TodayWeekDay(
                date = monday.with(day),
                face = todayFace.takeIf { day == DayOfWeek.MONDAY },
                session = day == DayOfWeek.THURSDAY,
            )
        }

    val noRating: TodayUiState.Content =
        TodayUiState.Content(
            greeting = TodayGreeting.Day,
            session = session,
            therapyEnded = false,
            learning = false,
            cards =
                listOf(
                    TodayCard.Rating(face = null),
                    TodayCard.Moments(toDescribe = 2, learning = false),
                    TodayCard.Tasks(done = 1, total = 3),
                    TodayCard.Notes(snippet = "Trudna rozmowa w pracy, ale udało się powiedzieć, czego potrzebuję."),
                ),
            canMarkMoment = true,
            week = week(todayFace = null),
        )

    val rated: TodayUiState.Content =
        noRating.copy(
            greeting = TodayGreeting.Evening,
            week = week(todayFace = 4),
            cards =
                listOf(
                    TodayCard.Rating(face = 4),
                    TodayCard.Moments(toDescribe = 0, learning = false),
                    TodayCard.Tasks(done = 3, total = 3),
                    TodayCard.Notes(snippet = null),
                ),
        )

    val learning: TodayUiState.Content =
        noRating.copy(
            learning = true,
            cards =
                listOf(
                    TodayCard.Rating(face = null),
                    TodayCard.Moments(toDescribe = 0, learning = true),
                    TodayCard.Tasks(done = 0, total = 2),
                    TodayCard.Notes(snippet = null),
                ),
        )

    val singleWidget: TodayUiState.Content =
        noRating.copy(cards = listOf(TodayCard.Rating(face = null)), canMarkMoment = false)

    val sessionDay: TodayUiState.Content =
        noRating.copy(session = session.copy(date = LocalDate.of(2026, 3, 5), daysUntil = 0, viewToday = true))

    val therapyEnded: TodayUiState.Content =
        noRating.copy(
            session = null,
            therapyEnded = true,
            canMarkMoment = false,
            week = week(todayFace = 3).map { it.copy(session = false) },
            cards =
                listOf(
                    TodayCard.Rating(face = 3),
                    TodayCard.Moments(toDescribe = 1, learning = false),
                    TodayCard.Tasks(done = 0, total = 0),
                    TodayCard.Notes(snippet = "Co chcę zabrać ze sobą z terapii."),
                ),
        )
}

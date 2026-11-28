package pl.thelpy.app.debug.model

import pl.thelpy.core.notifications.ThelpyNotifier
import javax.inject.Inject

/** Posts the survey notification; a seam over `ThelpyNotifier` so the MODEL prompt decision is tested on the JVM. */
internal interface SurveyPromptPoster {
    /** The system allows us to post (permission, notifications not blocked). */
    fun canPost(): Boolean

    /** Shows the "Jak się teraz czujesz?" notification for the survey row [surveyId]. */
    fun showSurveyPrompt(surveyId: String)
}

/** The app's poster: the same survey notification the RANDOM and MODEL prompts share. */
internal class NotifierSurveyPromptPoster
    @Inject
    constructor(
        private val notifier: ThelpyNotifier,
    ) : SurveyPromptPoster {
        override fun canPost(): Boolean = notifier.canPost()

        override fun showSurveyPrompt(surveyId: String) {
            notifier.showSurveyPrompt(surveyId)
        }
    }

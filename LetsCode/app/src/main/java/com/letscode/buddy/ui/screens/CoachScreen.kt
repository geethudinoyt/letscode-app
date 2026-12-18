package com.letscode.buddy.ui.screens

import androidx.compose.runtime.Composable
import com.letscode.buddy.ui.AppViewModel
import com.letscode.buddy.ui.HqRoutes

/** Routes every full-screen coach/HQ destination. */
@Composable
fun CoachScreen(
    route: String,
    appVm: AppViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    onOpenPlan: () -> Unit = {},
    onAskBuddy: (String) -> Unit = {},
) {
    when (route) {
        HqRoutes.MVP -> MvpCoachScreen(appVm, onBack)
        HqRoutes.REALISTIC -> RealisticCoachScreen(appVm, onBack)
        HqRoutes.PITCH -> PitchCoachScreen(appVm, onBack)
        HqRoutes.README -> ReadmeCoachScreen(appVm, onBack)
        HqRoutes.STUCK -> StuckCoachScreen(
            appVm = appVm,
            onBack = onBack,
            onOpenHelp = { onNavigate(HqRoutes.HELP) },
            onOpenProgress = { onNavigate(HqRoutes.PROGRESS) },
        )
        HqRoutes.PROGRESS -> ProgressMirrorScreen(
            appVm = appVm,
            onBack = onBack,
            onOpenPitch = { onNavigate(HqRoutes.PITCH) },
            onOpenSubmission = { onNavigate(HqRoutes.SUBMISSION) },
        )
        HqRoutes.PANIC -> PanicModeScreen(appVm = appVm, onBack = onBack, onNavigate = onNavigate)
        HqRoutes.GUIDE -> EventGuideScreen(appVm = appVm, onBack = onBack, onAskBuddy = onAskBuddy)
        HqRoutes.COURSES -> CrashCoursesScreen(appVm = appVm, onBack = onBack)
        HqRoutes.FINDER -> TeamFinderScreen(appVm = appVm, onBack = onBack)
        HqRoutes.FIRST30 -> First30Screen(
            appVm = appVm,
            onBack = onBack,
            onOpenPlan = onOpenPlan,
            onOpenGuide = { onNavigate(HqRoutes.GUIDE) },
        )
        else -> onBack()
    }
}

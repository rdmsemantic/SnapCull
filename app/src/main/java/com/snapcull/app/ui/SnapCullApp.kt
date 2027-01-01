package com.snapcull.app.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.snapcull.app.domain.DECK_DATE
import com.snapcull.app.domain.DECK_FOLDERS
import com.snapcull.app.domain.DECK_TYPE
import com.snapcull.app.ui.dates.DatesScreen
import com.snapcull.app.ui.decks.DecksScreen
import com.snapcull.app.ui.folders.FoldersScreen
import com.snapcull.app.ui.onboarding.OnboardingScreen
import com.snapcull.app.ui.review.ReviewScreen
import com.snapcull.app.ui.settings.SettingsScreen
import com.snapcull.app.ui.stats.StatsScreen
import com.snapcull.app.ui.swipe.SwipeScreen
import com.snapcull.app.ui.types.TypesScreen

object Routes {
    const val ONBOARDING = "onboarding"
    const val DECKS = "decks"
    const val SWIPE = "swipe/{deckId}"
    const val REVIEW = "review"
    const val SETTINGS = "settings"
    const val DATES = "dates"
    const val TYPES = "types"
    const val FOLDERS = "folders"
    const val STATS = "stats"

    fun swipe(deckId: String) = "swipe/$deckId"
}

@Composable
fun SnapCullApp() {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = Routes.ONBOARDING) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onDone = {
                    navController.navigate(Routes.DECKS) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.DECKS) {
            DecksScreen(
                onOpenDeck = { deckId ->
                    when (deckId) {
                        DECK_DATE -> navController.navigate(Routes.DATES)
                        DECK_TYPE -> navController.navigate(Routes.TYPES)
                        DECK_FOLDERS -> navController.navigate(Routes.FOLDERS)
                        else -> navController.navigate(Routes.swipe(deckId))
                    }
                },
                onOpenReview = { navController.navigate(Routes.REVIEW) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenStats = { navController.navigate(Routes.STATS) },
            )
        }
        composable(Routes.DATES) {
            DatesScreen(
                onBack = { navController.popBackStack() },
                onOpenMonth = { monthId -> navController.navigate(Routes.swipe(monthId)) },
            )
        }
        composable(Routes.TYPES) {
            TypesScreen(
                onBack = { navController.popBackStack() },
                onOpenCategory = { categoryId -> navController.navigate(Routes.swipe(categoryId)) },
            )
        }
        composable(Routes.FOLDERS) {
            FoldersScreen(
                onBack = { navController.popBackStack() },
                onOpenFolder = { folderId -> navController.navigate(Routes.swipe(folderId)) },
            )
        }
        composable(Routes.SWIPE) { backStackEntry ->
            val deckId = backStackEntry.arguments?.getString("deckId").orEmpty()
            SwipeScreen(
                deckId = deckId,
                onBack = { navController.popBackStack() },
                onOpenReview = { navController.navigate(Routes.REVIEW) },
            )
        }
        composable(Routes.REVIEW) {
            ReviewScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onOpenStats = { navController.navigate(Routes.STATS) },
            )
        }
        composable(Routes.STATS) {
            StatsScreen(onBack = { navController.popBackStack() })
        }
    }
}

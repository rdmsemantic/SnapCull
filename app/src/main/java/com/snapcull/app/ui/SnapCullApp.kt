package com.snapcull.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.StateFlow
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
fun SnapCullApp(
    pendingDeck: StateFlow<String?>? = null,
    onPendingDeckConsumed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val pending by (pendingDeck ?: emptyDeckFlow).collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    // Si se llega desde una notificación de "análisis completado", abrir el mazo al estar en Mazos.
    LaunchedEffect(currentRoute, pending) {
        val target = pending
        if (currentRoute == Routes.DECKS && target != null) {
            onPendingDeckConsumed()
            when (target) {
                com.snapcull.app.domain.DECK_TYPE -> navController.navigate(Routes.TYPES)
                com.snapcull.app.domain.DECK_DATE -> navController.navigate(Routes.DATES)
                com.snapcull.app.domain.DECK_FOLDERS -> navController.navigate(Routes.FOLDERS)
                else -> navController.navigate(Routes.swipe(target))
            }
        }
    }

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

private val emptyDeckFlow = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

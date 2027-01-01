package com.vap.scorecounter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.vap.scorecounter.ui.games.GameListScreen
import com.vap.scorecounter.ui.games.GameListViewModel
import com.vap.scorecounter.ui.counter.ScoreCounterScreen
import com.vap.scorecounter.ui.counter.ScoreCounterViewModel
import com.vap.scorecounter.ui.history.HistoryDetailScreen
import com.vap.scorecounter.ui.history.HistoryDetailViewModel
import com.vap.scorecounter.ui.history.HistoryScreen
import com.vap.scorecounter.ui.history.HistoryViewModel
import com.vap.scorecounter.ui.setup.GameSetupScreen
import com.vap.scorecounter.ui.setup.GameSetupViewModel
import com.vap.scorecounter.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                val container = (LocalContext.current.applicationContext as ScoreCounterApplication).container
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "games") {
                    composable("games") {
                        val viewModel: GameListViewModel = viewModel(
                            factory = viewModelFactory {
                                initializer {
                                    GameListViewModel(
                                        container.gameRepository,
                                        container.gamesBackupRepository
                                    )
                                }
                            }
                        )
                        GameListScreen(
                            viewModel = viewModel,
                            onGameClick = { id -> navController.navigate("setup/$id") },
                            onHistoryClick = { id -> navController.navigate("history/$id") }
                        )
                    }
                    composable("setup/{gameId}") { entry ->
                        val gameId = entry.arguments?.getString("gameId")?.toLongOrNull() ?: 0L
                        val viewModel: GameSetupViewModel = viewModel(
                            factory = viewModelFactory {
                                initializer {
                                    GameSetupViewModel(
                                        gameId = gameId,
                                        gameRepository = container.gameRepository,
                                        gamePlayerRepository = container.gamePlayerRepository,
                                        settingsRepository = container.settingsRepository,
                                        gamesBackupRepository = container.gamesBackupRepository
                                    )
                                }
                            }
                        )
                        GameSetupScreen(
                            viewModel = viewModel,
                            avatarRepository = container.avatarRepository,
                            onBack = { navController.popBackStack() },
                            onHistory = { navController.navigate("history/$gameId") },
                            onStarted = { id ->
                                // setup остаётся в стеке: back со счёта должен
                                // возвращать в меню этой игры, а не в список игр.
                                navController.navigate("counter/$id")
                            }
                        )
                    }
                    composable("counter/{gameId}") { entry ->
                        val gameId = entry.arguments?.getString("gameId")?.toLongOrNull() ?: 0L
                        val viewModel: ScoreCounterViewModel = viewModel(
                            factory = viewModelFactory {
                                initializer {
                                    ScoreCounterViewModel(
                                        gameId = gameId,
                                        gameRepository = container.gameRepository,
                                        gamePlayerRepository = container.gamePlayerRepository,
                                        settingsRepository = container.settingsRepository
                                    )
                                }
                            }
                        )
                        ScoreCounterScreen(
                            viewModel = viewModel,
                            avatarRepository = container.avatarRepository,
                            onBack = { navController.popBackStack() },
                            onFinished = {
                                navController.popBackStack("games", inclusive = false)
                            },
                            onHistory = { navController.navigate("history/$gameId") }
                        )
                    }
                    composable("history/{gameId}") { entry ->
                        val gameId = entry.arguments?.getString("gameId")?.toLongOrNull() ?: 0L
                        val viewModel: HistoryViewModel = viewModel(
                            factory = viewModelFactory {
                                initializer {
                                    HistoryViewModel(
                                        gameId = gameId,
                                        historyRepository = container.historyRepository,
                                        gamePlayerRepository = container.gamePlayerRepository
                                    )
                                }
                            }
                        )
                        HistoryScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onOpenRecord = { id -> navController.navigate("history/detail/$id") }
                        )
                    }
                    composable("history/detail/{historyId}") { entry ->
                        val historyId = entry.arguments?.getString("historyId")?.toLongOrNull() ?: 0L
                        val viewModel: HistoryDetailViewModel = viewModel(
                            factory = viewModelFactory {
                                initializer {
                                    HistoryDetailViewModel(
                                        historyId = historyId,
                                        historyRepository = container.historyRepository,
                                        gamePlayerRepository = container.gamePlayerRepository
                                    )
                                }
                            }
                        )
                        HistoryDetailScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

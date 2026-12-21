package dev.sergi.loteria.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.sergi.loteria.AppContainer
import dev.sergi.loteria.ui.decimos.DecimoEditScreen
import dev.sergi.loteria.ui.decimos.DecimoEditViewModel
import dev.sergi.loteria.ui.decimos.DecimosScreen
import dev.sergi.loteria.ui.decimos.DecimosViewModel
import dev.sergi.loteria.ui.simulation.SimulationScreen
import dev.sergi.loteria.ui.simulation.SimulationViewModel

object Routes {
    const val DECIMOS = "decimos"
    const val DECIMO_EDIT = "decimo_edit/{decimoId}"
    const val SIMULATION = "simulacion"
    const val ARG_DECIMO_ID = "decimoId"

    fun editDecimo(id: Long): String = "decimo_edit/$id"
}

@Composable
fun LoteriaApp(container: AppContainer) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = Routes.DECIMOS,
    ) {
        composable(Routes.DECIMOS) {
            val viewModel: DecimosViewModel = viewModel(
                factory = DecimosViewModel.factory(
                    repository = container.decimoRepository,
                    snapshotStore = container.snapshotStore,
                    orchestrator = container.resultsOrchestrator,
                    drawYear = AppContainer.DRAW_YEAR,
                ),
            )
            DecimosScreen(
                viewModel = viewModel,
                onAdd = { navController.navigate(Routes.editDecimo(NEW_DECIMO_ID)) },
                onEdit = { decimo -> navController.navigate(Routes.editDecimo(decimo.id)) },
                onSimulation = { navController.navigate(Routes.SIMULATION) },
            )
        }

        composable(
            route = Routes.DECIMO_EDIT,
            arguments = listOf(
                navArgument(Routes.ARG_DECIMO_ID) { type = NavType.LongType },
            ),
        ) { backStackEntry ->
            val decimoId = backStackEntry.arguments?.getLong(Routes.ARG_DECIMO_ID) ?: NEW_DECIMO_ID
            val viewModel: DecimoEditViewModel = viewModel(
                factory = DecimoEditViewModel.factory(
                    repository = container.decimoRepository,
                    decimoId = if (decimoId > 0L) decimoId else null,
                    clock = container.clock,
                ),
            )
            DecimoEditScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onDone = { navController.popBackStack() },
            )
        }

        composable(Routes.SIMULATION) {
            val viewModel: SimulationViewModel = viewModel(
                factory = SimulationViewModel.factory(
                    decimoRepository = container.decimoRepository,
                    engine = container.simulationEngine,
                    fixture = container.simulationFixture,
                    runIdFactory = container::newRunId,
                ),
            )
            SimulationScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

private const val NEW_DECIMO_ID = -1L

package com.chesscoachy.nav

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.chesscoachy.funnel.FunnelScreen
import com.chesscoachy.home.HomeScreen
import com.chesscoachy.home.ProgressScreen
import com.chesscoachy.learn.LessonScreen
import com.chesscoachy.learn.PathScreen
import com.chesscoachy.method.MethodScreen
import com.chesscoachy.review.DailyScreen
import com.chesscoachy.review.ReviewScreen
import com.chesscoachy.scan.ScanScreen
import com.chesscoachy.settings.SettingsScreen
import com.chesscoachy.structures.StructureLessonScreen
import com.chesscoachy.structures.StructuresScreen
import com.chesscoachy.structures.TrapDrillScreen
import com.chesscoachy.tournament.AuditScreen
import com.chesscoachy.tournament.GameScreen
import com.chesscoachy.tournament.LobbyScreen
import com.chesscoachy.woodpecker.WoodpeckerRunScreen
import com.chesscoachy.woodpecker.WoodpeckerScreen

object Routes {
    const val HOME = "home"
    const val METHOD = "method"
    const val SCAN = "scan/learn"
    const val PATH = "path"
    fun scan(mode: String) = "scan/$mode"
    fun lesson(id: String) = "lesson/$id"
    fun analysis(fen: String = com.chesscoachy.chess.START_FEN) = "analysis/${com.chesscoachy.analysis.FenArg.encode(fen)}"
    /** Analysis board opened at [fen] with [moves] loaded as a line you can step through. */
    /**
     * Analysis board opened at [fen] with [moves] loaded as a line to step through.
     * The line travels in the route string (≈5 chars per move). Navigation routes have no hard
     * length limit, but we keep them small: lesson and puzzle solutions are ≤ 7 moves, and anything
     * past [MAX_ANALYSIS_MOVES] is dropped rather than building a huge route.
     */
    fun analysis(fen: String, moves: List<com.chesscoachy.chess.Mv>) =
        analysis(fen) + "?moves=" + moves.take(MAX_ANALYSIS_MOVES).joinToString(",") { it.uci }
    const val MAX_ANALYSIS_MOVES = 120
    const val FUNNEL = "funnel"
    const val STRUCTURES = "structures"
    const val TRAPS = "traps"
    const val WOODPECKER = "woodpecker"
    const val LOBBY = "lobby"
    const val REVIEW = "review"
    const val DAILY = "daily"
    const val SETTINGS = "settings"
    const val PROGRESS = "progress"
    fun structure(id: String) = "structure/$id"
    fun woodpeckerRun(setId: String) = "woodpecker/$setId"
    fun game(botId: String, color: String, round: Int) = "game/$botId/$color/$round"
    fun audit(gameId: Long) = "audit/$gameId"
}

@Composable
fun CoachyNavHost() {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    val analyze: (String) -> Unit = { fen -> nav.navigate(Routes.analysis(fen)) }
    val analyzeLine: (String, List<com.chesscoachy.chess.Mv>) -> Unit = { fen, moves -> nav.navigate(Routes.analysis(fen, moves)) }
    NavHost(nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(onNavigate = { nav.navigate(it) }) }
        composable(Routes.METHOD) { MethodScreen(back) }
        composable("scan/{mode}", arguments = listOf(navArgument("mode") { type = NavType.StringType })) {
            ScanScreen(back, mode = it.arguments?.getString("mode") ?: "learn", onAnalyze = analyze)
        }
        composable(
            "analysis/{fen}?moves={moves}",
            arguments = listOf(navArgument("fen") { type = NavType.StringType }, navArgument("moves") { type = NavType.StringType; defaultValue = "" }),
        ) {
            com.chesscoachy.analysis.AnalysisScreen(it.arguments?.getString("fen").orEmpty(), back, movesArg = it.arguments?.getString("moves").orEmpty())
        }
        composable(Routes.PATH) { PathScreen(back, onLesson = { id -> nav.navigate(Routes.lesson(id)) }) }
        composable("lesson/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
            LessonScreen(
                it.arguments?.getString("id").orEmpty(), onClose = back,
                onOpenLesson = { next -> nav.navigate(Routes.lesson(next)) { popUpTo("lesson/{id}") { inclusive = true } } },
                onAnalyze = analyzeLine,
            )
        }
        composable(Routes.FUNNEL) { FunnelScreen(back, onAnalyze = analyze) }
        composable(Routes.STRUCTURES) { StructuresScreen(back, onOpen = { nav.navigate(Routes.structure(it)) }, onTraps = { nav.navigate(Routes.TRAPS) }) }
        composable("structure/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
            StructureLessonScreen(it.arguments?.getString("id").orEmpty(), back, onAnalyze = analyze)
        }
        composable(Routes.TRAPS) { TrapDrillScreen(back, onAnalyze = analyze) }
        composable(Routes.WOODPECKER) { WoodpeckerScreen(back, onRun = { id -> nav.navigate(Routes.woodpeckerRun(id)) }) }
        composable("woodpecker/{setId}", arguments = listOf(navArgument("setId") { type = NavType.StringType })) {
            WoodpeckerRunScreen(it.arguments?.getString("setId").orEmpty(), back, onAnalyze = analyze, onAnalyzeLine = analyzeLine)
        }
        composable(Routes.LOBBY) {
            LobbyScreen(back, onPlay = { bot, color, round -> nav.navigate(Routes.game(bot, color, round)) }, onAudit = { nav.navigate(Routes.audit(it)) })
        }
        composable(
            "game/{botId}/{color}/{round}",
            arguments = listOf(
                navArgument("botId") { type = NavType.StringType },
                navArgument("color") { type = NavType.StringType },
                navArgument("round") { type = NavType.IntType },
            ),
        ) {
            GameScreen(
                botId = it.arguments?.getString("botId").orEmpty(),
                color = it.arguments?.getString("color").orEmpty(),
                round = it.arguments?.getInt("round") ?: 0,
                onBack = back,
                onAudit = { id -> nav.navigate(Routes.audit(id)) { popUpTo(Routes.LOBBY) } },
                onAnalyze = analyze,
            )
        }
        composable("audit/{gameId}", arguments = listOf(navArgument("gameId") { type = NavType.LongType })) {
            AuditScreen(it.arguments?.getLong("gameId") ?: 0L, back, onAnalyze = analyze)
        }
        composable(Routes.REVIEW) { ReviewScreen(back, onAnalyze = analyzeLine) }
        composable(Routes.DAILY) { DailyScreen(back, onAnalyze = analyzeLine) }
        composable(Routes.SETTINGS) { SettingsScreen(back) }
        composable(Routes.PROGRESS) { ProgressScreen(back) }
    }
}

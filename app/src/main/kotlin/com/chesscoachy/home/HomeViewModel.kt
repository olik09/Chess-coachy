package com.chesscoachy.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chesscoachy.data.db.BlindspotCount
import com.chesscoachy.data.db.ModuleStat
import com.chesscoachy.data.db.RatingPoint
import com.chesscoachy.data.repo.TrainingRepository
import com.chesscoachy.data.settings.CoachSettings
import com.chesscoachy.data.settings.SettingsRepository
import com.chesscoachy.data.srs.Blindspot
import com.chesscoachy.nav.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlanItem(val title: String, val detail: String, val route: String, val minutes: Int)

data class HomeState(
    val settings: CoachSettings = CoachSettings(),
    val due: Int = 0,
    val blindspots: List<BlindspotCount> = emptyList(),
    val stats: List<ModuleStat> = emptyList(),
    val activeDays: Int = 0,
    val plan: List<PlanItem> = emptyList(),
    val ratings: List<RatingPoint> = emptyList(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: TrainingRepository,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {
    private val top = MutableStateFlow<List<Pair<Blindspot, Int>>>(emptyList())

    init { refresh() }

    fun refresh() = viewModelScope.launch { top.value = repo.topBlindspots() }

    val state: StateFlow<HomeState> = combine(
        combine(settingsRepo.settings, repo.dueCount, repo.blindspotCounts()) { s, d, b -> Triple(s, d, b) },
        repo.moduleStats(),
        repo.activeDays(),
        top,
        repo.ratingHistory(),
    ) { (s, due, blind), stats, days, topBs, ratings ->
        HomeState(s, due, blind, stats, days, plan(due, topBs.firstOrNull()?.first), ratings)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())

    private fun plan(due: Int, top: Blindspot?): List<PlanItem> {
        val items = mutableListOf(PlanItem("Warm-up: 3-Second Scan", "5 positions. Read the board's story before you calculate.", Routes.SCAN, 5))
        if (due > 0) items += PlanItem("Blindspot Review", "$due position(s) you missed are due today.", Routes.REVIEW, 5)
        items += when (top) {
            Blindspot.IGNORED_THREAT, Blindspot.NO_BLUNDER_CHECK, Blindspot.CALCULATION ->
                PlanItem("Thought Funnel ×3", "Your #1 leak: ${top.title}. Threat → candidates → refute.", Routes.FUNNEL, 10)
            Blindspot.LOOSE_PIECES, Blindspot.MISSED_FORCING, Blindspot.KING_SAFETY, Blindspot.BACK_RANK, Blindspot.ENDGAME_TECHNIQUE ->
                PlanItem("Woodpecker cycle", "Your #1 leak: ${top.title}. Burn the patterns in.", Routes.WOODPECKER, 10)
            Blindspot.PASSIVE_PLAN -> PlanItem("Structure Lab", "Your #1 leak: planless moves. Learn what the pawns want.", Routes.STRUCTURES, 10)
            Blindspot.OPENING_TRAP -> PlanItem("Trap & Punishment drills", "Punish the 10 classic blitz traps in < 5 s per move.", Routes.TRAPS, 8)
            Blindspot.TIME_TROUBLE, Blindspot.TIME_SINK -> PlanItem("Clock discipline game", "Your #1 leak: the clock. Play with alerts ON and obey the Thermometer.", Routes.LOBBY, 12)
            null -> PlanItem("Thought Funnel ×3", "Learn to compare candidates instead of guessing.", Routes.FUNNEL, 10)
        }
        items += PlanItem("Daily puzzles", "10 rated puzzles near your level.", Routes.DAILY, 5)
        items += PlanItem("Play 5+3 + Thought Audit", "2 games vs calibrated bots, then audit the 3 turning points.", Routes.LOBBY, 20)
        return items
    }
}

package com.chesscoachy.learn

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.chesscoachy.common.ScreenScaffold
import com.chesscoachy.data.settings.LearnProgress
import com.chesscoachy.data.settings.LearnRepository
import com.chesscoachy.ui.board.ChessBoard
import com.chesscoachy.ui.theme.Brand
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PathViewModel @Inject constructor(private val repo: LearnRepository) : ViewModel() {
    val progress: StateFlow<LearnProgress> = repo.progress.stateIn(viewModelScope, SharingStarted.Eagerly, LearnProgress())
    fun unlockTier(t: Int) = viewModelScope.launch { repo.unlockTier(t) }
    fun setUnlockAll(b: Boolean) = viewModelScope.launch { repo.setUnlockAll(b) }
    fun setBlitz(b: Boolean) = viewModelScope.launch { repo.setBlitzTimer(b) }
}

// ====================================================================== Learning Path

@Composable
fun PathScreen(onBack: () -> Unit, onLesson: (String) -> Unit, vm: PathViewModel = hiltViewModel()) {
    val p by vm.progress.collectAsStateWithLifecycle()
    val done = Curriculum.lessons.count { it.id in p.completed }
    val stars = p.stars.values.sum()
    ScreenScaffold("Learning Path", onBack, subtitle = "$done / ${Curriculum.lessons.size} lessons · ★ $stars / ${Curriculum.lessons.size * 3}") { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ContinueHero(PathProgress.resume(p), p, onLesson) }
            Curriculum.tiers.forEach { tier ->
                item(key = "tier${tier.number}") { TierHeader(tier, p, onSkip = { vm.unlockTier(tier.number) }) }
                items(tier.units, key = { "unit${it.number}" }) { u -> UnitCard(u, p, onLesson) }
            }
            item {
                Card {
                    ToggleRow("Unlock all lessons", "For experienced players: open any lesson.", p.unlockAll, vm::setUnlockAll)
                    ToggleRow("Blitz timer (Tiers 3–4)", "15–30 s per challenge to train 5+3 speed.", p.blitzTimer, vm::setBlitz)
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, color: Color = Brand.Card, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp), color = color, shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).border(1.dp, Brand.Border, RoundedCornerShape(16.dp))
            .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m },
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
fun ContinueHero(l: PathLesson, p: LearnProgress, onLesson: (String) -> Unit) {
    val tier = Curriculum.tierOf(l.id); val unit = Curriculum.unitOf(l.id)
    val fresh = p.completed.isEmpty()
    Card(color = Brand.CardHigh, onClick = { onLesson(l.id) }) {
        Text(if (fresh) "START HERE" else "UP NEXT", color = Brand.Green, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Brand.Green), contentAlignment = Alignment.Center) {
                Text(unit.icon, fontSize = 24.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Lesson ${l.number} · ${l.title}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Brand.Text)
                Text("Unit ${unit.number}: ${unit.title} · ${l.minutes} min", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
            }
        }
        GreenBar(PathProgress.tierProgress(tier, p), Modifier.padding(top = 12.dp))
        Button(
            onClick = { onLesson(l.id) }, colors = ButtonDefaults.buttonColors(containerColor = Brand.Green, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp),
        ) { Text(if (fresh) "Start Lesson" else "Continue Lesson", fontWeight = FontWeight.Black, fontSize = 17.sp) }
    }
}

@Composable
fun GreenBar(progress: Float, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) }, color = Brand.Green, trackColor = Brand.Border,
        modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
    )
}

@Composable
private fun TierHeader(t: Tier, p: LearnProgress, onSkip: () -> Unit) {
    val locked = !PathProgress.isUnlocked(t.lessons.first().id, p)
    Column(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TIER ${t.number} · ${t.elo}", color = Brand.Green, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
                Text(t.title, style = MaterialTheme.typography.headlineSmall, color = Brand.Text)
            }
            Text("★ ${PathProgress.starsIn(t, p)}/${t.lessons.size * 3}", color = Brand.Gold, fontWeight = FontWeight.Bold)
        }
        GreenBar(PathProgress.tierProgress(t, p), Modifier.padding(top = 8.dp))
        if (t.timed) Text("⏱ Optional blitz timer in this tier", style = MaterialTheme.typography.labelMedium, color = Brand.TextDim, modifier = Modifier.padding(top = 4.dp))
        if (locked) TextButton(onClick = onSkip) { Text("Skip ahead: unlock Tier ${t.number}", color = Brand.Gold) }
    }
}

@Composable
private fun UnitCard(u: PathUnit, p: LearnProgress, onLesson: (String) -> Unit) {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Brand.CardHigh), contentAlignment = Alignment.Center) { Text(u.icon, fontSize = 20.sp) }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("UNIT ${u.number}", color = Brand.TextDim, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(u.title, style = MaterialTheme.typography.titleMedium, color = Brand.Text)
            }
            Text("${u.lessons.count { it.id in p.completed }}/${u.lessons.size}", color = Brand.TextDim)
        }
        GreenBar(PathProgress.unitProgress(u, p), Modifier.padding(vertical = 10.dp))
        u.lessons.forEachIndexed { i, l -> LessonNode(l, PathProgress.state(l.id, p), p.stars[l.id] ?: 0, last = i == u.lessons.lastIndex, onLesson) }
    }
}

@Composable
private fun LessonNode(l: PathLesson, state: NodeState, stars: Int, last: Boolean, onLesson: (String) -> Unit) {
    val open = state != NodeState.LOCKED
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (state == NodeState.CURRENT) Brand.Green.copy(alpha = 0.14f) else Color.Transparent)
            .let { if (open) it.clickable { onLesson(l.id) } else it }.alpha(if (open) 1f else 0.7f).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val bg = when (state) { NodeState.COMPLETED -> Brand.Green; NodeState.CURRENT -> Brand.Green; NodeState.UNLOCKED -> Brand.CardHigh; NodeState.LOCKED -> Brand.Border }
            Box(
                Modifier.size(if (state == NodeState.CURRENT) 46.dp else 40.dp).clip(CircleShape).background(bg)
                    .border(if (state == NodeState.CURRENT) 3.dp else 0.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when (state) { NodeState.COMPLETED -> "✓"; NodeState.LOCKED -> "🔒"; else -> "${l.number}" },
                    color = Color.White, fontWeight = FontWeight.Black,
                )
            }
            if (!last) Box(Modifier.width(3.dp).height(10.dp).background(Brand.Border))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(l.title, style = MaterialTheme.typography.titleSmall, color = Brand.Text, fontWeight = if (state == NodeState.CURRENT) FontWeight.Bold else FontWeight.SemiBold)
            Text(
                when (state) { NodeState.CURRENT -> "Up next · ${l.minutes} min"; NodeState.LOCKED -> "Locked — finish the lesson before"; else -> "${l.minutes} min" },
                style = MaterialTheme.typography.labelSmall, color = if (state == NodeState.CURRENT) Brand.Green else Brand.TextDim,
            )
        }
        if (state == NodeState.COMPLETED) StarRow(stars, 14)
    }
}

@Composable
fun StarRow(stars: Int, size: Int = 16) {
    Row { (1..3).forEach { Text("★", color = if (it <= stars) Brand.Gold else Brand.Border, fontSize = size.sp) } }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
            Text(sub, style = MaterialTheme.typography.labelMedium, color = Brand.TextDim)
        }
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Brand.Green))
    }
}

// ====================================================================== Lesson

@Composable
fun LessonScreen(id: String, onClose: () -> Unit, onOpenLesson: (String) -> Unit, onAnalyze: (String, List<com.chesscoachy.chess.Mv>) -> Unit = { _, _ -> }, vm: LessonViewModel = hiltViewModel()) {
    LaunchedEffect(id) { vm.open(id) }
    val s by vm.state.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(s.pulseId) {
        when (s.pulse) {
            Pulse.GOOD -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            Pulse.BAD -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
            Pulse.CAPTURE -> haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            Pulse.NONE -> Unit
        }
    }
    Column(Modifier.fillMaxSize().background(Brand.Background).statusBarsPadding().navigationBarsPadding()) {
        TopBar(s, onClose)
        when (s.step) {
            LessonStep.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Brand.Green) }
            LessonStep.MISSING -> Text("This lesson's positions are missing from the app content.", color = Brand.TextDim, modifier = Modifier.padding(24.dp))
            LessonStep.SUMMARY -> Summary(s, onClose, onOpenLesson, onReplay = { s.lesson?.let { l -> onOpenLesson(l.id) } })
            else -> LessonBody(s, vm, onAnalyze)
        }
    }
}

@Composable
private fun TopBar(s: LessonUi, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close lesson", tint = Brand.TextDim) }
        GreenBar(s.stepIndex / s.totalSteps.toFloat(), Modifier.weight(1f))
        Text("${(s.stepIndex + 1).coerceAtMost(s.totalSteps)} / ${s.totalSteps}", color = Brand.TextDim, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp))
    }
    s.lesson?.let { l ->
        Text("Lesson ${l.number} · ${l.title}", color = Brand.TextDim, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
private fun CoachBubble(text: String, tone: BubbleTone) {
    val accent = when (tone) { BubbleTone.GOOD -> Brand.Green; BubbleTone.BAD -> Brand.Red; BubbleTone.HINT -> Brand.Gold; BubbleTone.NEUTRAL -> Brand.Border }
    Row(Modifier.fillMaxWidth().height(140.dp).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Brand.Green), contentAlignment = Alignment.Center) { Text("🎓", fontSize = 20.sp) }
        Spacer(Modifier.width(8.dp))
        Surface(shape = RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp), color = Brand.Card,
            modifier = Modifier.fillMaxSize().border(1.5.dp, accent, RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp))) {
            AnimatedContent(text, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "bubble") { t ->
                Text(t, color = Brand.Text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp).testTag("coachBubble"))
            }
        }
    }
}

@Composable
private fun LessonBody(s: LessonUi, vm: LessonViewModel, onAnalyze: (String, List<com.chesscoachy.chess.Mv>) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        CoachBubble(s.bubble, s.tone)
        // Edge-to-edge board
        ChessBoard(
            fen = s.fen, modifier = Modifier.fillMaxWidth().testTag("lessonBoard").semantics { contentDescription = "Chess board, ${s.orientation.label} to move" }, orientation = s.orientation, lastMove = s.lastMove,
            interactive = s.interactive, movableColor = s.orientation, overlay = s.overlay, badge = s.badge, onMove = vm::move,
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TeachingContent(s, vm)
            if (s.step == LessonStep.HOOK) s.caption?.let { Text(it, color = Brand.Text, style = MaterialTheme.typography.bodyMedium) }
            if (s.step == LessonStep.CHALLENGE) Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Challenge ${s.challengeNumber} of ${s.totalSteps - 2}", color = Brand.TextDim, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                s.timerLeft?.let { t ->
                    Text("⏱ ${t}s", color = if (t <= 5) Brand.Red else Brand.Gold, fontWeight = FontWeight.Black, modifier = Modifier.padding(end = 8.dp))
                }
                if (s.blitzAvailable) {
                    Text("Blitz", color = Brand.TextDim, style = MaterialTheme.typography.labelSmall)
                    Switch(checked = s.blitzOn, onCheckedChange = vm::toggleBlitz, colors = SwitchDefaults.colors(checkedTrackColor = Brand.Green), modifier = Modifier.padding(start = 4.dp))
                }
            }
            val showAnalyze = (s.solved && (s.step == LessonStep.GUIDED || s.step == LessonStep.CHALLENGE)) ||
                (s.step == LessonStep.EXAMPLE && s.exampleIndex >= s.exampleSolution.size)
            if (showAnalyze && s.analysisStart.isNotEmpty()) OutlinedButton(
                onClick = { onAnalyze(s.analysisStart, s.analysisMoves) },
                shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(50.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, Brand.Green),
            ) {
                Icon(Icons.Filled.Search, null, tint = Brand.Green)
                Spacer(Modifier.width(8.dp))
                Text("Check it yourself with Stockfish", color = Brand.Text, fontWeight = FontWeight.Bold)
            }
        }
        ActionBar(s, vm)
    }
}

@Composable
private fun ActionBar(s: LessonUi, vm: LessonViewModel) {
    Row(Modifier.fillMaxWidth().background(Brand.Card).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.teaching) {
            OutlinedButton(onClick = vm::back, enabled = s.step != LessonStep.HOOK, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(50.dp)) {
                Text("◀ Back", color = if (s.step != LessonStep.HOOK) Brand.Text else Brand.TextDim)
            }
            Spacer(Modifier.weight(1f))
            val label = when {
                s.step == LessonStep.EXAMPLE && s.exampleIndex < s.exampleSolution.size -> if (s.exampleIndex == 0) "Show solution ▶" else "Next move ▶"
                s.step == LessonStep.EXAMPLE -> "Try it yourself ▶"
                else -> "Next ▶"
            }
            Button(
                onClick = vm::next, colors = ButtonDefaults.buttonColors(containerColor = Brand.Green, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp), modifier = Modifier.height(50.dp),
            ) { Text(label, fontWeight = FontWeight.Black, fontSize = 16.sp) }
            return@Row
        }
        val solving = (s.step == LessonStep.GUIDED || s.step == LessonStep.CHALLENGE) && !s.solved
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.sizeIn(minWidth = 56.dp, minHeight = 56.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, enabled = solving && s.interactive && s.hintsUsed < 3) { vm.hint() }.padding(horizontal = 8.dp).alpha(if (solving) 1f else 0.35f)) {
            Icon(Icons.Filled.Lightbulb, "Hint", tint = Brand.Gold)
            Text(if (s.hintsUsed == 0) "Hint" else "Hint ${s.hintsUsed}/3", color = Brand.TextDim, style = MaterialTheme.typography.labelSmall)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.sizeIn(minWidth = 56.dp, minHeight = 56.dp).clickable(role = androidx.compose.ui.semantics.Role.Button, enabled = solving && !s.busy) { vm.retry() }.padding(horizontal = 8.dp).alpha(if (solving) 1f else 0.35f)) {
            Icon(Icons.Filled.Refresh, "Retry", tint = Brand.TextDim)
            Text("Retry", color = Brand.TextDim, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.weight(1f))
        when {
            s.canShowSolution && !s.busy -> OutlinedButton(onClick = vm::showSolution, shape = RoundedCornerShape(12.dp)) { Text("Show solution", color = Brand.Gold) }
            s.solved -> Button(
                onClick = vm::next, enabled = !s.busy, colors = ButtonDefaults.buttonColors(containerColor = Brand.Green, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp), modifier = Modifier.height(50.dp),
            ) { Text("Continue ▶", fontWeight = FontWeight.Black, fontSize = 16.sp) }
            else -> Text(if (s.busy) "…" else "Your move", color = Brand.TextDim, modifier = Modifier.padding(end = 8.dp))
        }
    }
}

@Composable
private fun Summary(s: LessonUi, onClose: () -> Unit, onOpenLesson: (String) -> Unit, onReplay: () -> Unit) {
    val l = s.lesson ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Lesson complete!", style = MaterialTheme.typography.headlineMedium, color = Brand.Text)
        StarRow(s.stars, 48)
        Text("Accuracy ${s.accuracy}%", style = MaterialTheme.typography.titleLarge, color = Brand.Green, fontWeight = FontWeight.Black)
        Text(
            when (s.stars) { 3 -> "Perfect — first try, no hints."; 2 -> "Good! A few retries or hints."; else -> "Done. Replay it later for more stars." },
            color = Brand.TextDim, textAlign = TextAlign.Center,
        )
        Card(color = Brand.CardHigh) {
            Text("TAKEAWAY", color = Brand.Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            Text(l.takeaway, color = Brand.Text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
        }
        val next = s.nextLessonId?.let(Curriculum::lesson)
        if (next != null) Button(
            onClick = { onOpenLesson(next.id) }, colors = ButtonDefaults.buttonColors(containerColor = Brand.Green, contentColor = Color.White),
            shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().height(54.dp),
        ) { Text("Next Lesson: ${next.title}", fontWeight = FontWeight.Black, maxLines = 1) }
        else Text("🏆 You've finished the whole path!", color = Brand.Gold, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReplay, shape = RoundedCornerShape(12.dp)) { Text("Replay", color = Brand.Text) }
            OutlinedButton(onClick = onClose, shape = RoundedCornerShape(12.dp)) { Text("Back to path", color = Brand.Text) }
        }
    }
}

/** Below the board on the teaching pages: the idea, how to spot it, common mistakes, the worked example. */
@Composable
private fun TeachingContent(s: LessonUi, vm: LessonViewModel) {
    val t = s.theory
    when (s.step) {
        LessonStep.HOOK -> if (t != null) {
            Text("THE IDEA", color = Brand.Green, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            Text(t.idea, color = Brand.Text, style = MaterialTheme.typography.bodyLarge)
        }
        LessonStep.SPOT -> if (t != null) {
            Text("HOW TO SPOT IT", color = Brand.Green, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            t.spot.forEachIndexed { i, step ->
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 6.dp)) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(Brand.Green), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", color = Color.White, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(step, color = Brand.Text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        LessonStep.MISTAKES -> if (t != null) {
            Text("COMMON MISTAKES", color = Brand.Red, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            t.mistakes.forEach { m ->
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(top = 6.dp)) {
                    Text("✗", color = Brand.Red, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(m, color = Brand.Text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            Text("Next: a full worked example, move by move.", color = Brand.TextDim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        }
        LessonStep.EXAMPLE -> {
            Text("WORKED EXAMPLE · move ${s.exampleIndex} of ${s.exampleSolution.size}", color = Brand.Green, fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
            com.chesscoachy.common.WhyItWorks(s.exampleStart, s.exampleSolution, if (s.exampleIndex > 0) s.exampleIndex - 1 else null, progressive = true) { vm.exampleTo(it + 1) }
        }
        else -> Unit
    }
}

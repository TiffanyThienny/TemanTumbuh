package id.temantumbuh.app.ui.motion

import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.domain.pose.Body
import id.temantumbuh.app.domain.pose.CalibrationStatus
import id.temantumbuh.app.domain.pose.CalibrationTracker
import id.temantumbuh.app.domain.pose.PoseId
import id.temantumbuh.app.domain.pose.RHYTHM_PERFECT_MS
import id.temantumbuh.app.domain.pose.RhythmTracker
import id.temantumbuh.app.domain.pose.cueStart
import id.temantumbuh.app.domain.pose.cueEnd
import id.temantumbuh.app.domain.pose.visibleCue
import id.temantumbuh.app.domain.pose.Song
import id.temantumbuh.app.domain.pose.SongLevel
import id.temantumbuh.app.domain.pose.SongSynth
import id.temantumbuh.app.domain.pose.Songs
import id.temantumbuh.app.domain.pose.StepJudge
import id.temantumbuh.app.domain.pose.StepRating
import id.temantumbuh.app.domain.pose.danceResult
import id.temantumbuh.app.domain.pose.scorePose
import id.temantumbuh.app.ui.components.BadgeTone
import id.temantumbuh.app.ui.components.ContentWidth
import id.temantumbuh.app.ui.components.TtBadge
import id.temantumbuh.app.ui.components.TtBanner
import id.temantumbuh.app.ui.components.TtCard
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.components.TtSwitchRow
import id.temantumbuh.app.ui.components.TtTextButton
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.learning.TtsController
import id.temantumbuh.app.ui.simulation.CameraPreviewWithPermission
import id.temantumbuh.app.ui.simulation.CenterMessage
import id.temantumbuh.app.ui.simulation.ObjectCameraError
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// "Gerak & Joget" (ADR 0022): the player follows limb cues to music and MediaPipe Pose Landmarker scores
// the moves on the device. The parent sets up the phone and supervises.

private enum class Stage { MENU, PLAY, RESULT }
private enum class Phase { CALIBRATE, COUNTDOWN, DANCE }

@StringRes
internal fun poseName(p: PoseId): Int = when (p) {
    PoseId.HANDS_UP -> R.string.pose_hands_up
    PoseId.AIRPLANE -> R.string.pose_airplane
    PoseId.CLAP_UP -> R.string.pose_clap_up
    PoseId.SQUAT -> R.string.pose_squat
    PoseId.STORK -> R.string.pose_stork
    PoseId.JUMP -> R.string.pose_jump
    PoseId.STAR -> R.string.pose_star
}

@StringRes
private fun poseCue(p: PoseId): Int = when (p) {
    PoseId.HANDS_UP -> R.string.cue_hands_up
    PoseId.AIRPLANE -> R.string.cue_airplane
    PoseId.CLAP_UP -> R.string.cue_clap_up
    PoseId.SQUAT -> R.string.cue_squat
    PoseId.STORK -> R.string.cue_stork
    PoseId.JUMP -> R.string.cue_jump
    PoseId.STAR -> R.string.cue_star
}

@StringRes
private fun songTitle(s: Song): Int = when (s.id) {
    Songs.SIDESTEP.id -> R.string.rhythm_song_sidestep
    Songs.CLOUDS.id -> R.string.rhythm_song_clouds
    Songs.RAINDROPS.id -> R.string.rhythm_song_raindrops
    Songs.KITES.id -> R.string.rhythm_song_kites
    Songs.COMET.id -> R.string.rhythm_song_comet
    Songs.HIGH_FIVE.id -> R.string.motion_song_high_five
    Songs.PARADE.id -> R.string.motion_song_parade
    Songs.SWAY.id -> R.string.motion_song_sway
    Songs.MOVE_PARTY.id -> R.string.motion_song_move_party
    else -> R.string.motion_song_morning
}

@StringRes
private fun levelName(l: SongLevel): Int = when (l) {
    SongLevel.EASY -> R.string.motion_level_easy
    SongLevel.MEDIUM -> R.string.motion_level_medium
    SongLevel.LIVELY -> R.string.motion_level_lively
}

@StringRes
private fun ratingText(r: StepRating): Int = when (r) {
    StepRating.GREAT -> R.string.motion_feedback_great
    StepRating.GOOD -> R.string.motion_feedback_good
    StepRating.TRY_AGAIN -> R.string.motion_feedback_try
}

@StringRes
private fun rhythmRatingText(rating: StepRating): Int = when (rating) {
    StepRating.GREAT -> R.string.rhythm_perfect
    StepRating.GOOD -> R.string.rhythm_good
    StepRating.TRY_AGAIN -> R.string.rhythm_miss
}

@Composable
fun MotionGameScreen(onBack: () -> Unit) {
    var stage by rememberSaveable { mutableStateOf(Stage.MENU) }
    var songId by rememberSaveable { mutableStateOf(Songs.MORNING.id) }
    var music by rememberSaveable { mutableStateOf(true) }
    var voice by rememberSaveable { mutableStateOf(true) }
    var interrupted by rememberSaveable { mutableStateOf(false) }
    var judges by remember { mutableStateOf<List<StepJudge>?>(null) }
    var round by remember { mutableIntStateOf(0) }
    val song = Songs.ALL.firstOrNull { it.id == songId } ?: Songs.ALL.first()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val foreground = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val scroll = rememberScrollState()

    // Leaving the app mid-dance stops the camera and the music; the parent starts again from the menu.
    LaunchedEffect(foreground) { if (!foreground && stage == Stage.PLAY) { stage = Stage.MENU; interrupted = true } }
    LaunchedEffect(stage) { scroll.scrollTo(0) }
    if (stage == Stage.RESULT && judges == null) stage = Stage.MENU
    BackHandler(enabled = stage != Stage.MENU) { stage = Stage.MENU }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.motion_title), onBack = { if (stage == Stage.MENU) onBack() else stage = Stage.MENU })
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            ContentWidth {
                Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                    when (stage) {
                        Stage.MENU -> MotionMenu(
                            chosen = song, onSelect = { songId = it.id }, music = music, onMusic = { music = it },
                            voice = voice, onVoice = { voice = it }, interrupted = interrupted,
                            onStart = { interrupted = false; round++; stage = Stage.PLAY },
                        )
                        Stage.PLAY -> key(round) {
                            DanceStage(song, music, voice, onStop = { stage = Stage.MENU }, onRestart = { round++ }) { finished ->
                                judges = finished
                                stage = Stage.RESULT
                            }
                        }
                        Stage.RESULT -> judges?.let { j ->
                            DanceResultView(j, onAgain = { round++; stage = Stage.PLAY }, onMenu = { stage = Stage.MENU })
                        }
                    }
                }
            }
        }
    }
}

// ================================================================ menu

@Composable
private fun MotionMenu(
    chosen: Song,
    onSelect: (Song) -> Unit,
    music: Boolean,
    onMusic: (Boolean) -> Unit,
    voice: Boolean,
    onVoice: (Boolean) -> Unit,
    interrupted: Boolean,
    onStart: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val muted = TtTheme.colors.mutedText
    if (interrupted) TtBanner(stringResource(R.string.motion_interrupted), BadgeTone.INFO, live = true)

    // 1. What this is, in one line, with Tumbu.
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            DanceBuddy(PoseId.STAR, Modifier.size(76.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(stringResource(R.string.motion_hero_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = cs.onSecondaryContainer)
                Text(stringResource(R.string.motion_hero_sub), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
            }
        }
    }

    // 2. How to play: three short numbered steps.
    Text(stringResource(R.string.motion_how_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    TtCard {
        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            listOf(R.string.motion_how_1, R.string.motion_how_2, R.string.motion_how_3).forEachIndexed { i, res ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                    Box(Modifier.size(28.dp).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = cs.onPrimary)
                    }
                    Text(stringResource(res), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // 3. Pick a song (one choice, like radio buttons).
    Text(
        stringResource(R.string.motion_choose_song_n, Songs.ALL.size),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = TtSpacing.s1).semantics { heading() },
    )
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        Songs.ALL.forEach { s -> SongRow(s, s.id == chosen.id) { onSelect(s) } }
    }

    // 4. The moves of the chosen song, so the parent can show them to the child first.
    Text(
        stringResource(R.string.motion_moves_title, stringResource(songTitle(chosen))),
        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = TtSpacing.s1).semantics { heading() },
    )
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        chosen.steps.forEachIndexed { i, step ->
            Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Box(Modifier.size(64.dp).background(cs.surfaceVariant, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                    if (step.motion != null) Text(step.motion.arrow, style = MaterialTheme.typography.headlineMedium)
                    else DanceBuddy(step.pose, Modifier.size(52.dp))
                }
                Text(
                    "${i + 1}. ${step.motion?.instruction() ?: stringResource(poseName(step.pose))}",
                    style = MaterialTheme.typography.labelSmall, color = muted, textAlign = TextAlign.Center, maxLines = 2,
                )
            }
        }
    }

    // 5. Sound, start, privacy.
    TtCard {
        TtSwitchRow(stringResource(R.string.motion_music), music, onMusic)
        TtSwitchRow(stringResource(R.string.motion_voice), voice, onVoice)
    }
    TtPrimaryButton(stringResource(R.string.motion_start), onStart, Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow)
    Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Text(stringResource(R.string.motion_privacy), style = MaterialTheme.typography.bodySmall, color = muted)
    }
}

/** One song choice: Tumbu doing the first move, the name, level and length, and a radio mark. */
@Composable
private fun SongRow(s: Song, isSelected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tone = when (s.level) { SongLevel.EASY -> BadgeTone.SUCCESS; SongLevel.MEDIUM -> BadgeTone.WARNING; SongLevel.LIVELY -> BadgeTone.INFO }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (isSelected) cs.primaryContainer else cs.surface,
        border = BorderStroke(if (isSelected) TtBorderWidth.strong else TtBorderWidth.hairline, if (isSelected) cs.primary else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(Modifier.padding(TtSpacing.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Box(Modifier.size(52.dp).background(if (isSelected) cs.surface else cs.surfaceVariant, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                val move = s.steps.first().motion
                if (move != null) Text(move.arrow, style = MaterialTheme.typography.headlineMedium)
                else DanceBuddy(s.steps.first().pose, Modifier.size(44.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(stringResource(songTitle(s)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (s.hasVocals) {
                    Text(
                        stringResource(R.string.motion_song_vocals),
                        style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    TtBadge(stringResource(levelName(s.level)), tone)
                    Text(
                        stringResource(R.string.motion_song_meta_short, (s.durationMs / 1000).toInt(), s.steps.size),
                        style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                    )
                }
            }
            if (isSelected) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = cs.primary, modifier = Modifier.size(24.dp))
            } else {
                Box(Modifier.size(22.dp).border(BorderStroke(2.dp, cs.outline), CircleShape))
            }
        }
    }
}

// ================================================================ dance

private class Feedback(val rating: StepRating, val atMs: Long, val rhythm: Boolean = false)

/** Holder so dispose can stop whatever clock is running at that moment. */
private class ClockHolder { var clock: DanceClock? = null }

@Composable
private fun DanceStage(song: Song, music: Boolean, voice: Boolean, onStop: () -> Unit, onRestart: () -> Unit, onFinished: (List<StepJudge>) -> Unit) {
    val context = LocalContext.current
    val language = AppLocale.language
    val tts = remember(context) { TtsController(context) }
    val holder = remember { ClockHolder() }
    val finish = rememberUpdatedState(onFinished)
    DisposableEffect(tts) { onDispose { tts.shutdown() } }
    DisposableEffect(holder) { onDispose { holder.clock?.stop() } }
    LaunchedEffect(tts, language) { tts.setLanguage(language) }
    fun say(text: String) { if (voice) tts.speak(text) }

    // Music is rendered once per song on a background thread (about a second).
    val pcm by produceState<ShortArray?>(null, song, music) {
        value = if (music) {
            val vocals = if (song.hasVocals) withContext(Dispatchers.IO) {
                try {
                    context.assets.open("dance/${song.id}.pcm").use { SongSynth.decodeVocalPcm(it.readBytes()) }
                } catch (e: java.io.IOException) {
                    Log.w("DanceStage", "Vocal track unavailable for ${song.id}", e)
                    null
                }
            } else null
            withContext(Dispatchers.Default) { SongSynth.render(song, vocals = vocals) }
        } else ShortArray(0)
    }
    val tracker = remember { CalibrationTracker() }
    val judges = remember { song.steps.map { StepJudge(it) } }
    val rhythm = remember { song.steps.map { it.motion?.let(::RhythmTracker) } }
    var phase by remember { mutableStateOf(Phase.CALIBRATE) }
    var calStatus by remember { mutableStateOf(CalibrationStatus.NOT_VISIBLE) }
    var calProgress by remember { mutableFloatStateOf(0f) }
    var lastBody by remember { mutableStateOf<Body?>(null) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var now by remember { mutableLongStateOf(0L) }
    var liveScore by remember { mutableStateOf<Int?>(null) }
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    var cameraError by remember { mutableStateOf<ObjectCameraError?>(null) }

    val ready = stringResource(R.string.motion_ready)
    val numbers = listOf(stringResource(R.string.motion_one), stringResource(R.string.motion_two), stringResource(R.string.motion_three))
    val go = stringResource(R.string.motion_go)
    val cues = song.steps.map { it.motion?.instruction() ?: stringResource(poseCue(it.pose)) }
    val praise = StepRating.entries.associateWith { stringResource(ratingText(it)) }
    val timingPraise = StepRating.entries.associateWith { stringResource(rhythmRatingText(it)) }

    // Countdown "Siap? 3, 2, 1, Mulai!", then the music (and the clock) starts.
    LaunchedEffect(phase, cameraError) {
        if (cameraError != null || phase != Phase.COUNTDOWN) return@LaunchedEffect
        snapshotFlow { pcm }.first { it != null }
        countdown = 4; say(ready); delay(1_000)
        for (n in 3 downTo 1) { countdown = n; say(numbers[n - 1]); delay(1_000) }
        countdown = 0; say(go)
        val samples = pcm?.takeIf { it.isNotEmpty() }
        holder.clock = DanceClock(samples, SongSynth.SAMPLE_RATE).also { it.start() }
        // Changing the phase cancels this effect, so "Mulai!" is cleared by the effect below.
        phase = Phase.DANCE
    }
    // "Mulai!" stays for a moment, then leaves the screen free for dancing.
    LaunchedEffect(countdown) {
        if (countdown == 0) {
            delay(800)
            countdown = null
        }
    }

    // Follow audio playback, announce cues during their lead-in, and close missed moves.
    LaunchedEffect(phase, cameraError) {
        if (cameraError != null || phase != Phase.DANCE) return@LaunchedEffect
        val clock = holder.clock ?: return@LaunchedEffect
        var cued = -1
        var closed = -1
        while (true) {
            withFrameMillis { }
            val t = clock.nowMs()
            now = t
            val upcoming = song.steps.indices.firstOrNull { it > cued && t >= song.cueStart(it) && t < song.cueEnd(it) }
            if (upcoming != null) { cued = upcoming; say(cues[upcoming]) }
            // Give in-flight camera frames a chance to arrive before marking the cue missed.
            while (closed + 1 < song.steps.size && t >= song.cueEnd(closed + 1) + 250) {
                closed++
                if (!judges[closed].passed) feedback = Feedback(StepRating.TRY_AGAIN, t, song.steps[closed].motion != null)
                liveScore = null
            }
            if (t >= song.durationMs) {
                clock.stop()
                finish.value(judges)
                break
            }
        }
    }

    val onFrame: (PoseFrame) -> Unit = { f ->
        lastBody = f.body
        when (phase) {
            Phase.CALIBRATE -> {
                calStatus = tracker.observe(f.body, f.timeMs)
                calProgress = tracker.progress
                if (calStatus == CalibrationStatus.DONE) phase = Phase.COUNTDOWN
            }
            Phase.DANCE -> holder.clock?.let { clock ->
                val playback = clock.nowMs()
                val t = playback - (SystemClock.elapsedRealtime() - f.timeMs).coerceAtLeast(0)
                val i = song.visibleCue(t)
                if (i == null) liveScore = null
                else if (rhythm[i] != null) {
                    val judge = judges[i]
                    if (!judge.passed) {
                        val rating = rhythm[i]?.observe(f.body, t, song.windowStart(i), tracker.calibration)
                        if (rating != null) {
                            judge.acceptRhythm(rating)
                            feedback = Feedback(rating, playback, true)
                            say(timingPraise.getValue(rating))
                        }
                    }
                } else {
                    val score = f.body?.let { scorePose(song.steps[i].pose, it, tracker.calibration) }
                    liveScore = score
                    if (judges[i].observe(score, t)) {
                        val rating = judges[i].rating
                        feedback = Feedback(rating, t)
                        say(praise.getValue(rating))
                    }
                }
            }
            Phase.COUNTDOWN -> Unit
        }
    }

    // ---- camera with overlays
    CameraPreviewWithPermission(Modifier.fillMaxWidth(), simulated = false) {
        val err = cameraError
        Box(Modifier.fillMaxSize()) {
            if (err != null) {
                CenterMessage(
                    stringResource(if (err == ObjectCameraError.CAMERA) R.string.camera_open_failed else R.string.detection_failed),
                    stringResource(R.string.action_retry),
                ) { onRestart() }
            } else {
                PoseCamera(onFrame = onFrame, onError = {
                    holder.clock?.stop()
                    tts.stop()
                    countdown = null
                    cameraError = it
                }, modifier = Modifier.fillMaxSize())
            }
            if (err == null && phase == Phase.DANCE && countdown == null) {
                val index = song.visibleCue(now)
                val move = index?.let { song.steps[it].motion }
                if (index != null && move != null) {
                    val target = song.windowStart(index)
                    val progress = ((now - song.cueStart(index)).toFloat() / (target - song.cueStart(index))).coerceIn(0f, 1f)
                    RhythmCue(move, progress, kotlin.math.abs(now - target) <= RHYTHM_PERFECT_MS)
                }
            }
            countdown?.let { c ->
                CountdownBubble(c, if (c == 4) ready else if (c == 0) go else c.toString(), Modifier.align(Alignment.Center))
            }
            feedback?.takeIf { phase == Phase.DANCE && countdown == null && now - it.atMs < 1_400 }?.let { fb ->
                key(fb) { FeedbackBurst(fb.rating, (if (fb.rhythm) timingPraise else praise).getValue(fb.rating), Modifier.align(Alignment.Center)) }
            }
        }
    }

    // ---- guide and status below the camera
    when (phase) {
        Phase.CALIBRATE -> {
            Text(stringResource(R.string.motion_calib_title), style = MaterialTheme.typography.titleMedium)
            val hint = when (calStatus) {
                CalibrationStatus.NOT_VISIBLE -> R.string.motion_calib_not_visible
                CalibrationStatus.NOT_STANDING -> R.string.motion_calib_not_standing
                CalibrationStatus.MOVING -> R.string.motion_calib_moving
                CalibrationStatus.HOLDING, CalibrationStatus.DONE -> R.string.motion_calib_holding
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                DanceBuddy(null, Modifier.size(88.dp))
                Text(stringResource(hint), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
            }
            LinearProgressIndicator(progress = { calProgress }, modifier = Modifier.fillMaxWidth().height(10.dp).clearAndSetSemantics { })
            TtTextButton(
                stringResource(R.string.motion_calib_skip),
                onClick = { if (tracker.calibrateNow(lastBody)) phase = Phase.COUNTDOWN },
                modifier = Modifier.fillMaxWidth(),
                enabled = lastBody != null,
            )
        }
        Phase.COUNTDOWN -> {
            val first = song.steps.first()
            if (first.motion != null) Text(first.motion.instruction(), style = MaterialTheme.typography.titleLarge)
            else GuideRow(first.pose, isNow = false, bounce = 0f)
            if (pcm == null) Text(stringResource(R.string.motion_preparing_music), color = TtTheme.colors.mutedText)
        }
        Phase.DANCE -> {
            val cue = song.visibleCue(now)
            val shown = cue ?: song.steps.indices.firstOrNull { song.cueStart(it) > now }
            val motion = shown?.let { song.steps[it].motion }
            val active = cue?.takeIf { song.steps[it].motion == null }
            val phaseInBeat = ((now % song.beatMs) / song.beatMs).toFloat()
            val bounce = (1f - phaseInBeat).let { it * it }
            if (shown != null) {
                if (motion == null) GuideRow(song.steps[shown].pose, isNow = active != null, bounce = bounce)
                else {
                    Text(motion.instruction(), style = MaterialTheme.typography.titleLarge)
                    if (cue != null && lastBody == null) TtBanner(stringResource(R.string.motion_not_visible), BadgeTone.WARNING)
                }
                Text(
                    stringResource(R.string.motion_step_of, shown + 1, song.steps.size),
                    style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                )
            } else {
                GuideRow(null, isNow = false, bounce = bounce)
            }
            if (active != null) {
                val step = song.steps[active]
                val score = liveScore
                if (score == null) {
                    TtBanner(stringResource(R.string.motion_not_visible), BadgeTone.WARNING)
                } else {
                    Text(stringResource(R.string.motion_score, score, step.threshold), style = MaterialTheme.typography.titleSmall)
                    LinearProgressIndicator(
                        progress = { score / 100f },
                        color = if (score >= step.threshold) TtTheme.colors.success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxWidth().height(12.dp).clearAndSetSemantics { },
                    )
                    if (step.holdMs > 0 && !judges[active].passed && score >= step.threshold) {
                        Text(stringResource(R.string.motion_hold), style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(
                            progress = { judges[active].holdProgress(now) },
                            color = TtTheme.colors.success,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics { },
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { (now.toFloat() / song.durationMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics { },
            )
        }
    }
    TtSecondaryButton(stringResource(R.string.motion_stop), { holder.clock?.stop(); onStop() }, Modifier.fillMaxWidth())
}

@Composable
private fun GuideRow(pose: PoseId?, isNow: Boolean, bounce: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
        DanceBuddy(pose, Modifier.size(120.dp), bounce = bounce)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            if (pose != null) {
                Text(
                    stringResource(if (isNow) R.string.motion_now else R.string.motion_next),
                    style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText,
                )
                Text(stringResource(poseName(pose)), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(poseCue(pose)), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** "Siap?", 3, 2, 1, "Mulai!": each value pops in with a springy scale. */
@Composable
private fun CountdownBubble(value: Int, text: String, modifier: Modifier) {
    val scale = remember(value) { Animatable(2f) }
    val alpha = remember(value) { Animatable(0f) }
    LaunchedEffect(value) {
        launch { alpha.animateTo(1f, tween(160)) }
        scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow))
    }
    Box(
        modifier
            .size(150.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value; this.alpha = alpha.value }
            .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape)
            .border(TtBorderWidth.strong * 3, MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { liveRegion = LiveRegionMode.Assertive; contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = if (value in 1..3) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FeedbackBurst(rating: StepRating, text: String, modifier: Modifier) {
    val scale = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)) }
    val good = rating != StepRating.TRY_AGAIN
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (good) TtTheme.colors.successContainer else MaterialTheme.colorScheme.surface,
        modifier = modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }.semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(Modifier.padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
            if (good) {
                repeat(if (rating == StepRating.GREAT) 2 else 1) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(36.dp))
                }
            }
            Text(
                text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = if (good) TtTheme.colors.onSuccessContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = TtSpacing.s2),
            )
        }
    }
}

// ================================================================ result

@Composable
private fun DanceResultView(judges: List<StepJudge>, onAgain: () -> Unit, onMenu: () -> Unit) {
    val result = remember(judges) { danceResult(judges) }
    val starsLabel = stringResource(R.string.motion_stars_cd, result.stars)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
        Text(stringResource(R.string.motion_result_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.semantics(mergeDescendants = true) { contentDescription = starsLabel }, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            repeat(3) { i -> ResultStar(filled = i < result.stars, delayMs = 250L * i) }
        }
        Text(
            stringResource(when (result.stars) { 3 -> R.string.motion_result_cheer_3; 2 -> R.string.motion_result_cheer_2; else -> R.string.motion_result_cheer_1 }),
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
        )
        Text(stringResource(R.string.motion_result_points, result.points), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.motion_result_passed, result.passed, result.total), color = TtTheme.colors.mutedText)
    }
    judges.forEachIndexed { i, j ->
        TtCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                val move = j.step.motion
                if (move != null) Text(move.arrow, style = MaterialTheme.typography.headlineMedium)
                else DanceBuddy(j.step.pose, Modifier.size(48.dp))
                Column(Modifier.weight(1f)) {
                    Text("${i + 1}. " + (move?.instruction() ?: stringResource(poseName(j.step.pose))), style = MaterialTheme.typography.titleSmall)
                    if (move == null) Text(stringResource(R.string.motion_best_score, j.best, j.step.threshold), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
                TtBadge(
                    stringResource(if (move != null) rhythmRatingText(j.rating) else ratingText(j.rating)),
                    if (j.passed) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
                )
            }
        }
    }
    TtPrimaryButton(stringResource(R.string.motion_play_again), onAgain, Modifier.fillMaxWidth())
    TtTextButton(stringResource(R.string.motion_choose_other), onClick = onMenu, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ResultStar(filled: Boolean, delayMs: Long) {
    val scale = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs)
        scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow))
    }
    Icon(
        Icons.Filled.Star,
        contentDescription = null,
        tint = if (filled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.size(64.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    )
}

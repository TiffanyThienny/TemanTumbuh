package id.temantumbuh.app.ui.landing

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.pose.PoseId
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.motion.DanceBuddy
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtIllustration
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.TtTypeA

/**
 * First screen for a signed-out parent (TT-040): what TemanTumbuh is, what is inside, how it works, then
 * "Daftar" or "Masuk". Warm Nature identity (ADR 0016); the illustration is decorative.
 */
@Composable
fun LandingScreen(onRegister: () -> Unit, onLogin: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Hero()
            Column(
                Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth().padding(horizontal = TtSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
            ) {
                Spacer(Modifier.height(TtSpacing.s2))
                Text(
                    stringResource(R.string.landing_features_title), style = TtTypeA.panelTitle,
                    modifier = Modifier.semantics { heading() },
                )
                Feature(painterResource(R.drawable.ic_tt_school), cs.primaryContainer, R.string.landing_f_learn, R.string.landing_f_learn_body)
                Feature(painterResource(R.drawable.ic_tt_star_outline), TtTheme.colors.accentContainer, R.string.landing_f_magic, R.string.landing_f_magic_body)
                Feature(painterResource(R.drawable.ic_tt_library), TtTheme.colors.infoContainer, R.string.landing_f_materials, R.string.landing_f_materials_body)
                Feature(painterResource(R.drawable.ic_tt_forum), cs.tertiaryContainer, R.string.landing_f_consult, R.string.landing_f_consult_body)

                Spacer(Modifier.height(TtSpacing.s3))
                Text(
                    stringResource(R.string.landing_steps_title), style = TtTypeA.panelTitle,
                    modifier = Modifier.semantics { heading() },
                )
                Surface(
                    shape = MaterialTheme.shapes.extraLarge, color = cs.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(TtSpacing.s5), verticalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                        Step(1, R.string.landing_step_1, R.string.landing_step_1_body)
                        Step(2, R.string.landing_step_2, R.string.landing_step_2_body)
                        Step(3, R.string.landing_step_3, R.string.landing_step_3_body)
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.extraLarge, color = TtTheme.colors.accentContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(TtSpacing.s5), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                        Text(stringResource(R.string.landing_trial_title), style = TtTypeA.tileTitle, color = TtTheme.colors.onAccentContainer)
                        Text(stringResource(R.string.landing_trial_body), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.onAccentContainer)
                    }
                }
                Spacer(Modifier.height(TtSpacing.s4))
            }
        }
        // Actions stay visible at the bottom.
        Surface(color = cs.surface, border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant)) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                TtPrimaryButton(stringResource(R.string.landing_cta_register), onClick = onRegister, modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth())
                TtSecondaryButton(stringResource(R.string.landing_cta_login), onClick = onLogin, modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Hero() {
    val cs = MaterialTheme.colorScheme
    val wave = rememberInfiniteTransition(label = "tumbu")
    val bounce by wave.animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bounce")
    Box(
        Modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(cs.secondaryContainer, cs.background))),
        contentAlignment = Alignment.TopCenter,
    ) {
        HeroScenery(Modifier.matchParentSize())
        Column(
            Modifier.statusBarsPadding().widthIn(max = TtSize.contentMaxWidth).fillMaxWidth()
                .padding(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s4, bottom = TtSpacing.s6),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                Surface(shape = CircleShape, color = cs.surface, modifier = Modifier.size(40.dp)) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null)
                }
                Spacer(Modifier.width(TtSpacing.s2))
                Text(stringResource(R.string.app_name), style = TtTypeA.panelTitle, color = cs.primary)
            }
            Spacer(Modifier.height(TtSpacing.s4))
            DanceBuddy(PoseId.HANDS_UP, Modifier.size(150.dp).clearAndSetSemantics { }, bounce = bounce)
            Spacer(Modifier.height(TtSpacing.s3))
            Text(
                stringResource(R.string.landing_headline), style = TtTypeA.screenTitle, textAlign = TextAlign.Center,
                color = cs.onBackground, modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(TtSpacing.s2))
            Text(
                stringResource(R.string.landing_subtitle), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                color = cs.onSecondaryContainer,
            )
            Spacer(Modifier.height(TtSpacing.s3))
            Surface(shape = CircleShape, color = cs.surface, border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant)) {
                Text(
                    stringResource(R.string.landing_age_chip), style = MaterialTheme.typography.labelLarge, color = cs.primary,
                    modifier = Modifier.padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2),
                )
            }
        }
    }
}

/** Soft sun, clouds and hills behind the hero (Warm Nature tokens only; decorative). */
@Composable
private fun HeroScenery(modifier: Modifier) {
    val art = TtIllustration
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        drawCircle(art.mustard.copy(alpha = 0.7f), radius = w * 0.11f, center = Offset(w * 0.84f, h * 0.16f))
        fun cloud(x: Float, y: Float, s: Float) {
            drawCircle(art.cream, radius = 16f * s, center = Offset(x, y))
            drawCircle(art.cream, radius = 22f * s, center = Offset(x + 22f * s, y - 6f * s))
            drawCircle(art.cream, radius = 15f * s, center = Offset(x + 44f * s, y))
            drawRect(art.cream, topLeft = Offset(x, y - 2f * s), size = Size(44f * s, 16f * s))
        }
        val u = w / 400f
        cloud(w * 0.08f, h * 0.2f, 1.1f * u)
        cloud(w * 0.62f, h * 0.36f, 0.8f * u)
        val back = Path().apply {
            moveTo(0f, h * 0.82f)
            quadraticTo(w * 0.3f, h * 0.66f, w * 0.62f, h * 0.8f)
            quadraticTo(w * 0.85f, h * 0.9f, w, h * 0.76f)
            lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(back, art.mint.copy(alpha = 0.55f))
        val front = Path().apply {
            moveTo(0f, h * 0.92f)
            quadraticTo(w * 0.45f, h * 0.8f, w, h * 0.94f)
            lineTo(w, h); lineTo(0f, h); close()
        }
        drawPath(front, art.sage)
        drawCircle(art.terracotta.copy(alpha = 0.5f), radius = 5f * u, center = Offset(w * 0.16f, h * 0.5f))
        drawCircle(art.terracotta.copy(alpha = 0.4f), radius = 3.5f * u, center = Offset(w * 0.9f, h * 0.52f))
    }
}

@Composable
private fun Feature(icon: Painter, tone: Color, title: Int, body: Int) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large, color = cs.surface,
        border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        Row(Modifier.padding(TtSpacing.s4), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(TtSize.avatar).background(tone, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = cs.onSurface)
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = TtTypeA.tileTitle)
                Spacer(Modifier.height(TtSpacing.s1))
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
    }
}

@Composable
private fun Step(n: Int, title: Int, body: Int) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Box(Modifier.size(36.dp).background(cs.primary, CircleShape), contentAlignment = Alignment.Center) {
            Text(n.toString(), style = TtTypeA.tileTitle, color = cs.onPrimary)
        }
        Spacer(Modifier.width(TtSpacing.s3))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = TtTypeA.tileTitle, color = cs.onSecondaryContainer)
            Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
        }
    }
}

package id.temantumbuh.app.ui.commerce

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.PlanAccess
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtIllustration
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.TtTypeA

/*
 * One plan picker for every place that sells a plan (human request 2026-12-10: "Langganan" and the add-child
 * offer must show the same plans the same way). Names, prices, durations, descriptions and benefits come only
 * from `GET /subscription-plans`; this file only lays them out.
 */

/** Plans shown for the chosen period: yearly when chosen and listed, otherwise monthly (pure). */
fun plansForPeriod(monthly: List<Plan>, yearly: List<Plan>, showYearly: Boolean): List<Plan> =
    if (showYearly && yearly.isNotEmpty()) yearly else monthly

/** "Paling lengkap": the ALL plan, when at least two other plans are shown next to it (pure). */
fun isRecommendedPlan(p: Plan, shown: List<Plan>): Boolean =
    p.access == PlanAccess.ALL && shown.count { it.access != PlanAccess.ALL } >= 2

/** Period toggle and plan cards in a plain column (for screens that are not a LazyColumn). */
@Composable
fun PlanPicker(
    monthly: List<Plan>,
    yearly: List<Plan>,
    showYearly: Boolean,
    onPeriod: (Boolean) -> Unit,
    onChoose: (Plan) -> Unit,
    modifier: Modifier = Modifier,
    /** The plan of the parent's ACTIVE server subscription, marked "Paket aktif". */
    activePlanId: String? = null,
) {
    val shown = plansForPeriod(monthly, yearly, showYearly)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
        if (yearly.isNotEmpty()) PeriodToggle(showYearly, onPeriod)
        shown.forEach { p ->
            val twin = if (isYearlyPlan(p)) monthly.firstOrNull { it.access == p.access } else null
            PlanCard(p, twin, isRecommendedPlan(p, shown), active = p.id == activePlanId) { onChoose(p) }
        }
    }
}

/** Monthly / yearly switch (two big segments, the yearly one says how much is saved). */
@Composable
internal fun PeriodToggle(yearly: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(TtSpacing.s1).selectableGroup()) {
            listOf(false to R.string.plans_period_monthly, true to R.string.plans_period_yearly).forEach { (isYear, label) ->
                val selected = yearly == isYear
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = if (selected) cs.primary else Color.Transparent,
                    contentColor = if (selected) cs.onPrimary else cs.onSurface,
                    modifier = Modifier.weight(1f).heightIn(min = TtSize.minTouch)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onChange(isYear) }),
                ) {
                    Column(Modifier.padding(vertical = TtSpacing.s2), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (isYear) Text(stringResource(R.string.plans_yearly_save), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

/**
 * One plan: emblem, access label and name, price, savings, what is included, and the choose button. [active]: the
 * parent's current plan (badge "Paket aktif", button "Perpanjang": renewal is buying again, ADR 0010).
 */
@Composable
internal fun PlanCard(p: Plan, monthlyTwin: Plan?, recommended: Boolean, active: Boolean = false, onChoose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (tint, tag) = when (p.access) {
        PlanAccess.AI -> TtTheme.colors.accentContainer to R.string.plan_access_ai
        PlanAccess.ALL -> cs.primaryContainer to R.string.plan_access_all
        else -> TtTheme.colors.infoContainer to R.string.plan_access_materials
    }
    val yearly = isYearlyPlan(p)
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (recommended || active) cs.secondaryContainer.copy(alpha = 0.45f) else cs.surface,
        border = BorderStroke(if (recommended || active) TtBorderWidth.strong else TtBorderWidth.hairline, if (recommended || active) cs.primary else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = tint, modifier = Modifier.size(56.dp)) {
                    Box(contentAlignment = Alignment.Center) { PlanEmblem(p.access, Modifier.size(34.dp)) }
                }
                Spacer(Modifier.width(TtSpacing.s3))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(tag), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
                    Text(p.name, style = TtTypeA.panelTitle, modifier = Modifier.semantics { heading() })
                }
                if (active) {
                    Surface(shape = CircleShape, color = cs.primary) {
                        Row(Modifier.padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s1), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(TtIconSize.sm))
                            Spacer(Modifier.width(TtSpacing.s1))
                            Text(stringResource(R.string.plan_active_badge), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = cs.onPrimary)
                        }
                    }
                } else if (recommended) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(
                            stringResource(R.string.plan_recommended), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s1),
                        )
                    }
                }
            }
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(formatRupiah(p.price), style = TtTypeA.pageTitle, color = cs.primary)
                    Spacer(Modifier.width(TtSpacing.s1))
                    Text(
                        when {
                            yearly -> stringResource(R.string.plan_per_year)
                            isMonthlyPlan(p) -> stringResource(R.string.plan_per_month)
                            else -> stringResource(R.string.plan_per_days, p.durationDays)
                        },
                        style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, modifier = Modifier.padding(bottom = TtSpacing.s1),
                    )
                }
                if (yearly) {
                    val saved = monthlyTwin?.let { it.price * 12 - p.price }?.takeIf { it > 0 }
                    Text(
                        if (saved != null) stringResource(R.string.plan_year_equiv_saved, formatRupiah(monthlyEquivalent(p)), formatRupiah(saved))
                        else stringResource(R.string.plan_year_equiv, formatRupiah(monthlyEquivalent(p))),
                        style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.success,
                    )
                }
            }
            Text(
                p.description.ifBlank { stringResource(R.string.plan_default_description, p.durationDays) },
                style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
            )
            if (p.benefits.isNotEmpty()) {
                Surface(shape = MaterialTheme.shapes.large, color = cs.surface.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(TtSpacing.s3), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                        Text(stringResource(R.string.premium_plan_benefits), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
                        p.benefits.forEach { b ->
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(TtIconSize.md))
                                Spacer(Modifier.width(TtSpacing.s2))
                                Text(b, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            val label = stringResource(if (active) R.string.plan_renew_named else R.string.plan_choose_named, p.name)
            if (recommended && !active) TtPrimaryButton(label, onClick = onChoose, modifier = Modifier.fillMaxWidth())
            else TtSecondaryButton(label, onClick = onChoose, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Decorative emblem per access: an open book (materials), a sparkling star (AI), both together (all). */
@Composable
private fun PlanEmblem(access: String?, modifier: Modifier) {
    val art = TtIllustration
    Canvas(modifier.clearAndSetSemantics { }) {
        scale(size.minDimension / 34f, pivot = Offset.Zero) {
            fun book(dx: Float, dy: Float, s: Float) {
                val l = Path().apply { moveTo(dx + 17f * s, dy + 9f * s); quadraticTo(dx + 10f * s, dy + 5f * s, dx + 3f * s, dy + 7f * s); lineTo(dx + 3f * s, dy + 26f * s); quadraticTo(dx + 10f * s, dy + 24f * s, dx + 17f * s, dy + 28f * s); close() }
                val r = Path().apply { moveTo(dx + 17f * s, dy + 9f * s); quadraticTo(dx + 24f * s, dy + 5f * s, dx + 31f * s, dy + 7f * s); lineTo(dx + 31f * s, dy + 26f * s); quadraticTo(dx + 24f * s, dy + 24f * s, dx + 17f * s, dy + 28f * s); close() }
                drawPath(l, art.cream); drawPath(r, art.cream)
                drawPath(l, art.forest, style = Stroke(2f * s)); drawPath(r, art.forest, style = Stroke(2f * s))
                drawLine(art.forest.copy(alpha = 0.5f), Offset(dx + 7f * s, dy + 14f * s), Offset(dx + 14f * s, dy + 15f * s), 1.5f * s, StrokeCap.Round)
                drawLine(art.forest.copy(alpha = 0.5f), Offset(dx + 20f * s, dy + 15f * s), Offset(dx + 27f * s, dy + 14f * s), 1.5f * s, StrokeCap.Round)
            }
            fun star(cx: Float, cy: Float, r: Float, c: Color) {
                val p = Path()
                for (i in 0 until 8) {
                    val rad = if (i % 2 == 0) r else r * 0.38f
                    val a = Math.toRadians((-90 + i * 45).toDouble())
                    val x = cx + (rad * kotlin.math.cos(a)).toFloat(); val y = cy + (rad * kotlin.math.sin(a)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close(); drawPath(p, c)
            }
            when (access) {
                PlanAccess.AI -> {
                    drawRoundRect(art.forest, topLeft = Offset(4f, 10f), size = Size(26f, 18f), cornerRadius = CornerRadius(4f))
                    drawCircle(art.cream, radius = 6f, center = Offset(17f, 19f))
                    drawCircle(art.ink, radius = 3f, center = Offset(17f, 19f))
                    star(27f, 7f, 7f, art.mustard)
                }
                PlanAccess.ALL -> {
                    book(0f, 6f, 0.85f)
                    star(26f, 8f, 8f, art.mustard)
                }
                else -> book(0f, 0f, 1f)
            }
        }
    }
}

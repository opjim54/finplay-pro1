package com.example.ui.screens.games

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Strike Arena career rank (Mini Militia style). The game (WebView) reports XP after every match
 * through `AndroidStrike.onRankProgress`, the app persists it and shows the same badge in the
 * Games hub. On the next launch the app hands the stored XP back to the game, so the rank survives
 * WebView storage wipes and stays in sync with the app.
 */
object StrikeRankStore {
    data class Rank(val level: Int, val title: String, val minXp: Int, val color: Long)
    data class Progress(val xp: Int, val kills: Int, val rank: Rank, val next: Rank?, val fraction: Float)

    /** Must mirror MILITARY_RANKS in assets/strikearena/js/strike_weapons.js */
    val RANKS: List<Rank> = listOf(
        Rank(1, "Recruit", 0, 0xFF94A3B8),
        Rank(2, "Private", 150, 0xFFA3E635),
        Rank(3, "Private First Class", 400, 0xFF84CC16),
        Rank(4, "Lance Corporal", 750, 0xFF4ADE80),
        Rank(5, "Corporal", 1200, 0xFF22C55E),
        Rank(6, "Sergeant", 1800, 0xFFFACC15),
        Rank(7, "Staff Sergeant", 2600, 0xFFFBBF24),
        Rank(8, "Sergeant First Class", 3600, 0xFFF59E0B),
        Rank(9, "Master Sergeant", 4800, 0xFFFB923C),
        Rank(10, "First Sergeant", 6200, 0xFFF97316),
        Rank(11, "Sergeant Major", 8000, 0xFFEA580C),
        Rank(12, "Command Sergeant Major", 10000, 0xFFDC2626),
        Rank(13, "Second Lieutenant", 12500, 0xFF38BDF8),
        Rank(14, "First Lieutenant", 15500, 0xFF0EA5E9),
        Rank(15, "Captain", 19000, 0xFF3B82F6),
        Rank(16, "Major", 23000, 0xFF6366F1),
        Rank(17, "Lieutenant Colonel", 28000, 0xFF8B5CF6),
        Rank(18, "Colonel", 34000, 0xFFA855F7),
        Rank(19, "Brigadier General", 41000, 0xFFC084FC),
        Rank(20, "Major General", 49000, 0xFFE879F9),
        Rank(21, "Lieutenant General", 58000, 0xFFF472B6),
        Rank(22, "General", 70000, 0xFFFDE047)
    )

    private const val PREFS = "strike_arena_rank"
    private val _state = MutableStateFlow(progressFor(0, 0))
    val state: StateFlow<Progress> = _state.asStateFlow()
    @Volatile private var loaded = false

    fun progressFor(xp: Int, kills: Int): Progress {
        val safe = xp.coerceAtLeast(0)
        val idx = RANKS.indexOfLast { safe >= it.minXp }.coerceAtLeast(0)
        val cur = RANKS[idx]
        val next = RANKS.getOrNull(idx + 1)
        val frac = if (next == null) 1f else ((safe - cur.minXp).toFloat() / (next.minXp - cur.minXp)).coerceIn(0f, 1f)
        return Progress(safe, kills.coerceAtLeast(0), cur, next, frac)
    }

    fun load(context: Context): Progress {
        if (!loaded) {
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _state.value = progressFor(sp.getInt("xp", 0), sp.getInt("kills", 0))
            loaded = true
        }
        return _state.value
    }

    /** Never lets XP go backwards (protects against a stale WebView cache). Returns true on rank-up. */
    fun update(context: Context, xp: Int, kills: Int): Boolean {
        val before = load(context)
        val newXp = maxOf(before.xp, xp)
        val newKills = maxOf(before.kills, kills)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("xp", newXp).putInt("kills", newKills).apply()
        val after = progressFor(newXp, newKills)
        _state.value = after
        return after.rank.level > before.rank.level
    }
}

/** Draws the same insignia as the game: star → chevrons (+rockers) → bars → leaf/eagle → general stars. */
fun DrawScope.drawStrikeRankInsignia(level: Int, center: Offset, sizePx: Float) {
    val lv = level.coerceIn(1, 22)
    val s = sizePx / 22f
    val tier = when {
        lv <= 4 -> Color(0xFF64748B)
        lv <= 12 -> Color(0xFFB45309)
        lv <= 18 -> Color(0xFF1D4ED8)
        else -> Color(0xFF7C3AED)
    }
    val outline = Color(0xFF0B1220)
    val gold = Color(0xFFFDE047)
    fun p(x: Float, y: Float) = Offset(center.x + x * s, center.y + y * s)

    val shield = Path().apply {
        moveTo(p(-9f, -9f).x, p(-9f, -9f).y)
        lineTo(p(9f, -9f).x, p(9f, -9f).y)
        lineTo(p(9f, 3f).x, p(9f, 3f).y)
        quadraticBezierTo(p(9f, 9f).x, p(9f, 9f).y, p(0f, 11f).x, p(0f, 11f).y)
        quadraticBezierTo(p(-9f, 9f).x, p(-9f, 9f).y, p(-9f, 3f).x, p(-9f, 3f).y)
        close()
    }
    drawPath(shield, Brush.verticalGradient(listOf(tier.copy(alpha = 1f), tier.copy(red = tier.red * 0.75f, green = tier.green * 0.75f, blue = tier.blue * 0.75f)), startY = p(0f, -9f).y, endY = p(0f, 11f).y))
    drawPath(shield, outline, style = Stroke(width = 1.6f * s))

    fun star(cx: Float, cy: Float, r: Float) {
        val path = Path()
        for (i in 0 until 10) {
            val a = -PI / 2 + i * PI / 5
            val rr = if (i % 2 == 0) r else r * 0.45f
            val pt = p(cx + (cos(a) * rr).toFloat(), cy + (sin(a) * rr).toFloat())
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        path.close()
        drawPath(path, gold)
        drawPath(path, Color(0xFF78350F), style = Stroke(width = 0.8f * s))
    }
    fun chevron(y: Float) {
        val path = Path().apply {
            val a = p(-6f, y + 2f); moveTo(a.x, a.y)
            val b = p(0f, y - 2f); lineTo(b.x, b.y)
            val c = p(6f, y + 2f); lineTo(c.x, c.y)
            val d = p(6f, y + 4.2f); lineTo(d.x, d.y)
            val e = p(0f, y + 0.2f); lineTo(e.x, e.y)
            val f = p(-6f, y + 4.2f); lineTo(f.x, f.y)
            close()
        }
        drawPath(path, gold)
        drawPath(path, Color(0xFF78350F), style = Stroke(width = 0.8f * s))
    }

    when {
        lv == 1 -> star(0f, 0f, 4f)
        lv <= 12 -> {
            val chev = ((lv - 2) % 3) + 1
            for (i in 0 until chev) chevron(-6f + i * 4f)
            val rockers = (lv - 2) / 3
            for (r in 0 until rockers) {
                val arc = Path().apply {
                    val a = p(-6f, 5f + r * 2.4f); moveTo(a.x, a.y)
                    val c = p(0f, 9f + r * 2.4f); val e = p(6f, 5f + r * 2.4f)
                    quadraticBezierTo(c.x, c.y, e.x, e.y)
                }
                drawPath(arc, gold, style = Stroke(width = 1.6f * s, cap = StrokeCap.Round))
            }
        }
        lv <= 15 -> {
            val bars = lv - 12
            val col = if (lv == 13) Color(0xFFFCD34D) else Color(0xFFE2E8F0)
            for (i in 0 until bars) {
                val x = (i - (bars - 1) / 2f) * 5f
                drawRect(col, topLeft = p(x - 1.6f, -6f), size = Size(3.2f * s, 11f * s))
                drawRect(outline, topLeft = p(x - 1.6f, -6f), size = Size(3.2f * s, 11f * s), style = Stroke(0.8f * s))
            }
        }
        lv <= 18 -> {
            val col = if (lv == 16) Color(0xFFFCD34D) else Color(0xFFE2E8F0)
            drawOval(col, topLeft = p(-4.2f, -6.6f), size = Size(8.4f * s, 13.2f * s))
            drawOval(outline, topLeft = p(-4.2f, -6.6f), size = Size(8.4f * s, 13.2f * s), style = Stroke(0.8f * s))
            drawLine(outline, p(0f, -6f), p(0f, 6f), strokeWidth = 0.8f * s)
            if (lv == 18) { star(-6f, -5f, 2.4f); star(6f, -5f, 2.4f) }
        }
        else -> {
            val st = lv - 18
            for (i in 0 until st) {
                val x = (i - (st - 1) / 2f) * (if (st > 2) 4.4f else 6f)
                star(x, if (st > 2 && i % 2 == 1) 2f else -1f, if (st > 2) 2.8f else 3.6f)
            }
        }
    }
}

@Composable
fun StrikeRankInsignia(level: Int, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        drawStrikeRankInsignia(level, Offset(this.size.width / 2f, this.size.height / 2f - this.size.height * 0.03f), this.size.minDimension * 0.92f)
    }
}

/** Compact hub card: insignia + rank title + XP bar. */
@Composable
fun StrikeRankBadgeCard(isBn: Boolean, onOpen: () -> Unit = {}) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { StrikeRankStore.load(context) }
    val prog by StrikeRankStore.state.collectAsState()
    val rankColor = Color(prog.rank.color)
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0B1324),
        border = BorderStroke(1.2.dp, Brush.linearGradient(listOf(rankColor, Color(0xFFF59E0B)))),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.radialGradient(listOf(rankColor.copy(alpha = 0.35f), Color.Transparent))),
                contentAlignment = Alignment.Center
            ) {
                StrikeRankInsignia(level = prog.rank.level, size = 46.dp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (isBn) "স্ট্রাইক অ্যারেনা র‍্যাঙ্ক" else "STRIKE ARENA RANK",
                    color = Color(0xFF94A3B8),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "${prog.rank.title} • Lv ${prog.rank.level}",
                    color = rankColor,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                LinearProgressIndicator(
                    progress = { prog.fraction },
                    color = Color(0xFFF59E0B),
                    trackColor = Color(0xFF334155),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Text(
                    text = prog.next?.let {
                        if (isBn) "${prog.xp} / ${it.minXp} XP • পরের র‍্যাঙ্ক: ${it.title}"
                        else "${prog.xp} / ${it.minXp} XP • Next: ${it.title}"
                    } ?: (if (isBn) "${prog.xp} XP • সর্বোচ্চ র‍্যাঙ্ক" else "${prog.xp} XP • MAX RANK"),
                    color = Color(0xFFCBD5E1),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

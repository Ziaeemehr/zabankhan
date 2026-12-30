package com.ziaee.zabankhan.league

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.*

/** The stage keeps the logo's lapis in both themes, because its pictures and steps are drawn for it. */
internal val StageColor = Color(0xFF24418F)
internal val StageSoft = Color(0xFFDFE5F6)

/** The place in these lists is what the server stores: extend them only at the end. */
internal const val EMBLEMS_PER_CATEGORY = 6
internal val emblems = listOf(
    Res.drawable.league_emblem_comet_spark, Res.drawable.league_emblem_galaxy, Res.drawable.league_emblem_ringed_planet,
    Res.drawable.league_emblem_orbital, Res.drawable.league_emblem_astronaut_helmet, Res.drawable.league_emblem_spaceship,
    Res.drawable.league_emblem_electric, Res.drawable.league_emblem_big_wave, Res.drawable.league_emblem_peaks,
    Res.drawable.league_emblem_tornado, Res.drawable.league_emblem_volcano, Res.drawable.league_emblem_crystal_growth,
    Res.drawable.league_emblem_eagle_head, Res.drawable.league_emblem_tiger_head, Res.drawable.league_emblem_shark_jaws,
    Res.drawable.league_emblem_stag_head, Res.drawable.league_emblem_raven, Res.drawable.league_emblem_whale_tail,
    Res.drawable.league_emblem_spy, Res.drawable.league_emblem_ninja_head, Res.drawable.league_emblem_pirate_captain,
    Res.drawable.league_emblem_wizard_face, Res.drawable.league_emblem_samurai_helmet, Res.drawable.league_emblem_robot_helmet,
    Res.drawable.league_emblem_spiked_dragon_head, Res.drawable.league_emblem_griffin_symbol, Res.drawable.league_emblem_unicorn,
    Res.drawable.league_emblem_pegasus, Res.drawable.league_emblem_sea_serpent, Res.drawable.league_emblem_golem_head,
    Res.drawable.league_emblem_gamepad, Res.drawable.league_emblem_headphones, Res.drawable.league_emblem_skateboard,
    Res.drawable.league_emblem_boombox, Res.drawable.league_emblem_audio_cassette, Res.drawable.league_emblem_guitar,
)
internal val emblemColors = listOf(
    Color(0xFFA98BFF) to Color(0xFF4A1FB0), Color(0xFFFF7A6B) to Color(0xFF9C1230), Color(0xFF3FD69A) to Color(0xFF04604A),
    Color(0xFF4FE0E0) to Color(0xFF04647A), Color(0xFFFFC24D) to Color(0xFFA84A00), Color(0xFF5A6FC4) to Color(0xFF0C1440),
    Color(0xFFDFE6EF) to Color(0xFF66748A), Color(0xFFFFE27A) to Color(0xFFA87400), Color(0xFFF0A272) to Color(0xFF7A3414),
    Color(0xFFC4F1FF) to Color(0xFF3486B8), Color(0xFFD4FF4A) to Color(0xFF2F8A00), Color(0xFFFFA38F) to Color(0xFFC2384A),
    Color(0xFF6F97FF) to Color(0xFF14308C), Color(0xFFA9A6B4) to Color(0xFF3C3947), Color(0xFFE2C4FF) to Color(0xFF8150B8),
    Color(0xFFFFB03A) to Color(0xFFC21A06), Color(0xFF6D7178) to Color(0xFF16181C), Color(0xFFFF7AD0) to Color(0xFF96107A),
    Color(0xFFB8F7D4) to Color(0xFF2B9474), Color(0xFFE6D53A) to Color(0xFF8A7E00), Color(0xFFF0587A) to Color(0xFF5E0828),
    Color(0xFF8088FF) to Color(0xFF2A1F90), Color(0xFFF0DCB0) to Color(0xFF96743A), Color(0xFFCFDBEA) to Color(0xFF7D93B3),
)

/** What the emblem shows, for screen readers only: on screen the picture speaks for itself. */
@Composable internal fun emblemLabel(look: LeagueName): String {
    // A newer server may know more emblems than this version.
    val emblem = stringArrayResource(Res.array.league_emblems).getOrNull(look.emblem).orEmpty()
    val color = stringArrayResource(Res.array.league_colors).getOrNull(look.color).orEmpty()
    return stringResource(Res.string.league_name, emblem, color).trim()
}

/** A glossy hexagon in the color of the name. */
@Composable internal fun LeagueAvatar(name: LeagueName, size: Dp, modifier: Modifier = Modifier) {
    val (light, deep) = emblemColors.getOrElse(name.color) { emblemColors[0] }
    val glyph = painterResource(emblems.getOrElse(name.emblem) { emblems[0] })
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 104
        fun hexagon(scale: Float) = Path().apply {
            listOf(0f to -45f, 38f to -23f, 38f to 23f, 0f to 45f, -38f to 23f, -38f to -23f).forEachIndexed { index, (x, y) ->
                val point = Offset(center.x + x * scale * unit, center.y + (y * scale - 2) * unit)
                if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
            }
            close()
        }
        val rounded = Stroke(9 * unit, join = StrokeJoin.Round)
        val shape = hexagon(1f)
        val edge = lerp(deep, Color.Black, .4f)
        translate(top = 4 * unit) { drawPath(shape, edge); drawPath(shape, edge, style = rounded) }
        val face = Brush.linearGradient(listOf(light, deep), Offset(center.x - 20 * unit, 0f), Offset(center.x + 20 * unit, this.size.height))
        drawPath(shape, face); drawPath(shape, face, style = rounded)
        drawPath(hexagon(.92f), Color.White.copy(alpha = .38f), style = Stroke(2 * unit, join = StrokeJoin.Round))
        val side = 58 * unit
        fun glyph(down: Float, tint: Color) = translate(center.x - side / 2, center.y - side / 2 + (down - 2) * unit) {
            with(glyph) { draw(Size(side, side), colorFilter = ColorFilter.tint(tint)) }
        }
        glyph(3f, Color.Black.copy(alpha = .35f))
        glyph(0f, Color.White)
    }
}

@Composable internal fun LeaguePicture(picture: DrawableResource, size: Dp, modifier: Modifier = Modifier) =
    Image(painterResource(picture), null, modifier.size(size))

@Composable internal fun rankText(rank: Int, size: Int) =
    stringResource(Res.string.league_rank, formatReaderNumber(rank), formatReaderNumber(size))

/** Asks once on Home. Joining takes one tap, so what others will see stands right here. */
@Composable internal fun LeagueInvitation(busy: Boolean, error: String?, modifier: Modifier = Modifier, decline: () -> Unit, join: () -> Unit) {
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(StageColor).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LeaguePicture(Res.drawable.league_trophy, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.league_invite), color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.league_invite_body), color = StageSoft, style = MaterialTheme.typography.bodySmall)
            }
        }
        error?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(join, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy, colors = ButtonDefaults.buttonColors(Color.White, StageColor,
                Color.White.copy(alpha = .6f), StageColor)) { Text(stringResource(Res.string.league_invite_yes)) }
            TextButton(decline, Modifier.weight(1f).heightIn(min = 48.dp), enabled = !busy, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
                Text(stringResource(Res.string.league_invite_no))
            }
        }
    }
}

/** The way into the league on Home and Achievements. */
@Composable internal fun LeagueEntryRow(weekStart: String?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val state by LocalAppContainer.current.league.state.collectAsState()
    val table = state.league?.takeIf { it.week == weekStart }?.table.orEmpty()
    val rank = table.indexOfFirst { it.me } + 1
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(StageColor).clickable(onClick = onOpen)
        .heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LeaguePicture(Res.drawable.league_trophy, 38.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.league_entry), color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(when {
                !state.joined -> stringResource(Res.string.league_entry_join)
                rank == 0 -> stringResource(Res.string.league_entry_start)
                rank == 1 -> stringResource(Res.string.league_leader)
                else -> stringResource(Res.string.league_entry_rank, formatReaderNumber(rank), formatReaderNumber(table.size)) + " · " +
                    stringResource(Res.string.league_gap, formatReaderNumber(pointsToNextRank(table)), formatReaderNumber(rank - 1))
            }, color = StageSoft, style = MaterialTheme.typography.bodySmall)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color.White)
    }
}

/** The first three on a stage; the second stands on the reading side of the first. */
@Composable internal fun Podium(top: List<LeagueMember>, modifier: Modifier = Modifier, large: Boolean = false) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        for (place in listOf(1, 0, 2)) top.getOrNull(place)?.let { PodiumStep(it, place, large, Modifier.weight(1f)) }
    }
}

private class StepLook(val top: Color, val front: Color, val ink: Color, val medal: DrawableResource, val height: Int)
private val steps = listOf(
    StepLook(Color(0xFFFFF1D2), Color(0xFFF3CF8B), Color(0xFF5D3908), Res.drawable.league_medal1, 88),
    StepLook(Color(0xFFF2F5FD), Color(0xFFBCC9EC), Color(0xFF0F2560), Res.drawable.league_medal2, 72),
    StepLook(Color(0xFFEAF6F3), Color(0xFFA9D3CC), Color(0xFF163F3C), Res.drawable.league_medal3, 58),
)

@Composable private fun PodiumStep(member: LeagueMember, place: Int, large: Boolean, modifier: Modifier) {
    val look = steps[place]
    val emblem = emblemLabel(member.look)
    val label = stringResource(Res.string.league_podium_label, if (member.me) stringResource(Res.string.league_you, emblem) else emblem,
        formatReaderNumber(place + 1), formatReaderNumber(member.points))
    Column(modifier.clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
        LeagueAvatar(member.look, when { large -> if (place == 0) 104.dp else 84.dp; place == 0 -> 64.dp; else -> 54.dp })
        // Empty for strangers, but it keeps the three steps in line.
        Text(if (member.me) stringResource(Res.string.league_me) else "", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(14.dp)) {
            drawPath(Path().apply {
                moveTo(size.width * .1f, 0f); lineTo(size.width * .9f, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }, look.top)
        }
        Column(Modifier.fillMaxWidth().background(look.front).heightIn(min = (if (large) look.height * 3 / 2 else look.height).dp).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            LeaguePicture(look.medal, if (large) 50.dp else 30.dp)
            Text(formatReaderNumber(member.points), color = look.ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** Friends have names; a stranger of the weekly table is an emblem with points. */
@Composable internal fun RankRow(rank: Int, member: LeagueMember, friend: Boolean = false, hide: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val emblem = emblemLabel(member.look)
    val shown = member.name.takeIf { friend }
    val ink = if (member.me) colors.onPrimaryContainer else colors.onSurface
    val weight = if (member.me) FontWeight.Bold else FontWeight.Medium
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (member.me) colors.primaryContainer else Color.Transparent)
        .heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(formatReaderNumber(rank), Modifier.widthIn(min = 26.dp), color = ink, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        LeagueAvatar(member.look, 38.dp, Modifier.semantics { contentDescription = emblem })
        Text(when {
            member.me && shown != null -> stringResource(Res.string.league_you, shown)
            member.me -> stringResource(Res.string.league_me)
            else -> shown.orEmpty()
        }, Modifier.weight(1f), color = ink, fontWeight = weight, maxLines = 2, overflow = TextOverflow.Ellipsis,
            // Beside the emblem, also when the name runs the other way than the screen.
            textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left)
        Text(formatReaderNumber(member.points), color = ink, fontWeight = FontWeight.SemiBold)
        // The space stays without a button, so the points keep one column.
        if (friend) Box(Modifier.size(48.dp)) {
            if (hide != null && shown != null && !member.me) IconButton(hide) {
                Icon(Icons.Default.MoreVert, stringResource(Res.string.league_hide_name), tint = colors.onSurfaceVariant)
            }
        }
    }
}

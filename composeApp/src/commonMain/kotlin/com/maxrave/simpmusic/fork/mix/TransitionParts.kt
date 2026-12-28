/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.maxrave.simpmusic.ui.icon.KeyboardArrowDown
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import kotlin.math.roundToInt

/** The least that a finger should have to press. */
internal val TOUCH = 40.dp

/** The text around the drawing. */
@Composable
internal fun small(): TextStyle = typo().bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp)

/**
 * A chip of the overview. [label]: what it is called beyond what it shows. With [why] it is off, and a press tells the
 * reason.
 */
@Composable
internal fun MixChip(
    text: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    label: String? = null,
    why: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = why ?: onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        label = { Text(text, style = small(), color = LocalContentColor.current, maxLines = 1) },
        modifier =
            Modifier
                .alpha(if (why == null) 1f else 0.4f)
                .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label }),
    )
}

internal class Choice(val name: String, val picked: Boolean, val enabled: Boolean = true)

/** What is chosen, and a menu of what else there is, which closes when [of] is another. [pill]: on the edge of the drawing. */
@Composable
internal fun Choose(
    now: String,
    label: String,
    choices: List<Choice>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    of: Any? = null,
    pill: Boolean = false,
    onPick: (Int) -> Unit,
) {
    var open by remember(of) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (pill) 14.dp else 8.dp)
    val ink = if (pill) scheme.onSecondaryContainer else scheme.onSurface
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .clickable(enabled = enabled, onClickLabel = label) { open = true }
                .heightIn(min = TOUCH)
                .alpha(if (enabled) 1f else 0.4f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier =
                (if (pill) Modifier.background(scheme.secondaryContainer, shape) else Modifier.border(1.dp, scheme.outlineVariant, shape))
                    .padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
        ) {
            Text(
                text = now,
                style = small(),
                fontWeight = if (pill) FontWeight.Bold else null,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(SimpIcons.KeyboardArrowDown, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEachIndexed { index, choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = choice.name,
                            style = typo().bodyMedium,
                            fontWeight = if (choice.picked) FontWeight.Bold else null,
                            color = if (choice.picked) scheme.primary else LocalContentColor.current,
                        )
                    },
                    enabled = choice.enabled,
                    onClick = {
                        open = false
                        onPick(index)
                    },
                )
            }
        }
    }
}

/** What was typed as a number that isn't below 0; a comma is a point. */
internal fun number(typed: String): Double? = typed.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

/** "2", "0.5". */
internal fun figure(number: Double): String = number.toString().removeSuffix(".0")

/**
 * A number to type, told once it is done or left. [of]: what it is about; what was typed for something else is dropped.
 * [live]: told while it is typed, for a button beside it: a tap on that doesn't leave the field.
 */
@Composable
internal fun NumberField(
    value: Double,
    label: String,
    of: Any? = null,
    enabled: Boolean = true,
    live: Boolean = false,
    onDone: (Double) -> Unit,
) {
    var typed by remember(value, of, enabled) { mutableStateOf(figure(value)) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val scheme = MaterialTheme.colorScheme
    val ink = scheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
    BasicTextField(
        value = typed,
        onValueChange = {
            typed = it
            if (live) number(it)?.takeIf { typing -> typing != value }?.let(onDone)
        },
        enabled = enabled,
        singleLine = true,
        textStyle = small().copy(color = ink),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier =
            Modifier
                .onFocusChanged {
                    if (focused && !it.isFocused) {
                        val done = number(typed)
                        typed = figure(value)
                        if (done != null && done != value) onDone(done)
                    }
                    focused = it.isFocused
                }.semantics { contentDescription = label },
        decorationBox = { field ->
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier =
                    Modifier
                        .width(56.dp)
                        .height(TOUCH)
                        .border(1.dp, scheme.outlineVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp),
            ) { field() }
        },
    )
}

/** A small coloured mark: a square for a sound, a bar for a line. */
@Composable
internal fun Mark(
    color: Color,
    bar: Boolean,
) = Box(Modifier.size(width = if (bar) 3.dp else 10.dp, height = if (bar) 12.dp else 10.dp).background(color, RoundedCornerShape(2.dp)))

/** The mark of a lane; the volume has one for each song. */
@Composable
internal fun LaneMark(lane: String) {
    val inks = mixInks()
    val color = inks.lane(lane)
    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        for (each in if (color == null) listOf(inks.from, inks.to) else listOf(color)) Mark(each, bar = true)
    }
}

/** Has [y] and [x], in pixels, in its middle, but stays inside. It counts from the left in every language, as the drawing does. */
internal fun Modifier.centredAt(
    x: Float,
    y: Float,
): Modifier =
    layout { measurable, constraints ->
        val placed = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val left = (x - placed.width / 2f).roundToInt().coerceIn(0, (constraints.maxWidth - placed.width).coerceAtLeast(0))
        layout(constraints.maxWidth, placed.height) { placed.place(left, (y - placed.height / 2f).roundToInt()) }
    }

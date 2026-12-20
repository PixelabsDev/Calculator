package com.example

import android.text.format.DateFormat
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.calculator.ExpressionFormatter
import com.example.data.HistoryEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun rememberHistoryDrawerState(): HistoryDrawerState {
    val scope = rememberCoroutineScope()
    val saver = Saver<HistoryDrawerState, Boolean>(
        save = { it.isOpen },
        restore = { HistoryDrawerState(scope, it) }
    )
    return rememberSaveable(saver = saver) { HistoryDrawerState(scope, false) }
}

@Stable
internal class HistoryDrawerState(private val scope: CoroutineScope, initiallyOpen: Boolean) {
    var isOpen by mutableStateOf(initiallyOpen)
        private set

    // Relative to the space below the toolbar. Only the graphics layer reads this every frame.
    var offset by mutableFloatStateOf(if (initiallyOpen) 0f else -1f)
        private set
    val visible by derivedStateOf { isOpen || offset > -1f }
    var heightPx by mutableFloatStateOf(1f)
    private var animation: Job? = null

    fun drag(delta: Float, fromHandle: Boolean) {
        animation?.cancel()
        offset = (offset + delta / heightPx).coerceIn(-1f, if (fromHandle) 1f else 0f)
    }

    fun settle(fromHandle: Boolean, velocity: Float, distanceThreshold: Float, flingThreshold: Float) {
        val travel = (offset - if (fromHandle) 0f else -1f) * heightPx
        val open = when {
            !fromHandle && abs(velocity) >= flingThreshold -> velocity > 0f
            !fromHandle -> travel >= distanceThreshold
            abs(velocity) >= flingThreshold -> velocity * travel < 0f
            else -> abs(travel) < distanceThreshold
        }
        moveTo(open, velocity)
    }

    fun moveTo(open: Boolean, velocity: Float = 0f) {
        animation?.cancel()
        isOpen = open
        // A downward swipe on the badge continues off the bottom. Other closes retract upward.
        val target = if (open) 0f else if (offset > 0f) 1f else -1f
        animation = scope.launch {
            animate(
                initialValue = offset,
                targetValue = target,
                initialVelocity = velocity / heightPx,
                animationSpec = spring(stiffness = 450f)
            ) { value, _ ->
                offset = value.coerceIn(-1f, 1f)
            }
            if (!open) offset = -1f
        }
    }
}

@Composable
internal fun Modifier.historyDrag(state: HistoryDrawerState, fromHandle: Boolean = false): Modifier {
    val density = LocalDensity.current
    return draggable(
        state = rememberDraggableState { state.drag(it, fromHandle) },
        orientation = Orientation.Vertical,
        onDragStopped = { velocity ->
            with(density) {
                val threshold = if (fromHandle) 32.dp.toPx() else minOf(64.dp.toPx(), state.heightPx * 0.15f)
                state.settle(fromHandle, velocity, threshold, 600.dp.toPx())
            }
        }
    )
}

@Composable
internal fun HistoryDrawer(
    state: HistoryDrawerState,
    entries: List<HistoryEntry>,
    locale: Locale,
    expression: String,
    onSelect: (HistoryEntry) -> Unit,
    onLoadMore: (Int) -> Unit,
    onClear: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxSize().graphicsLayer { translationY = state.offset * size.height },
        color = colors.surface
    ) {
        Column {
            if (entries.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.history_empty_state), color = colors.onSurfaceVariant)
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.history_title), style = MaterialTheme.typography.titleLarge)
                    val clearLabel = stringResource(R.string.menu_clear_history)
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier.semantics { contentDescription = clearLabel }.testTag("history_clear_button")
                    ) {
                        TrashIcon(color = colors.onSurfaceVariant)
                    }
                }
                HistoryList(entries, locale, onSelect, onLoadMore, Modifier.weight(1f))
            }
            HistoryHandle(state, expression, locale)
        }
    }
}

// Apply each instant's own UTC offset so a daylight-saving change never splits a day.
private fun TimeZone.localDay(timestamp: Long): Long =
    Math.floorDiv(timestamp + getOffset(timestamp), TimeUnit.DAYS.toMillis(1))

@Composable
private fun HistoryList(
    entries: List<HistoryEntry>,
    locale: Locale,
    onSelect: (HistoryEntry) -> Unit,
    onLoadMore: (Int) -> Unit,
    modifier: Modifier
) {
    val today = stringResource(R.string.history_today)
    val zone = remember { TimeZone.getDefault() }
    val currentDay = zone.localDay(System.currentTimeMillis())
    val dates = remember(locale) {
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "dMMMM"), locale)
    }
    LazyColumn(
        modifier.fillMaxWidth().testTag("history_list"),
        reverseLayout = true,
        verticalArrangement = Arrangement.Bottom
    ) {
        // The DAO returns newest first. The next entry is the one immediately above this row.
        itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
            if (index == entries.lastIndex) {
                LaunchedEffect(entries.size) { onLoadMore(entries.size) }
            }
            val older = entries.getOrNull(index + 1)?.timestamp
            val dateHeading = remember(entry.timestamp, older, dates, today, currentDay) {
                val day = zone.localDay(entry.timestamp)
                when {
                    older != null && zone.localDay(older) == day -> null
                    day == currentDay -> today
                    else -> dates.format(Date(entry.timestamp))
                }
            }
            // Reverse whole rows, never the heading and calculation within a row.
            Column {
                if (dateHeading != null) {
                    Text(
                        dateHeading,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(
                    Modifier.fillMaxWidth().clickable { onSelect(entry) }
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    entry.isRadMode?.let { radians ->
                        Text(if (radians) "RAD" else "DEG", style = MaterialTheme.typography.labelSmall)
                    }
                    Text(
                        remember(entry.expression, locale) { ExpressionFormatter.formatForDisplay(entry.expression, locale) },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End
                    )
                    Text(
                        remember(entry.result, locale) { ExpressionFormatter.formatResultForDisplay(entry.result, locale) },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryHandle(state: HistoryDrawerState, expression: String, locale: Locale) {
    val colors = MaterialTheme.colorScheme
    val closeLabel = stringResource(R.string.history_return_to_keypad)
    val text = remember(expression, locale) {
        ExpressionFormatter.formatForDisplay(expression.ifEmpty { "0" }, locale)
    }
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = colors.surfaceContainerHigh
    ) {
        Column(
            Modifier.fillMaxWidth().testTag("history_bottom_handle")
                .historyDrag(state, fromHandle = true)
                .clickable(role = Role.Button, onClickLabel = closeLabel) { state.moveTo(false) }
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).width(36.dp).height(4.dp)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.45f), CircleShape)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(R.string.history_current_expression),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
                Text(
                    text,
                    modifier = Modifier.weight(1f).wrapContentWidth(Alignment.End)
                        .horizontalScroll(rememberScrollState(), reverseScrolling = true),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    fontSize = if (text.length > 12) 20.sp else 28.sp
                )
            }
        }
    }
}

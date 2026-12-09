package com.sangeeta.careersync.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sangeeta.careersync.app.ui.theme.Space

internal enum class Glyph { Home, Resume, Applications, Profile, Link }

@Composable
internal fun LineIcon(glyph: Glyph, size: Dp = 24.dp) {
    val color = androidx.compose.material3.LocalContentColor.current
    Canvas(Modifier.size(size)) {
        fun point(x: Float, y: Float) = Offset(x * this.size.width / 24, y * this.size.height / 24)
        val stroke = Stroke(width = this.size.width / 13, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x: Float, y: Float, toX: Float, toY: Float) =
            drawLine(color, point(x, y), point(toX, toY), stroke.width, StrokeCap.Round)
        fun outline(vararg coordinates: Float) {
            val path = Path().apply {
                val start = point(coordinates[0], coordinates[1])
                moveTo(start.x, start.y)
                for (index in 2 until coordinates.size step 2) {
                    val end = point(coordinates[index], coordinates[index + 1])
                    lineTo(end.x, end.y)
                }
            }
            drawPath(path, color, style = stroke)
        }
        when (glyph) {
            Glyph.Home -> {
                outline(3f, 11f, 12f, 4f, 21f, 11f, 19f, 11f, 19f, 20f, 5f, 20f, 5f, 11f)
                outline(10f, 20f, 10f, 14f, 14f, 14f, 14f, 20f)
            }
            Glyph.Resume -> {
                outline(5f, 3f, 14f, 3f, 19f, 8f, 19f, 21f, 5f, 21f, 5f, 3f)
                outline(14f, 3f, 14f, 8f, 19f, 8f)
                line(8f, 12f, 16f, 12f)
                line(8f, 16f, 15f, 16f)
            }
            Glyph.Applications -> {
                drawRoundRect(color, point(3f, 8f), Size(this.size.width * .75f, this.size.height * .5f),
                    CornerRadius(stroke.width), style = stroke)
                outline(8f, 8f, 8f, 4f, 16f, 4f, 16f, 8f)
                line(3f, 13f, 21f, 13f)
            }
            Glyph.Profile -> {
                drawCircle(color, this.size.width / 6, point(12f, 8f), style = stroke)
                outline(4f, 21f, 5f, 17f, 8f, 15f, 16f, 15f, 19f, 17f, 20f, 21f)
            }
            Glyph.Link -> {
                outline(11f, 8f, 15f, 4f, 19f, 4f, 21f, 7f, 20f, 11f, 16f, 15f)
                outline(13f, 16f, 9f, 20f, 5f, 20f, 3f, 17f, 4f, 13f, 8f, 9f)
                line(8f, 16f, 16f, 8f)
            }
        }
    }
}

@Composable
internal fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = Space.maxContent).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = Space.large, vertical = Space.section),
            verticalArrangement = Arrangement.spacedBy(Space.medium), content = content,
        )
    }
}

@Composable
internal fun ScreenTitle(title: String, description: String? = null) {
    Text(title, style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
    if (description != null) Text(description, style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large),
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.padding(Space.large), verticalArrangement = Arrangement.spacedBy(Space.small), content = content)
    }
}

@Composable
internal fun FeaturePanel(glyph: Glyph, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraLarge
    Box(
        Modifier.fillMaxWidth().clip(shape).background(
            Brush.linearGradient(listOf(colors.primaryContainer, colors.surface, colors.surface)),
        ).border(1.dp, colors.outlineVariant, shape),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * .9f, size.height * .16f)
            val ring = size.width * .14f
            for (radius in listOf(ring, ring * 1.45f, ring * 1.9f)) {
                drawCircle(colors.primary.copy(alpha = .10f), radius, center, style = Stroke(1.dp.toPx()))
            }
        }
        Column(Modifier.padding(Space.large), verticalArrangement = Arrangement.spacedBy(Space.medium)) {
            IconTile(glyph)
            content()
        }
    }
}

@Composable
internal fun PrimaryAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun StatusMessage(message: String, error: Boolean = false) {
    Text(message, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
internal fun LoadingState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.medium)) {
            CircularProgressIndicator()
            StatusMessage(message)
        }
    }
}

@Composable
internal fun IconTile(glyph: Glyph) {
    Box(
        Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer,
        ) { LineIcon(glyph, 28.dp) }
    }
}

package com.synthesis.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Reflow the existing controls when equal columns cannot fit readable text. */
@Composable
internal fun ScientificActionGroup(
    tag: String,
    minimumInlineWidth: Dp = 432.dp,
    actions: @Composable (Modifier) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(tag)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth < minimumInlineWidth * scale) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                actions(Modifier.fillMaxWidth().heightIn(min = 48.dp))
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions(Modifier.weight(1f).heightIn(min = 48.dp))
            }
        }
    }
}

internal val ScientificActionPadding
    get() = PaddingValues(horizontal = 10.dp, vertical = 6.dp)

/** A long provenance pill must not steal width from the object name. */
@Composable
internal fun ScientificResultHeading(
    tag: String,
    minimumInlineWidth: Dp = 420.dp,
    title: @Composable (Modifier) -> Unit,
    badge: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag(tag)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth < minimumInlineWidth * scale) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                title(Modifier.fillMaxWidth())
                badge()
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                title(Modifier.weight(1f))
                Box(Modifier.weight(0.65f), contentAlignment = Alignment.TopEnd) { badge() }
            }
        }
    }
}

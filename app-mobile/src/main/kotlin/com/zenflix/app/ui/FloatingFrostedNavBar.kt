package com.zenflix.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

data class FloatingNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

/**
 * Floating frosted-glass pill navigation dock using Haze backdrop blur over scrolling content,
 * falling back cleanly to smoked translucent glass when Lite Graphics Mode is enabled.
 */
@Composable
fun FloatingFrostedNavBar(
    tabs: List<FloatingNavTab>,
    currentRoute: String?,
    hazeState: HazeState,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLite = LocalLiteMode.current
    val glassTintColor = Color(0xFF0E1420).copy(alpha = if (isLite) 0.92f else 0.68f)
    val rimBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.06f)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .shadow(
                    elevation = 18.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.65f),
                    spotColor = Color.Black.copy(alpha = 0.65f)
                )
                .clip(CircleShape)
                .hazeEffect(state = hazeState) {
                    blurEnabled = !isLite
                    blurRadius = 24.dp
                    noiseFactor = 0.06f
                    tints = listOf(HazeTint(glassTintColor))
                    fallbackTint = HazeTint(Color(0xFF0E1420).copy(alpha = 0.92f))
                }
                .border(width = 1.dp, brush = rimBrush, shape = CircleShape)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = currentRoute == tab.route
                val capsuleColor = if (selected) Color.White.copy(alpha = 0.15f) else Color.Transparent
                val contentColor = if (selected) Color.White else ZenflixColors.OnSurfaceMuted
                val interactionSource = remember { MutableInteractionSource() }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(capsuleColor)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = 0.75.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.22f),
                                            Color.White.copy(alpha = 0.04f)
                                        )
                                    ),
                                    shape = CircleShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab.route) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) tab.selectedIcon else tab.icon,
                        contentDescription = tab.label,
                        tint = contentColor,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
        }
    }
}

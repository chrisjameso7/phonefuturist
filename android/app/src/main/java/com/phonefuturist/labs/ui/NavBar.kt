package com.phonefuturist.labs.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonefuturist.labs.i18n.I18n

/** The three pages in the bar. PF Bench has the round button beside it; the full list of tests opens from Home. */
private val barTabs = listOf(Tab.Home, Tab.Compare, Tab.History)

/** The floating menu: pages in a pill, and the round blue button that goes to PF Bench. [glass] is what the pill is made of. */
@Composable
fun NavBar(current: Tab, onSelect: (Tab) -> Unit, glass: Modifier, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.weight(1f).height(64.dp).then(glass).border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), CircleShape),
        ) {
            barTabs.forEach { t ->
                val on = t == current
                val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, spring(stiffness = 400f), label = "tint")
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable { onSelect(t) }.semantics { role = Role.Tab; selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    Icon(t.icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
                    Text(t.label, color = tint, style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val press = remember { MutableInteractionSource() }
        val pressed by press.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
        Box(
            Modifier.graphicsLayer { scaleX = scale; scaleY = scale }.size(64.dp).clip(CircleShape).background(Color(0xFF128FFF))
                .clickable(interactionSource = press, indication = null, role = Role.Button) { onSelect(Tab.Bench) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Bolt, contentDescription = I18n.t("Run PF Bench"), tint = Color(0xFF0A0A0B), modifier = Modifier.size(30.dp)) }
    }
}

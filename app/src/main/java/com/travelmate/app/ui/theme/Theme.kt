package com.travelmate.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Teal = Color(0xFF0B7A75)
private val TealLight = Color(0xFF5FD3C8)

private val LightColors = lightColorScheme(
    primary = Teal, onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFEA), onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF4A6360), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E8E3), onSecondaryContainer = Color(0xFF0B1F1D),
    background = Color(0xFFF6F8F9), onBackground = Color(0xFF16201F),
    surface = Color.White, onSurface = Color(0xFF16201F),
    surfaceVariant = Color(0xFFE6EEEC), onSurfaceVariant = Color(0xFF4A5856),
    error = Color(0xFFC62828), outline = Color(0xFFB7C4C1),
)

private val DarkColors = darkColorScheme(
    primary = TealLight, onPrimary = Color(0xFF00201E),
    primaryContainer = Color(0xFF0F4F4B), onPrimaryContainer = Color(0xFFCDEFEA),
    secondary = Color(0xFF9CCFC8), onSecondary = Color(0xFF0B1F1D),
    secondaryContainer = Color(0xFF2B4440), onSecondaryContainer = Color(0xFFCDE8E4),
    background = Color(0xFF0F1415), onBackground = Color(0xFFE3EAE9),
    surface = Color(0xFF182022), onSurface = Color(0xFFE3EAE9),
    surfaceVariant = Color(0xFF26312F), onSurfaceVariant = Color(0xFFB4C2BF),
    error = Color(0xFFFF8A80), outline = Color(0xFF4A5856),
)

private val AppTypography = Typography(
    headlineMedium = TextStyleDefaults.big(30),
    headlineSmall = TextStyleDefaults.big(24),
    titleLarge = TextStyleDefaults.big(20),
    titleMedium = TextStyleDefaults.mid(17),
    titleSmall = TextStyleDefaults.mid(15),
)

private object TextStyleDefaults {
    fun big(size: Int) = androidx.compose.ui.text.TextStyle(fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.Bold)
    fun mid(size: Int) = androidx.compose.ui.text.TextStyle(fontSize = size.sp, lineHeight = (size + 5).sp, fontWeight = FontWeight.SemiBold)
}

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

/** Follows the phone's light or dark setting. */
@Composable
fun TravelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}

/** A rounded card with a title, used for every block of content so screens feel consistent. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = accent ?: MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

/**
 * The header at the top of every page: the same teal gradient as the Home dashboard, a round icon, the page title and one line saying
 * what the page is for. Putting this first on each screen is what makes all the tabs look like one app.
 */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val brush = androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(Color(0xFF12A39C), Color(0xFF0B6B66), Color(0xFF053F3C)),
        start = androidx.compose.ui.geometry.Offset(0f, 0f), end = androidx.compose.ui.geometry.Offset(900f, 320f),
    )
    Row(
        modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp)
            .clip(MaterialTheme.shapes.large).background(brush).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) androidx.compose.material3.Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Color(0x33FFFFFF)) {
            androidx.compose.material3.Icon(icon, null, tint = Color.White, modifier = Modifier.padding(10.dp).size(24.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xCCFFFFFF))
        }
        trailing?.invoke()
    }
}

/** A heading between cards ("Countries", "History"), the same on every page. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, modifier = modifier.padding(top = 6.dp))
}

/** A short note in a quiet colour, for empty lists and hints. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primaryContainer, onColor: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    Row(
        modifier.then(Modifier.padding(0.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Surface(shape = RoundedCornerShape(50), color = color) {
            Text(text, Modifier.padding(horizontal = 12.dp, vertical = 5.dp), color = onColor, style = MaterialTheme.typography.labelLarge)
        }
    }
}

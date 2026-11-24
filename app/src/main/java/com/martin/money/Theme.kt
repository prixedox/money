package com.martin.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val CoralDeep = Color(0xFFE11D48)

private val Light = lightColorScheme(
    primary = Coral, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE4E6), onPrimaryContainer = Color(0xFF881337),
    secondary = IncomeBlue, secondaryContainer = Color(0xFFFFE4E6), onSecondaryContainer = Color(0xFF881337),
    background = Color(0xFFF6F6F9), surface = Color(0xFFF6F6F9), surfaceContainer = Color.White,
    surfaceVariant = Color(0xFFEEEEF3), onSurfaceVariant = Color(0xFF6B6B78),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Light,
        shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content,
    )
}

@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) { content() }
}

@Composable
fun GradientCard(modifier: Modifier = Modifier, colors: List<Color> = listOf(Coral, CoralDeep), content: @Composable BoxScope.() -> Unit) {
    Box(modifier.clip(MaterialTheme.shapes.large).background(Brush.linearGradient(colors)), content = content)
}

/** Icon for well-known category names (Czech or English); anything else gets a generic tag. */
fun categoryIcon(name: String?): ImageVector {
    val n = name.orEmpty().lowercase()
    return when {
        n.isEmpty() -> Icons.Default.SwapHoriz
        listOf("food", "jídlo", "potrav", "restaur", "lunch", "oběd", "groceries").any { it in n } -> Icons.Default.Restaurant
        listOf("transport", "doprava", "car", "auto", "fuel", "benzín", "mhd").any { it in n } -> Icons.Default.DirectionsCar
        listOf("hous", "bydlení", "rent", "nájem", "home", "energ").any { it in n } -> Icons.Default.Home
        listOf("shop", "nákup", "cloth", "oblečení").any { it in n } -> Icons.Default.ShoppingBag
        listOf("health", "zdraví", "lékař", "pharm", "lékárna").any { it in n } -> Icons.Default.LocalHospital
        listOf("entertain", "zábava", "kino", "movie", "fun").any { it in n } -> Icons.Default.Movie
        listOf("gift", "dárk").any { it in n } -> Icons.Default.CardGiftcard
        listOf("salary", "výplata", "mzda", "plat").any { it in n } -> Icons.Default.Payments
        listOf("bonus", "odměn").any { it in n } -> Icons.Default.EmojiEvents
        listOf("sport", "gym", "fitness").any { it in n } -> Icons.Default.FitnessCenter
        listOf("travel", "cestování", "dovolená", "holiday").any { it in n } -> Icons.Default.Flight
        listOf("phone", "telefon", "internet").any { it in n } -> Icons.Default.PhoneAndroid
        listOf("edu", "vzdělá", "book", "kniha").any { it in n } -> Icons.Default.School
        listOf("invest").any { it in n } -> Icons.Default.ShowChart
        else -> Icons.Default.Sell
    }
}

@Composable
fun IconBubble(icon: ImageVector, color: Color, size: Dp = 40.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size(size * 0.5f))
    }
}

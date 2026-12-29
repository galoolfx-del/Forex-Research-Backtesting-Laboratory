package com.forexlab.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.*

object Spacing { val small = 8.dp; val medium = 16.dp; val large = 24.dp }
object Routes { const val CHART = "chart" }

private val colors = darkColorScheme(primary = Color(0xFF4C9AFF), background = Color(0xFF0E1116),
    surface = Color(0xFF161B22), error = Color(0xFFFF6B6B))
private val type = Typography(
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp))

@Composable
fun LabTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, typography = type) {
    Surface(Modifier.fillMaxSize(), content = content)
}

@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxSize().padding(Spacing.medium), Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
    }

@Composable
fun LabNavigation() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = Routes.CHART, modifier = Modifier.safeDrawingPadding()) {
        composable(Routes.CHART) {
            Column { CsvCheck(); EmptyState("No chart data yet") }
        }
    }
}

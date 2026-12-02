package com.nexustv.player.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.nexustv.player.domain.model.StartScreen
import com.nexustv.player.ui.LocalContainer
import com.nexustv.player.ui.navigation.Routes
import com.nexustv.player.ui.theme.Brand
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(nav: NavController) {
    val container = LocalContainer.current
    val scale = remember { Animatable(0.7f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        scale.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, tween(600))
        delay(900)
        val start = container.settings.current().startScreen
        nav.navigate(Routes.HOME) { popUpTo(Routes.SPLASH) { inclusive = true } }
        val extra = when (start) {
            StartScreen.HOME -> null
            StartScreen.CHANNELS -> Routes.BROWSE_BASE
            StartScreen.GUIDE -> Routes.GUIDE
            StartScreen.LIBRARY -> Routes.LIBRARY
        }
        if (extra != null) nav.navigate(extra) { launchSingleTop = true }
    }

    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(listOf(Brand.Violet.copy(alpha = 0.28f), Brand.Cyan.copy(alpha = 0.08f), MaterialTheme.colorScheme.background), radius = 1100f)
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.alpha(alpha.value).scale(scale.value), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(92.dp).clip(RoundedCornerShape(28.dp)).background(Brand.gradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color(0xFF05070C), modifier = Modifier.size(56.dp))
            }
            Spacer(Modifier.height(22.dp))
            Text("NEXUS TV", style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 6.sp, brush = Brand.horizontal))
            Spacer(Modifier.height(6.dp))
            Text("Live television, beautifully", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(36.dp))
            LinearProgressIndicator(Modifier.width(120.dp), color = Brand.Cyan, trackColor = Color.White.copy(alpha = 0.08f))
        }
    }
}

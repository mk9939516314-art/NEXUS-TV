package com.nexustv.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexustv.player.domain.CountryResolver
import com.nexustv.player.domain.model.CategoryInfo
import com.nexustv.player.domain.model.CountryInfo
import com.nexustv.player.ui.theme.Brand

fun categoryIcon(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        "news" in n -> Icons.Filled.Public
        "movie" in n || "film" in n -> Icons.Filled.Movie
        "sport" in n -> Icons.Filled.SportsSoccer
        "music" in n -> Icons.Filled.MusicNote
        "kid" in n || "animation" in n || "family" in n -> Icons.Filled.ChildCare
        "educat" in n -> Icons.Filled.School
        "document" in n -> Icons.Filled.Explore
        "relig" in n -> Icons.Filled.Spa
        "entertain" in n || "general" in n -> Icons.Filled.Theaters
        else -> Icons.Filled.Category
    }
}

fun categoryColors(name: String): List<Color> = Brand.palette[Math.floorMod(name.lowercase().hashCode(), Brand.palette.size)]

@Composable
fun CategoryCard(info: CategoryInfo, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(18.dp)).background(Brush.linearGradient(categoryColors(info.name).map { it.copy(alpha = 0.85f) }))
            .clickable(onClick = onClick).padding(14.dp)
    ) {
        Icon(categoryIcon(info.name), null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(26.dp).align(Alignment.TopEnd))
        Column(Modifier.align(Alignment.BottomStart).padding(top = 28.dp)) {
            Text(info.name, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${info.count} channels", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
        }
    }
}

@Composable
fun CountryChip(info: CountryInfo, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.glass(RoundedCornerShape(50), 0.06f).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(CountryResolver.flag(info.code), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(info.name, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Text("${info.count}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

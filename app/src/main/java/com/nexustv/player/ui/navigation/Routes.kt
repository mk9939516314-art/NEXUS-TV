package com.nexustv.player.ui.navigation

import android.net.Uri
import androidx.navigation.NavController
import com.nexustv.player.di.AppContainer
import com.nexustv.player.domain.model.Channel

object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val BROWSE = "browse?country={country}&category={category}"
    const val BROWSE_BASE = "browse"
    const val SEARCH = "search"
    const val GUIDE = "guide"
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val PLAYER = "player/{id}"

    fun player(id: String) = "player/$id"
    fun browse(country: String? = null, category: String? = null): String {
        val q = buildList {
            country?.let { add("country=${Uri.encode(it)}") }
            category?.let { add("category=${Uri.encode(it)}") }
        }
        return if (q.isEmpty()) BROWSE_BASE else "$BROWSE_BASE?${q.joinToString("&")}"
    }
}

/** Opens the player for [channel]; [queue] is the list used for previous/next. */
fun NavController.play(container: AppContainer, channel: Channel, queue: List<Channel>) {
    container.playback.setQueue(queue)
    navigate(Routes.player(channel.id)) { launchSingleTop = true }
}

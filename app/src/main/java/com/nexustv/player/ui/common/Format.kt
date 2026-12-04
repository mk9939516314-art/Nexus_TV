package com.nexustv.player.ui.common

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.BusinessCenter
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Museum
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.TheaterComedy
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Format {
    fun relative(time: Long?, now: Long = System.currentTimeMillis()): String {
        if (time == null || time <= 0) return "never"
        val diff = now - time
        if (diff < 0) return "just now"
        val min = TimeUnit.MILLISECONDS.toMinutes(diff)
        return when {
            min < 1 -> "just now"
            min < 60 -> "$min min ago"
            min < 60 * 24 -> "${min / 60} h ago"
            min < 60 * 24 * 7 -> "${min / (60 * 24)} d ago"
            else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(time))
        }
    }

    fun clock(time: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(time))

    fun watchTime(ms: Long): String {
        val min = TimeUnit.MILLISECONDS.toMinutes(ms)
        return when {
            min < 1 -> "under a minute"
            min < 60 -> "$min min"
            else -> "${min / 60} h ${min % 60} min"
        }
    }

    fun mmss(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun count(n: Int): String = String.format(Locale.getDefault(), "%,d", n)

    fun initials(name: String): String {
        val words = name.split(' ', '-', '_').filter { it.isNotBlank() && it.first().isLetterOrDigit() }
        return when {
            words.isEmpty() -> "TV"
            words.size == 1 -> words[0].take(2).uppercase(Locale.ROOT)
            else -> (words[0].take(1) + words[1].take(1)).uppercase(Locale.ROOT)
        }
    }
}

fun categoryIcon(category: String?): ImageVector = when (category?.lowercase(Locale.ROOT)) {
    "news" -> Icons.Rounded.Newspaper
    "entertainment" -> Icons.Rounded.Theaters
    "movies" -> Icons.Rounded.Movie
    "sports" -> Icons.Rounded.SportsSoccer
    "music" -> Icons.Rounded.MusicNote
    "kids" -> Icons.Rounded.ChildCare
    "animation" -> Icons.Rounded.Animation
    "education" -> Icons.Rounded.School
    "documentary" -> Icons.Rounded.VideoLibrary
    "religious" -> Icons.Rounded.SelfImprovement
    "general" -> Icons.Rounded.Tv
    "business" -> Icons.Rounded.BusinessCenter
    "comedy" -> Icons.Rounded.TheaterComedy
    "cooking" -> Icons.Rounded.Restaurant
    "culture" -> Icons.Rounded.Museum
    "family" -> Icons.Rounded.FamilyRestroom
    "science" -> Icons.Rounded.Science
    "shopping" -> Icons.Rounded.ShoppingBag
    "travel" -> Icons.Rounded.Flight
    "weather" -> Icons.Rounded.WbSunny
    "legislative" -> Icons.Rounded.Gavel
    "outdoor" -> Icons.Rounded.Landscape
    "relax", "lifestyle" -> Icons.Rounded.Spa
    "auto" -> Icons.Rounded.DirectionsCar
    "series" -> Icons.Rounded.LiveTv
    else -> Icons.Rounded.Category
}

fun Context.findActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

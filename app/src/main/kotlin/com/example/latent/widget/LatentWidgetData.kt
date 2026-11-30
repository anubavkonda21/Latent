package com.example.latent.widget

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class WidgetLeaderRow(
    val handle: String,
    val hours: Float,
    val isCurrentUser: Boolean = false,
)

@Serializable
data class WidgetSnapshot(
    val isSignedIn: Boolean = false,
    val userHandle: String = "",
    val todayMinutes: Int = 0,
    val goalMinutes: Int = 60,
    val todaySessionsCount: Int = 0,
    val streakWeeks: Int = 0,
    val activeGroupName: String = "",
    val leaderboardTop: List<WidgetLeaderRow> = emptyList(),
    val latestFeedAuthor: String = "",
    val latestFeedTag: String = "",
    val latestFeedDurationMinutes: Int = 0,
    val latestFeedCaption: String = "",
    val latestFeedKudos: Int = 0,
    val latestFeedComments: Int = 0,
    val latestFeedDateLabel: String = "",
)

object WidgetSnapshotStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun file(context: Context): File =
        File(context.filesDir, "widget_snapshot_v1.json")

    fun save(context: Context, snapshot: WidgetSnapshot) {
        try {
            file(context).writeText(json.encodeToString(snapshot))
        } catch (_: Exception) {
        }
    }

    fun load(context: Context): WidgetSnapshot {
        val f = file(context)
        if (!f.exists()) return WidgetSnapshot()
        return try {
            json.decodeFromString<WidgetSnapshot>(f.readText())
        } catch (_: Exception) {
            WidgetSnapshot()
        }
    }
}

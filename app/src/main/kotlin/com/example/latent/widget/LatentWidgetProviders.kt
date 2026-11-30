package com.example.latent.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.latent.MainActivity
import com.example.latent.R
import com.example.latent.util.Formatters
import java.util.Locale

const val EXTRA_LATENT_TAB = "latent_tab"
const val TAB_RECORD = 0
const val TAB_COMPETE = 1
const val TAB_FEED = 2
const val TAB_TRACK = 3

object LatentWidgetUpdater {

    /** Refresh all placed Latent home-screen widgets from the latest saved snapshot. */
    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val snapshot = WidgetSnapshotStore.load(context)

        updateProvider(context, manager, FocusStatsWidgetProvider::class.java) { id ->
            FocusStatsWidgetProvider.buildRemoteViews(context, snapshot, id)
        }
        updateProvider(context, manager, CompeteWidgetProvider::class.java) { id ->
            CompeteWidgetProvider.buildRemoteViews(context, snapshot, id)
        }
        updateProvider(context, manager, FeedWidgetProvider::class.java) { id ->
            FeedWidgetProvider.buildRemoteViews(context, snapshot, id)
        }
    }

    private fun <T : AppWidgetProvider> updateProvider(
        context: Context,
        manager: AppWidgetManager,
        cls: Class<T>,
        builder: (Int) -> RemoteViews,
    ) {
        val ids = manager.getAppWidgetIds(ComponentName(context, cls))
        ids.forEach { appWidgetId ->
            manager.updateAppWidget(appWidgetId, builder(appWidgetId))
        }
    }

    internal fun tabPendingIntent(context: Context, tabIndex: Int, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_LATENT_TAB, tabIndex)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class FocusStatsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snapshot = WidgetSnapshotStore.load(context)
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
        }
    }

    companion object {
        fun buildRemoteViews(context: Context, snapshot: WidgetSnapshot, appWidgetId: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_focus_stats)
            if (!snapshot.isSignedIn) {
                views.setTextViewText(R.id.widget_focus_streak, "Sign in")
                views.setTextViewText(R.id.widget_focus_time, "0m")
                views.setTextViewText(R.id.widget_focus_goal, "Tap to sign in with Google")
            } else {
                val focusText = Formatters.formatHoursMinutes(snapshot.todayMinutes)
                val goalText = Formatters.formatHoursMinutes(snapshot.goalMinutes)
                val sessionsLabel = if (snapshot.todaySessionsCount == 1) "1 session" else "${snapshot.todaySessionsCount} sessions"
                views.setTextViewText(R.id.widget_focus_streak, "${snapshot.streakWeeks}d streak")
                views.setTextViewText(R.id.widget_focus_time, focusText)
                views.setTextViewText(R.id.widget_focus_goal, "Goal $goalText · $sessionsLabel")
            }
            views.setOnClickPendingIntent(
                R.id.widget_focus_root,
                LatentWidgetUpdater.tabPendingIntent(context, TAB_TRACK, 100 + appWidgetId),
            )
            views.setOnClickPendingIntent(
                R.id.widget_focus_cta,
                LatentWidgetUpdater.tabPendingIntent(context, TAB_RECORD, 200 + appWidgetId),
            )
            return views
        }
    }
}

class CompeteWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snapshot = WidgetSnapshotStore.load(context)
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
        }
    }

    companion object {
        fun buildRemoteViews(context: Context, snapshot: WidgetSnapshot, appWidgetId: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_compete)
            val title = snapshot.activeGroupName.ifBlank { "Study Group Race" }
            views.setTextViewText(R.id.widget_compete_group, title)

            if (!snapshot.isSignedIn || snapshot.leaderboardTop.isEmpty()) {
                views.setViewVisibility(R.id.widget_compete_empty, View.VISIBLE)
                views.setViewVisibility(R.id.widget_compete_rows, View.GONE)
            } else {
                views.setViewVisibility(R.id.widget_compete_empty, View.GONE)
                views.setViewVisibility(R.id.widget_compete_rows, View.VISIBLE)

                val rowIds = listOf(
                    Triple(R.id.widget_compete_row1, R.id.widget_compete_name1, R.id.widget_compete_hrs1),
                    Triple(R.id.widget_compete_row2, R.id.widget_compete_name2, R.id.widget_compete_hrs2),
                    Triple(R.id.widget_compete_row3, R.id.widget_compete_name3, R.id.widget_compete_hrs3),
                )
                rowIds.forEachIndexed { idx, (rowId, nameId, hrsId) ->
                    val entry = snapshot.leaderboardTop.getOrNull(idx)
                    if (entry == null) {
                        views.setViewVisibility(rowId, View.GONE)
                    } else {
                        views.setViewVisibility(rowId, View.VISIBLE)
                        val suffix = if (entry.isCurrentUser) " (you)" else ""
                        views.setTextViewText(nameId, "@${entry.handle}$suffix")
                        views.setTextViewText(hrsId, String.format(Locale.US, "%.1fh", entry.hours))
                    }
                }
            }

            views.setOnClickPendingIntent(
                R.id.widget_compete_root,
                LatentWidgetUpdater.tabPendingIntent(context, TAB_COMPETE, 300 + appWidgetId),
            )
            return views
        }
    }
}

class FeedWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snapshot = WidgetSnapshotStore.load(context)
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot, id))
        }
    }

    companion object {
        fun buildRemoteViews(context: Context, snapshot: WidgetSnapshot, appWidgetId: Int): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_feed)
            if (!snapshot.isSignedIn || snapshot.latestFeedAuthor.isBlank()) {
                views.setTextViewText(R.id.widget_feed_badge, "Feed")
                views.setTextViewText(R.id.widget_feed_author, "Nothing shared yet")
                views.setTextViewText(
                    R.id.widget_feed_caption,
                    "Complete a focus session and share it to your study group.",
                )
                views.setTextViewText(R.id.widget_feed_meta, "Tap to open Feed")
                views.setTextViewText(R.id.widget_feed_kudos, "")
            } else {
                val durText = Formatters.formatHoursMinutes(snapshot.latestFeedDurationMinutes.coerceAtLeast(1))
                views.setTextViewText(R.id.widget_feed_badge, "${snapshot.latestFeedTag} · $durText")
                views.setTextViewText(R.id.widget_feed_author, "@${snapshot.latestFeedAuthor}")
                views.setTextViewText(
                    R.id.widget_feed_caption,
                    snapshot.latestFeedCaption.ifBlank { "Locked in for $durText" },
                )
                views.setTextViewText(
                    R.id.widget_feed_meta,
                    snapshot.latestFeedDateLabel.ifBlank { "Recent" },
                )
                views.setTextViewText(
                    R.id.widget_feed_kudos,
                    "${snapshot.latestFeedKudos} kudos · ${snapshot.latestFeedComments} comments",
                )
            }

            views.setOnClickPendingIntent(
                R.id.widget_feed_root,
                LatentWidgetUpdater.tabPendingIntent(context, TAB_FEED, 400 + appWidgetId),
            )
            return views
        }
    }
}

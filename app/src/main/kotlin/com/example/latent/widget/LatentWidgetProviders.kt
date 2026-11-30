package com.example.latent.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.example.latent.MainActivity
import com.example.latent.R
import com.example.latent.util.Formatters
import java.util.Locale
import kotlin.math.roundToInt

const val EXTRA_LATENT_TAB = "latent_tab"
const val TAB_RECORD = 0
const val TAB_COMPETE = 1
const val TAB_FEED = 2
const val TAB_TRACK = 3

internal data class WidgetDimensions(
    val minWidthDp: Int,
    val minHeightDp: Int,
) {
    val isCompactWidth: Boolean get() = minWidthDp in 1..155
    val isCompactHeight: Boolean get() = minHeightDp in 1..115
    val isTall: Boolean get() = minHeightDp >= 180
    val isWide: Boolean get() = minWidthDp >= 290
}

object LatentWidgetUpdater {

    /** Refresh all placed Latent home-screen widgets from the latest saved snapshot. */
    fun refreshAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val snapshot = WidgetSnapshotStore.load(context)

        updateProvider(context, manager, FocusStatsWidgetProvider::class.java) { id, dims ->
            FocusStatsWidgetProvider.buildRemoteViews(context, snapshot, id, dims)
        }
        updateProvider(context, manager, CompeteWidgetProvider::class.java) { id, dims ->
            CompeteWidgetProvider.buildRemoteViews(context, snapshot, id, dims)
        }
        updateProvider(context, manager, FeedWidgetProvider::class.java) { id, dims ->
            FeedWidgetProvider.buildRemoteViews(context, snapshot, id, dims)
        }
    }

    private fun <T : AppWidgetProvider> updateProvider(
        context: Context,
        manager: AppWidgetManager,
        cls: Class<T>,
        builder: (Int, WidgetDimensions) -> RemoteViews,
    ) {
        val ids = manager.getAppWidgetIds(ComponentName(context, cls))
        ids.forEach { appWidgetId ->
            val dims = readDimensions(manager.getAppWidgetOptions(appWidgetId))
            manager.updateAppWidget(appWidgetId, builder(appWidgetId, dims))
        }
    }

    internal fun readDimensions(options: Bundle?): WidgetDimensions {
        val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        return WidgetDimensions(minWidthDp = minW, minHeightDp = minH)
    }

    internal fun dpToPx(context: Context, dp: Int): Int =
        (dp * context.resources.displayMetrics.density).roundToInt()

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
            val dims = LatentWidgetUpdater.readDimensions(appWidgetManager.getAppWidgetOptions(id))
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot, id, dims))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val snapshot = WidgetSnapshotStore.load(context)
        val dims = LatentWidgetUpdater.readDimensions(newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context, snapshot, appWidgetId, dims))
    }

    companion object {
        internal fun buildRemoteViews(
            context: Context,
            snapshot: WidgetSnapshot,
            appWidgetId: Int,
            dims: WidgetDimensions = WidgetDimensions(0, 0),
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_focus_stats)
            val padPx = LatentWidgetUpdater.dpToPx(
                context,
                when {
                    dims.isCompactHeight -> 10
                    dims.isTall -> 16
                    else -> 12
                },
            )
            views.setViewPadding(R.id.widget_focus_root, padPx, padPx, padPx, padPx)

            views.setTextViewTextSize(
                R.id.widget_focus_brand,
                TypedValue.COMPLEX_UNIT_SP,
                if (dims.isCompactWidth) 13f else if (dims.isTall) 17f else 15f,
            )
            views.setViewVisibility(
                R.id.widget_focus_eyebrow,
                if (dims.isCompactHeight) View.GONE else View.VISIBLE,
            )
            views.setTextViewTextSize(
                R.id.widget_focus_goal,
                TypedValue.COMPLEX_UNIT_SP,
                if (dims.isCompactHeight || dims.isCompactWidth) 9.5f else if (dims.isTall) 12f else 10.5f,
            )
            views.setTextViewTextSize(
                R.id.widget_focus_cta,
                TypedValue.COMPLEX_UNIT_SP,
                if (dims.isCompactHeight || dims.isCompactWidth) 10f else if (dims.isTall) 13f else 11.5f,
            )

            if (!snapshot.isSignedIn) {
                views.setTextViewText(R.id.widget_focus_streak, "Sign in")
                views.setTextViewText(R.id.widget_focus_time, "0m")
                views.setTextViewText(R.id.widget_focus_goal, "Tap to sign in with Google")
            } else {
                val focusText = Formatters.formatHoursMinutes(snapshot.todayMinutes)
                val goalText = Formatters.formatHoursMinutes(snapshot.goalMinutes)
                val sessionsLabel = if (snapshot.todaySessionsCount == 1) "1 session" else "${snapshot.todaySessionsCount} sessions"
                val streakText = if (dims.isCompactWidth) "${snapshot.streakWeeks}d" else "${snapshot.streakWeeks}d streak"
                views.setTextViewText(R.id.widget_focus_streak, streakText)
                views.setTextViewText(R.id.widget_focus_time, focusText)
                views.setTextViewText(
                    R.id.widget_focus_goal,
                    if (dims.isCompactWidth) "$sessionsLabel · Goal $goalText" else "Goal $goalText · $sessionsLabel",
                )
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
            val dims = LatentWidgetUpdater.readDimensions(appWidgetManager.getAppWidgetOptions(id))
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot, id, dims))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val snapshot = WidgetSnapshotStore.load(context)
        val dims = LatentWidgetUpdater.readDimensions(newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context, snapshot, appWidgetId, dims))
    }

    companion object {
        internal fun buildRemoteViews(
            context: Context,
            snapshot: WidgetSnapshot,
            appWidgetId: Int,
            dims: WidgetDimensions = WidgetDimensions(0, 0),
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_compete)
            val padPx = LatentWidgetUpdater.dpToPx(
                context,
                when {
                    dims.isCompactHeight -> 10
                    dims.isTall -> 16
                    else -> 12
                },
            )
            views.setViewPadding(R.id.widget_compete_root, padPx, padPx, padPx, padPx)

            val title = snapshot.activeGroupName.ifBlank { "Study Group Race" }
            views.setTextViewText(R.id.widget_compete_group, title)
            views.setTextViewTextSize(
                R.id.widget_compete_group,
                TypedValue.COMPLEX_UNIT_SP,
                if (dims.isCompactHeight || dims.minWidthDp in 1..200) 13.5f else if (dims.isTall) 17f else 15f,
            )
            views.setTextViewText(
                R.id.widget_compete_badge,
                if (dims.minWidthDp in 1..195) "WEEK" else "THIS WEEK",
            )

            if (!snapshot.isSignedIn || snapshot.leaderboardTop.isEmpty()) {
                views.setViewVisibility(R.id.widget_compete_empty, View.VISIBLE)
                views.setViewVisibility(R.id.widget_compete_rows, View.GONE)
                views.setTextViewTextSize(
                    R.id.widget_compete_empty,
                    TypedValue.COMPLEX_UNIT_SP,
                    if (dims.isCompactHeight) 11f else if (dims.isTall) 13.5f else 12f,
                )
            } else {
                views.setViewVisibility(R.id.widget_compete_empty, View.GONE)
                views.setViewVisibility(R.id.widget_compete_rows, View.VISIBLE)

                val maxVisibleRows = when {
                    dims.isCompactHeight -> 2
                    dims.minHeightDp >= 230 -> 5
                    dims.isTall -> 4
                    else -> 3
                }
                val rowTextSp = when {
                    dims.isCompactHeight -> 11f
                    dims.isTall && dims.isWide -> 13.5f
                    dims.isTall -> 13f
                    else -> 12f
                }

                val rowIds = listOf(
                    listOf(R.id.widget_compete_row1, R.id.widget_compete_rank1, R.id.widget_compete_name1, R.id.widget_compete_hrs1),
                    listOf(R.id.widget_compete_row2, R.id.widget_compete_rank2, R.id.widget_compete_name2, R.id.widget_compete_hrs2),
                    listOf(R.id.widget_compete_row3, R.id.widget_compete_rank3, R.id.widget_compete_name3, R.id.widget_compete_hrs3),
                    listOf(R.id.widget_compete_row4, R.id.widget_compete_rank4, R.id.widget_compete_name4, R.id.widget_compete_hrs4),
                    listOf(R.id.widget_compete_row5, R.id.widget_compete_rank5, R.id.widget_compete_name5, R.id.widget_compete_hrs5),
                )
                rowIds.forEachIndexed { idx, (rowId, rankId, nameId, hrsId) ->
                    val entry = if (idx < maxVisibleRows) snapshot.leaderboardTop.getOrNull(idx) else null
                    if (entry == null) {
                        views.setViewVisibility(rowId, View.GONE)
                    } else {
                        views.setViewVisibility(rowId, View.VISIBLE)
                        val suffix = if (entry.isCurrentUser) " (you)" else ""
                        views.setTextViewText(nameId, "@${entry.handle}$suffix")
                        views.setTextViewText(hrsId, String.format(Locale.US, "%.1fh", entry.hours))
                        views.setTextViewTextSize(rankId, TypedValue.COMPLEX_UNIT_SP, rowTextSp)
                        views.setTextViewTextSize(nameId, TypedValue.COMPLEX_UNIT_SP, rowTextSp)
                        views.setTextViewTextSize(hrsId, TypedValue.COMPLEX_UNIT_SP, rowTextSp)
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
            val dims = LatentWidgetUpdater.readDimensions(appWidgetManager.getAppWidgetOptions(id))
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context, snapshot, id, dims))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        val snapshot = WidgetSnapshotStore.load(context)
        val dims = LatentWidgetUpdater.readDimensions(newOptions)
        appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context, snapshot, appWidgetId, dims))
    }

    companion object {
        internal fun buildRemoteViews(
            context: Context,
            snapshot: WidgetSnapshot,
            appWidgetId: Int,
            dims: WidgetDimensions = WidgetDimensions(0, 0),
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_feed)
            val padPx = LatentWidgetUpdater.dpToPx(
                context,
                when {
                    dims.isCompactHeight -> 10
                    dims.isTall -> 16
                    else -> 12
                },
            )
            views.setViewPadding(R.id.widget_feed_root, padPx, padPx, padPx, padPx)

            val authorSp = when {
                dims.isCompactHeight -> 14f
                dims.isTall -> 18.5f
                else -> 16f
            }
            val captionSp = when {
                dims.isCompactHeight -> 10.5f
                dims.isTall -> 13f
                else -> 11.5f
            }
            val captionLines = when {
                dims.isCompactHeight -> 1
                dims.isTall -> 4
                else -> 2
            }
            val footerSp = when {
                dims.isCompactHeight -> 9.5f
                dims.isTall -> 11.5f
                else -> 10f
            }

            views.setTextViewText(
                R.id.widget_feed_eyebrow,
                if (dims.minWidthDp in 1..195) "FEED" else "LATEST IN FEED",
            )
            views.setTextViewTextSize(R.id.widget_feed_author, TypedValue.COMPLEX_UNIT_SP, authorSp)
            views.setTextViewTextSize(R.id.widget_feed_caption, TypedValue.COMPLEX_UNIT_SP, captionSp)
            views.setInt(R.id.widget_feed_caption, "setMaxLines", captionLines)
            views.setTextViewTextSize(R.id.widget_feed_meta, TypedValue.COMPLEX_UNIT_SP, footerSp)
            views.setTextViewTextSize(R.id.widget_feed_kudos, TypedValue.COMPLEX_UNIT_SP, footerSp)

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

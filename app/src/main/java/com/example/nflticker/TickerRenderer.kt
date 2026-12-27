package com.example.nflticker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews

/**
 * Two ways to reach the widget, and the difference is the whole point of this proof of concept:
 *
 *  - [pushFull] sends the complete RemoteViews with updateAppWidget(). The launcher inflates the layout anew, so the
 *    ViewFlipper starts again at its first segment. Used only when the widget is added, resized or restored.
 *  - [pushScores] sends the same setters with partiallyUpdateAppWidget(). The launcher applies them to the views it
 *    already has. The flipper is not touched: it keeps its place and its motion while the texts change under it.
 *
 * So the score refresh never drives, restarts or stutters the animation.
 */
object TickerRenderer {
    private const val SEGMENTS = 9   // keep in step with tools/gen_layout.py
    private const val PER = 2
    private const val SLOTS = SEGMENTS * PER

    fun pushFull(context: Context, manager: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        val views = build(context, Scores.load(context))
        val open = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.espn.com/nfl/scoreboard")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        views.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        manager.updateAppWidget(ids, views)
    }

    fun pushScores(context: Context, games: List<Game>) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, TickerWidgetProvider::class.java))
        if (ids.isNotEmpty()) manager.partiallyUpdateAppWidget(ids, build(context, games))
    }

    /** Only setText / setTextColor / setViewVisibility on fixed ids: valid as a full and as a partial update. */
    private fun build(context: Context, unsorted: List<Game>): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_ticker)
        val games = Scores.ordered(unsorted)
        val ink = context.getColor(R.color.ink)
        val soft = context.getColor(R.color.soft)
        val accent = context.getColor(R.color.accent)

        views.setViewVisibility(R.id.empty, if (games.isEmpty()) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.flipper, if (games.isEmpty()) View.GONE else View.VISIBLE)
        if (games.isEmpty()) return views

        // Every slot of every segment holds a game. With fewer games than slots the list runs on from its start,
        // so the last segment is as full as the first and the loop has no blank stretch.
        for (slot in 0 until SLOTS) {
            val g = games[slot % games.size]
            val scored = g.state != "pre"
            val final = g.state == "post" && g.completed && (g.away.winner || g.home.winner)
            fun id(suffix: String) = context.resources.getIdentifier("g$slot$suffix", "id", context.packageName)

            views.setTextViewText(id("_a"), g.away.code)
            views.setTextViewText(id("_h"), g.home.code)
            views.setTextViewText(id("_as"), g.away.score.toString())
            views.setTextViewText(id("_hs"), g.home.score.toString())
            views.setViewVisibility(id("_as"), if (scored) View.VISIBLE else View.GONE)
            views.setViewVisibility(id("_hs"), if (scored) View.VISIBLE else View.GONE)
            views.setTextColor(id("_a"), if (final && !g.away.winner) soft else ink)
            views.setTextColor(id("_h"), if (final && !g.home.winner) soft else ink)
            views.setTextViewText(id("_st"), (if (g.state == "in") "\u25CF " else "") + Scores.status(context, g))
            views.setTextColor(id("_st"), if (g.state == "in") accent else soft)
        }
        return views
    }
}

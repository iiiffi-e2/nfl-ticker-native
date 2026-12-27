package com.example.nflticker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews

/**
 * Two ways to reach the widget, and the difference is the whole point of this proof of concept:
 *
 *  - [pushFull] sends the complete RemoteViews with updateAppWidget(). The launcher inflates the layout anew, so the
 *    ViewFlipper starts again at its first segment. Used only when the widget is added, resized or restored, and for
 *    the very first scores.
 *  - [pushScores] sends the same setters with partiallyUpdateAppWidget(). The launcher applies them to the views it
 *    already has. The flipper is not touched: it keeps its place and its motion while the texts change under it.
 *
 * So the score refresh never drives, restarts or stutters the animation.
 */
object TickerRenderer {
    private const val SEGMENTS = 9   // keep in step with tools/gen_layout.py
    private const val PER = 2
    private const val SLOTS = SEGMENTS * PER

    const val ACTION_PREV = "com.example.nflticker.PREV"
    const val ACTION_NEXT = "com.example.nflticker.NEXT"

    private fun widgetIds(context: Context, manager: AppWidgetManager) =
        manager.getAppWidgetIds(ComponentName(context, TickerWidgetProvider::class.java))

    fun pushFull(context: Context, manager: AppWidgetManager = AppWidgetManager.getInstance(context), ids: IntArray = widgetIds(context, manager)) {
        if (ids.isEmpty()) return
        val views = build(context, Scores.load(context))
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.espn.com/nfl/scoreboard")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        fun step(action: String) = PendingIntent.getBroadcast(context, 0, Intent(context, TickerWidgetProvider::class.java).setAction(action), immutable)
        views.setOnClickPendingIntent(R.id.tap_open, PendingIntent.getActivity(context, 0, open, immutable))
        views.setOnClickPendingIntent(R.id.tap_prev, step(ACTION_PREV))
        views.setOnClickPendingIntent(R.id.tap_next, step(ACTION_NEXT))
        manager.updateAppWidget(ids, views)
    }

    fun pushScores(context: Context, games: List<Game>) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = widgetIds(context, manager)
        if (ids.isNotEmpty()) manager.partiallyUpdateAppWidget(ids, build(context, games))
    }

    /** A tap on an end of the strip: one segment back or on. The flipper goes on by itself from there. */
    fun step(context: Context, forward: Boolean) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = widgetIds(context, manager)
        if (ids.isEmpty()) return
        val views = RemoteViews(context.packageName, R.layout.widget_ticker)
        if (forward) views.showNext(R.id.flipper) else views.showPrevious(R.id.flipper)
        manager.partiallyUpdateAppWidget(ids, views)
    }

    /** Only setText / setTextColor / setViewVisibility on fixed ids: valid as a full and as a partial update. */
    private fun build(context: Context, unsorted: List<Game>): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_ticker)
        val games = Scores.ordered(unsorted)
        val amber = context.getColor(R.color.amber)
        val dim = context.getColor(R.color.amber_dim)
        val green = context.getColor(R.color.green)
        val red = context.getColor(R.color.red)
        val white = context.getColor(R.color.white)

        views.setViewVisibility(R.id.empty, if (games.isEmpty()) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.flipper, if (games.isEmpty()) View.GONE else View.VISIBLE)
        if (games.isEmpty()) {
            views.setTextViewText(R.id.empty, context.getString(if (Scores.everLoaded(context)) R.string.no_games else R.string.loading))
            return views
        }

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
            for ((suffix, team) in listOf("_a" to g.away, "_as" to g.away, "_h" to g.home, "_hs" to g.home)) {
                views.setTextColor(id(suffix), if (final && !team.winner) dim else amber)
            }

            // A game in play: a red lamp, then the clock in green. A final in dim amber, a kickoff time in white.
            val words = Scores.status(context, g).uppercase()
            if (g.state == "in") {
                val lit = SpannableString("\u25CF $words")
                lit.setSpan(ForegroundColorSpan(red), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                views.setTextViewText(id("_st"), lit)
            } else {
                views.setTextViewText(id("_st"), words)
            }
            views.setTextColor(id("_st"), if (g.state == "in") green else if (g.state == "post") dim else white)
        }
        return views
    }
}

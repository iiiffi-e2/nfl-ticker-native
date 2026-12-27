package com.example.nflticker

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.RemoteViews
import kotlin.math.roundToInt

/**
 * Draws the tape and hands it to the launcher.
 *
 * The tape is one long drawing in a dot-matrix font, exactly 9 widget widths long, cut into 9 opaque pictures: one
 * for each child of the ViewFlipper. A game can run across a cut, and the end of the tape meets its start.
 *
 * Two ways to reach the widget:
 *  - [pushFull] sends the complete RemoteViews with updateAppWidget(). The launcher inflates the layout anew, so the
 *    flipper starts again at its first segment. Used only when the widget is added, resized or restored, and for the
 *    very first scores.
 *  - [pushScores] sends only new pictures with partiallyUpdateAppWidget(). The launcher puts them into the views it
 *    already has. The flipper is not touched: it keeps its place and its motion.
 */
object TickerRenderer {
    private val SEGMENTS = intArrayOf(R.id.seg0, R.id.seg1, R.id.seg2, R.id.seg3, R.id.seg4, R.id.seg5, R.id.seg6, R.id.seg7, R.id.seg8)

    const val ACTION_PREV = "com.example.nflticker.PREV"
    const val ACTION_NEXT = "com.example.nflticker.NEXT"

    /** A run of letters in one color, or (lamp) the round red lamp of a game in play. */
    private class Piece(val text: String, val color: Int, val lamp: Boolean = false)

    private fun widgetIds(context: Context, manager: AppWidgetManager): IntArray =
        manager.getAppWidgetIds(ComponentName(context, TickerWidgetProvider::class.java))

    fun pushFull(context: Context, manager: AppWidgetManager = AppWidgetManager.getInstance(context), ids: IntArray = widgetIds(context, manager)) {
        val games = Scores.ordered(Scores.load(context))
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        // The middle of the strip opens the list of games. A tap cannot open the game under the finger: the picture
        // moves but the tap areas do not, and the app is never told how far the launcher has moved the tape.
        val pick = Intent(context, GamePickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        for (id in ids) {
            val views = build(context, games, widthPx(context, manager, id))
            views.setOnClickPendingIntent(R.id.tap_open, PendingIntent.getActivity(context, 0, pick, immutable))
            views.setOnClickPendingIntent(R.id.tap_prev, broadcast(context, ACTION_PREV, immutable))
            views.setOnClickPendingIntent(R.id.tap_next, broadcast(context, ACTION_NEXT, immutable))
            manager.updateAppWidget(id, views)
        }
    }

    fun pushScores(context: Context, games: List<Game>) {
        val manager = AppWidgetManager.getInstance(context)
        val ordered = Scores.ordered(games)
        for (id in widgetIds(context, manager)) {
            manager.partiallyUpdateAppWidget(id, build(context, ordered, widthPx(context, manager, id)))
        }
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

    /** One game in plain words, for the list of games and for TalkBack: "TB 10  ATL 7  Q2 8:14". */
    fun line(context: Context, g: Game): String =
        (if (g.state == "pre") "${g.away.code} @ ${g.home.code}" else "${g.away.code} ${g.away.score}  ${g.home.code} ${g.home.score}") +
            "  " + Scores.status(context, g).uppercase()

    private fun broadcast(context: Context, action: String, flags: Int): PendingIntent =
        PendingIntent.getBroadcast(context, 0, Intent(context, TickerWidgetProvider::class.java).setAction(action), flags)

    /** The width of one segment in pixels: what the launcher reports for this widget, less the frame. */
    private fun widthPx(context: Context, manager: AppWidgetManager, id: Int): Int {
        val reported = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val dp = if (reported > 0) reported else 320
        return ((dp - 2) * context.resources.displayMetrics.density).roundToInt().coerceIn(240, 2400)
    }

    /** One game as lit words: "TB 10  ATL 7  (lamp) Q2 8:14". */
    private fun pieces(context: Context, g: Game): List<Piece> {
        val amber = context.getColor(R.color.amber)
        val dim = context.getColor(R.color.amber_dim)
        val decided = g.state == "post" && g.completed && (g.away.winner || g.home.winner)
        fun tone(team: Team) = if (decided && !team.winner) dim else amber
        val list = mutableListOf<Piece>()
        if (g.state == "pre") {
            list += Piece(g.away.code, amber)
            list += Piece(" @ ", dim)
            list += Piece(g.home.code, amber)
        } else {
            list += Piece("${g.away.code} ${g.away.score}", tone(g.away))
            list += Piece("  ", amber)
            list += Piece("${g.home.code} ${g.home.score}", tone(g.home))
        }
        list += Piece("  ", amber)
        val words = Scores.status(context, g).uppercase()
        when (g.state) {
            "in" -> {
                list += Piece("", context.getColor(R.color.red), lamp = true)
                list += Piece(" $words", context.getColor(R.color.green))
            }
            "post" -> list += Piece(words, dim)
            else -> list += Piece(words, context.getColor(R.color.white))
        }
        return list
    }

    private fun build(context: Context, games: List<Game>, width: Int): RemoteViews {
        val res = context.resources
        val d = res.displayMetrics.density
        val height = (res.getDimensionPixelSize(R.dimen.strip_height) - 2 * d).roundToInt().coerceAtLeast(8)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = res.getFont(R.font.doto_black)
            textSize = 14f * d
        }
        fun widthOf(piece: Piece): Float = if (piece.lamp) paint.textSize * 0.6f else paint.measureText(piece.text)

        val message = context.getString(if (Scores.everLoaded(context)) R.string.no_games else R.string.loading)
        val entries: List<List<Piece>> =
            if (games.isEmpty()) listOf(listOf(Piece(message, context.getColor(R.color.amber)))) else games.map { pieces(context, it) }
        val widths: List<Float> = entries.map { entry -> entry.fold(0f) { sum, piece -> sum + widthOf(piece) } }

        // Lay games along the tape, around the list as often as fits, then spread the room that is left evenly
        // into the gaps. So the tape is exactly 9 widths long, full to its end, and its end meets its start.
        val total = width.toFloat() * SEGMENTS.size
        val minGap = 24f * d
        val order = mutableListOf<Int>()
        var used = 0f
        var next = 0
        while (order.size < 400) {
            val index = next % entries.size
            val need = widths[index] + minGap
            if (order.isNotEmpty() && used + need > total) break
            order += index
            used += need
            next++
        }
        val gap = minGap + ((total - used) / order.size).coerceAtLeast(0f)

        val baseline = height / 2f - (paint.ascent() + paint.descent()) / 2f
        val columns = (width / (3f * d)).roundToInt().coerceAtLeast(1)
        val pitch = width.toFloat() / columns          // divides the width, so the unlit lamps meet at each cut
        val board = context.getColor(R.color.board)
        val unlit = context.getColor(R.color.unlit)

        val views = RemoteViews(context.packageName, R.layout.widget_ticker)
        for ((segment, viewId) in SEGMENTS.withIndex()) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.drawColor(board)
            paint.color = unlit
            var y = pitch / 2f
            while (y < height) {
                var x = pitch / 2f
                while (x < width) {
                    canvas.drawCircle(x, y, 0.55f * d, paint)
                    x += pitch
                }
                y += pitch
            }

            val left = segment * width.toFloat()
            canvas.translate(-left, 0f)
            var x = gap / 2f
            for (index in order) {
                if (x + widths[index] > left && x < left + width) {
                    var at = x
                    for (piece in entries[index]) {
                        paint.color = piece.color
                        if (piece.lamp) canvas.drawCircle(at + paint.textSize * 0.3f, height / 2f, paint.textSize * 0.24f, paint)
                        else canvas.drawText(piece.text, at, baseline, paint)
                        at += widthOf(piece)
                    }
                }
                x += widths[index] + gap
            }
            views.setImageViewBitmap(viewId, bitmap)
        }

        val spoken = if (games.isEmpty()) message else games.take(6).joinToString(". ") { line(context, it) }
        views.setContentDescription(R.id.flipper, "NFL scores. $spoken")
        return views
    }
}

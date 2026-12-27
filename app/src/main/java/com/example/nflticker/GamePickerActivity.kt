package com.example.nflticker

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * A tap on the strip opens this list of the week's games in the look of the board: in play, up next, final.
 * Each row is three columns (away, home, state), and a tap on it opens that game's page on ESPN
 * (in the ESPN app, if it is installed and takes such links).
 */
class GamePickerActivity : Activity() {
    private lateinit var font: Typeface
    private var density = 1f

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        super.onCreate(savedInstanceState)
        val games = Scores.ordered(Scores.load(this))
        if (games.isEmpty()) {
            open("https://www.espn.com/nfl/scoreboard")
            return
        }
        font = resources.getFont(R.font.doto_black)
        density = resources.displayMetrics.density
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val live = games.filter { it.state == "in" }
        val next = games.filter { it.state == "pre" }
        val done = games.filter { it.state == "post" }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.panel_bg)
            clipToOutline = true
        }
        // The head: the league at the start, how many games are in play at the end.
        panel.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(10))
            addView(words("NFL", 22f, getColor(R.color.amber)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            if (live.isNotEmpty()) {
                addView(words("\u25CF", 12f, getColor(R.color.red)).apply { typeface = Typeface.DEFAULT })
                addView(words(" ${live.size} LIVE", 14f, getColor(R.color.green)))
            }
        })

        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        section(rows, "IN PLAY", live)
        section(rows, "UP NEXT", next)
        section(rows, "FINAL", done)
        rows.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(10)))
        panel.addView(ScrollView(this).apply { addView(rows) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        setContentView(panel)
        window.setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), WRAP_CONTENT)
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private fun words(text: String, size: Float, color: Int): TextView = TextView(this).apply {
        typeface = font
        includeFontPadding = false
        maxLines = 1
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, size)   // dp, so that a large system font cannot break the columns
        setTextColor(color)
    }

    private fun section(into: LinearLayout, title: String, games: List<Game>) {
        if (games.isEmpty()) return
        into.addView(words(title, 11f, getColor(R.color.amber_dim)).apply {
            letterSpacing = 0.15f
            setPadding(dp(20), dp(14), dp(20), dp(4))
        })
        into.addView(View(this).apply { setBackgroundColor(getColor(R.color.frame)) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { marginStart = dp(20); marginEnd = dp(20) })
        for (g in games) into.addView(row(g), LinearLayout.LayoutParams(MATCH_PARENT, dp(46)))
    }

    private fun row(g: Game): View {
        val amber = getColor(R.color.amber)
        val dim = getColor(R.color.amber_dim)
        val decided = g.state == "post" && g.completed && (g.away.winner || g.home.winner)
        fun tone(team: Team) = if (decided && !team.winner) dim else amber
        val scored = g.state != "pre"
        val state = Scores.status(this, g).uppercase()
        val stateColor = getColor(if (g.state == "in") R.color.green else if (g.state == "post") R.color.amber_dim else R.color.white)

        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
            val ripple = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            setBackgroundResource(ripple.resourceId)
            contentDescription = TickerRenderer.line(this@GamePickerActivity, g)
            setOnClickListener { open("https://www.espn.com/nfl/game/_/gameId/${g.id}") }

            addView(words(if (scored) "${g.away.code} ${g.away.score}" else g.away.code, 16f, tone(g.away)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(words(if (scored) "${g.home.code} ${g.home.score}" else "@ ${g.home.code}", 16f, tone(g.home)), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(words(state, 14f, stateColor).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(92), WRAP_CONTENT))
        }
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }
}

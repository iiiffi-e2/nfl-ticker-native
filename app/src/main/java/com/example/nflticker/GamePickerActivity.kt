package com.example.nflticker

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView

/**
 * A tap on the strip opens this short list of the week's games, live ones first, in the look of the board.
 * A tap on a game opens that game's page on ESPN (in the ESPN app, if it is installed and takes such links).
 */
class GamePickerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val games = Scores.ordered(Scores.load(this))
        if (games.isEmpty()) {
            open("https://www.espn.com/nfl/scoreboard")
            return
        }
        title = "NFL"
        val font: Typeface = resources.getFont(R.font.doto_black)
        val amber = getColor(R.color.amber)
        val dim = getColor(R.color.amber_dim)
        val green = getColor(R.color.green)
        val pad = (14 * resources.displayMetrics.density).toInt()

        val list = ListView(this)
        list.setBackgroundColor(getColor(R.color.board))
        list.adapter = object : ArrayAdapter<Game>(this, android.R.layout.simple_list_item_1, games) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = (convertView as? TextView) ?: TextView(context)
                val g = games[position]
                row.typeface = font
                row.textSize = 18f
                row.setPadding(pad, pad, pad, pad)
                row.setTextColor(if (g.state == "in") green else if (g.state == "post") dim else amber)
                row.text = (if (g.state == "in") "\u25CF " else "") + TickerRenderer.line(context, g)
                return row
            }
        }
        list.setOnItemClickListener { _, _, position, _ -> open("https://www.espn.com/nfl/game/_/gameId/${games[position].id}") }
        setContentView(list)
    }

    private fun open(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        finish()
    }
}

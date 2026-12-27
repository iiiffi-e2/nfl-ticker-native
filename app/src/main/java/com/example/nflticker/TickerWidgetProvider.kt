package com.example.nflticker

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** The widget. It sends a full layout only when the launcher asks for one; it never updates to animate. */
class TickerWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            TickerRenderer.ACTION_PREV -> TickerRenderer.step(context, forward = false)
            TickerRenderer.ACTION_NEXT -> TickerRenderer.step(context, forward = true)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        TickerRenderer.pushFull(context, manager, ids)
        ScoreWorker.runNow(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        TickerRenderer.pushFull(context, manager, intArrayOf(id))
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(ScoreWorker.NAME)
    }
}

/**
 * The score refresh, apart from the animation: get the games, keep them, and change the texts in place.
 * It then queues itself again: in 10 minutes while a game is live or about to start, else in an hour.
 */
class ScoreWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val before = Scores.load(applicationContext)
        val games = runCatching { Scores.fetch() }.getOrNull()
        if (games != null) {
            Scores.save(applicationContext, games)
            // The first scores come as a full update, so that the tape starts to move at once and from its start.
            // Every later refresh only changes the texts, and the tape runs on.
            if (before.isEmpty()) TickerRenderer.pushFull(applicationContext) else TickerRenderer.pushScores(applicationContext, games)
        }
        enqueue(applicationContext, if (Scores.busy(games ?: before)) 10 else 60, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        const val NAME = "nfl-scores"

        fun runNow(context: Context) = enqueue(context, 0, ExistingWorkPolicy.REPLACE)

        private fun enqueue(context: Context, delayMinutes: Long, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<ScoreWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request)
        }
    }
}

/** Nothing to do here: it exists so that Android Studio can install and launch the app. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            setText(R.string.main_hint)
            textSize = 18f
            setPadding(48, 96, 48, 48)
        })
    }
}

package tm.tertip.tertip

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import android.widget.RemoteViews
import es.antonborri.home_widget.HomeWidgetLaunchIntent
import es.antonborri.home_widget.HomeWidgetProvider

class TertipWidgetProvider : HomeWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
        widgetData: SharedPreferences,
    ) {
        for (id in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.tertip_widget).apply {
                setTextViewText(R.id.widget_title, widgetData.getString("title", "Today"))
                setTextViewText(R.id.widget_count, widgetData.getString("count", "—"))
                setTextViewText(R.id.widget_lines, widgetData.getString("lines", "Open Tertip to start"))
                setTextViewText(R.id.widget_streak, widgetData.getString("streak", ""))
                setProgressBar(R.id.widget_progress, 100, widgetData.getInt("percent", 0), false)
                setOnClickPendingIntent(
                    R.id.widget_root,
                    HomeWidgetLaunchIntent.getActivity(context, MainActivity::class.java),
                )
            }
            appWidgetManager.updateAppWidget(id, views)
        }
    }
}

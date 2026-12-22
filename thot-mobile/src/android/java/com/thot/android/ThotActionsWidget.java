package com.thot.android;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.widget.RemoteViews;

import thot.notes.R;

/** The actions widget: new note, today's daily note, search, tasks; each opens Thot on that page. */
public final class ThotActionsWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.thot_widget_actions);
        views.setOnClickPendingIntent(R.id.thot_widget_action_new, ThotWidgetStore.openIntent(context, "thot:new", 1001));
        views.setOnClickPendingIntent(R.id.thot_widget_action_today, ThotWidgetStore.openIntent(context, "thot:daily", 1002));
        views.setOnClickPendingIntent(R.id.thot_widget_action_search, ThotWidgetStore.openIntent(context, "thot:search", 1003));
        views.setOnClickPendingIntent(R.id.thot_widget_action_tasks, ThotWidgetStore.openIntent(context, "thot:tasks", 1004));
        for (int id : ids) manager.updateAppWidget(id, views);
    }
}

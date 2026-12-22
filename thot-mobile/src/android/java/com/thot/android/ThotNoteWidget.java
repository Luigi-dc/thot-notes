package com.thot.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import app.thot.core.widget.WidgetNote;
import thot.notes.R;

import java.io.File;

/**
 * The note widget: a bookmarked note read from its file, ‹ › between the bookmarks, a tap on a
 * box ticks it in the file (through {@link ThotWidgetAction}), a tap on the text opens the note.
 */
public final class ThotNoteWidget extends AppWidgetProvider {

    static final String ACTION_PREV = "thot.widget.PREV";
    static final String ACTION_NEXT = "thot.widget.NEXT";
    static final String EXTRA_NOTE = "thot.widget.note";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        for (int id : ids) ThotWidgetStore.forget(context, id);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (ACTION_PREV.equals(action) || ACTION_NEXT.equals(action)) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            ThotWidgetStore.State state = ThotWidgetStore.state(context);
            if (state != null && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
                ThotWidgetStore.move(context, id, state.bookmarks, ACTION_NEXT.equals(action) ? 1 : -1);
                update(context, AppWidgetManager.getInstance(context), new int[] {id});
            }
            return;
        }
        super.onReceive(context, intent);
    }

    static void update(Context context, AppWidgetManager manager, int[] ids) {
        ThotWidgetStore.State state = ThotWidgetStore.state(context);
        for (int id : ids) {
            manager.updateAppWidget(id, views(context, state, id));
            manager.notifyAppWidgetViewDataChanged(id, R.id.thot_widget_list);
        }
    }

    private static RemoteViews views(Context context, ThotWidgetStore.State state, int id) {
        if (state == null) {
            return message(context, context.getString(R.string.thot_widget_no_vault), null, "");
        }
        if (state.bookmarks.isEmpty()) {
            return message(context, context.getString(R.string.thot_widget_empty_title),
                    context.getString(R.string.thot_widget_empty_body), "");
        }
        int size = state.bookmarks.size();
        int position = ThotWidgetStore.position(context, id, state.bookmarks);
        String note = state.bookmarks.get(position);
        String content = ThotWidgetStore.read(context, state.vault, note);
        if (content == null) {
            RemoteViews missing = message(context, context.getString(R.string.thot_widget_missing), null, "");
            arrows(context, missing, id, size);
            return missing;
        }
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.thot_widget_note);
        views.setTextViewText(R.id.thot_widget_title, WidgetNote.title(content, new File(note).getName()));
        views.setTextViewText(R.id.thot_widget_count, (position + 1) + " / " + size);
        arrows(context, views, id, size);

        Intent service = new Intent(context, ThotNoteWidgetService.class);
        service.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        service.putExtra(EXTRA_NOTE, note);
        // The data makes each widget, and each note, its own list: Android caches adapters by intent.
        service.setData(Uri.parse("thot-widget://list/" + id + "/" + Uri.encode(note)));
        views.setRemoteAdapter(R.id.thot_widget_list, service);
        views.setEmptyView(R.id.thot_widget_list, R.id.thot_widget_list_empty);

        Intent action = new Intent(context, ThotWidgetAction.class);
        action.setData(Uri.parse("thot-widget://item/" + id));
        views.setPendingIntentTemplate(R.id.thot_widget_list, PendingIntent.getActivity(context, id, action,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));

        PendingIntent open = ThotWidgetStore.openIntent(context, note, id);
        views.setOnClickPendingIntent(R.id.thot_widget_open, open);
        views.setOnClickPendingIntent(R.id.thot_widget_title, open);
        return views;
    }

    private static void arrows(Context context, RemoteViews views, int id, int size) {
        int visible = size > 1 ? View.VISIBLE : View.GONE;
        views.setViewVisibility(R.id.thot_widget_prev, visible);
        views.setViewVisibility(R.id.thot_widget_next, visible);
        views.setOnClickPendingIntent(R.id.thot_widget_prev, step(context, id, ACTION_PREV));
        views.setOnClickPendingIntent(R.id.thot_widget_next, step(context, id, ACTION_NEXT));
    }

    private static PendingIntent step(Context context, int id, String action) {
        Intent intent = new Intent(context, ThotNoteWidget.class);
        intent.setAction(action);
        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        intent.setData(Uri.parse("thot-widget://" + action + "/" + id));
        return PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The no-vault, no-bookmark and note-gone states: a title, maybe a line, a tap opens Thot. */
    private static RemoteViews message(Context context, String title, String body, String target) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.thot_widget_message);
        views.setTextViewText(R.id.thot_widget_message_title, title);
        views.setViewVisibility(R.id.thot_widget_message_body, body == null ? View.GONE : View.VISIBLE);
        if (body != null) views.setTextViewText(R.id.thot_widget_message_body, body);
        views.setOnClickPendingIntent(R.id.thot_widget_message_root, ThotWidgetStore.openIntent(context, target, 0));
        return views;
    }
}

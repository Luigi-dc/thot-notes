package com.thot.android;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Paint;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import app.thot.core.widget.WidgetNote;
import thot.notes.R;

import java.text.DateFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The rows of the note widget, read from the note's file each time the widget draws. */
public final class ThotNoteWidgetService extends RemoteViewsService {

    static final String EXTRA_KIND = "thot.widget.kind";
    static final String EXTRA_LINE = "thot.widget.line";
    static final String EXTRA_RAW = "thot.widget.raw";

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Rows(getApplicationContext(), intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0),
                intent.getStringExtra(ThotNoteWidget.EXTRA_NOTE));
    }

    private static final class Rows implements RemoteViewsFactory {
        private final Context context;
        private final int widgetId;
        private final String note;
        private List<WidgetNote.Item> items = new ArrayList<WidgetNote.Item>();
        private int today;

        Rows(Context context, int widgetId, String note) {
            this.context = context;
            this.widgetId = widgetId;
            this.note = note;
        }

        @Override public void onCreate() {}

        @Override
        public void onDataSetChanged() {
            ThotWidgetStore.State state = ThotWidgetStore.state(context);
            String content = state == null || note == null ? null : ThotWidgetStore.read(context, state.vault, note);
            List<WidgetNote.Item> read = content == null ? new ArrayList<WidgetNote.Item>() : WidgetNote.read(content);
            // The title is in the header already: a first heading equal to it is not shown twice.
            if (!read.isEmpty() && read.get(0).kind == WidgetNote.HEADING && content != null
                    && read.get(0).text.equals(WidgetNote.title(content, ""))) {
                read = new ArrayList<WidgetNote.Item>(read.subList(1, read.size()));
            }
            items = read;
            today = ThotWidgetStore.today();
        }

        @Override public void onDestroy() { items = new ArrayList<WidgetNote.Item>(); }

        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position >= items.size()) return null;
            WidgetNote.Item item = items.get(position);
            RemoteViews row;
            Intent fill = new Intent();
            fill.putExtra(ThotNoteWidget.EXTRA_NOTE, note);
            fill.putExtra(EXTRA_LINE, item.line);
            switch (item.kind) {
                case WidgetNote.HEADING:
                    row = new RemoteViews(context.getPackageName(), R.layout.thot_widget_row_heading);
                    row.setTextViewText(R.id.thot_widget_row_text, item.text);
                    break;
                case WidgetNote.TASK:
                    row = new RemoteViews(context.getPackageName(), R.layout.thot_widget_row_task);
                    row.setTextViewText(R.id.thot_widget_row_text, item.text);
                    row.setImageViewResource(R.id.thot_widget_row_box,
                            item.done ? R.drawable.thot_widget_box_done : R.drawable.thot_widget_box);
                    row.setInt(R.id.thot_widget_row_text, "setPaintFlags",
                            item.done ? Paint.STRIKE_THRU_TEXT_FLAG | Paint.ANTI_ALIAS_FLAG : Paint.ANTI_ALIAS_FLAG);
                    row.setTextColor(R.id.thot_widget_row_text, context.getResources().getColor(
                            item.done ? R.color.thot_widget_text3 : R.color.thot_widget_text));
                    if (item.dueEpochDay == Integer.MIN_VALUE) {
                        row.setViewVisibility(R.id.thot_widget_row_due, android.view.View.GONE);
                    } else {
                        row.setViewVisibility(R.id.thot_widget_row_due, android.view.View.VISIBLE);
                        row.setTextViewText(R.id.thot_widget_row_due, "📅 " + dayLabel(item.dueEpochDay));
                        boolean late = !item.done && item.dueEpochDay < today;
                        row.setTextColor(R.id.thot_widget_row_due, context.getResources().getColor(
                                late ? R.color.thot_widget_danger : R.color.thot_widget_text3));
                    }
                    Intent tick = new Intent(fill);
                    tick.putExtra(EXTRA_KIND, "tick");
                    tick.putExtra(EXTRA_RAW, item.raw);
                    row.setOnClickFillInIntent(R.id.thot_widget_row_box, tick);
                    break;
                case WidgetNote.BULLET:
                    row = new RemoteViews(context.getPackageName(), R.layout.thot_widget_row_bullet);
                    row.setTextViewText(R.id.thot_widget_row_mark, "•");
                    row.setTextViewText(R.id.thot_widget_row_text, item.text);
                    break;
                case WidgetNote.NUMBERED:
                    row = new RemoteViews(context.getPackageName(), R.layout.thot_widget_row_bullet);
                    int dot = item.text.indexOf(". ");
                    row.setTextViewText(R.id.thot_widget_row_mark, dot > 0 ? item.text.substring(0, dot + 1) : "");
                    row.setTextViewText(R.id.thot_widget_row_text, dot > 0 ? item.text.substring(dot + 2) : item.text);
                    break;
                case WidgetNote.PLACEHOLDER:
                    row = new RemoteViews(context.getPackageName(), R.layout.thot_widget_row_placeholder);
                    row.setTextViewText(R.id.thot_widget_row_text,
                            "▦ " + kindName(item.text) + " — " + context.getString(R.string.thot_widget_placeholder));
                    break;
                default:
                    row = new RemoteViews(context.getPackageName(), R.layout.thot_widget_row_text);
                    row.setTextViewText(R.id.thot_widget_row_text, item.text);
                    break;
            }
            Intent open = new Intent(fill);
            open.putExtra(EXTRA_KIND, "open");
            row.setOnClickFillInIntent(R.id.thot_widget_row_text, open);
            return row;
        }

        private String kindName(String kind) {
            if ("table".equals(kind)) return context.getString(R.string.thot_widget_kind_table);
            if ("code".equals(kind)) return context.getString(R.string.thot_widget_kind_code);
            if ("image".equals(kind)) return context.getString(R.string.thot_widget_kind_image);
            if ("math".equals(kind)) return context.getString(R.string.thot_widget_kind_math);
            return context.getString(R.string.thot_widget_kind_callout);
        }

        /** "18 dic", with the year when it is not this year's: as the Tasks page writes dates. */
        private String dayLabel(int epochDay) {
            int[] date = ThotWidgetStore.civil(epochDay);
            int thisYear = ThotWidgetStore.civil(today)[0];
            String month = new DateFormatSymbols(Locale.getDefault()).getShortMonths()[date[1] - 1].replace(".", "");
            return date[2] + " " + month + (date[0] == thisYear ? "" : " " + date[0]);
        }

        @Override public RemoteViews getLoadingView() { return null; }

        @Override public int getViewTypeCount() { return 6; }

        @Override public long getItemId(int position) {
            return position < items.size() ? ((long) items.get(position).line << 8) | items.get(position).kind : position;
        }

        @Override public boolean hasStableIds() { return false; }
    }
}

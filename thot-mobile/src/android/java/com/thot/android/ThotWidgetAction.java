package com.thot.android;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * A tap on a row of the note widget. A widget's list has a single click template, and a
 * broadcast receiver may not start Thot from the background on newer Android, so the template
 * is this activity with no window: a tick is written to the file here, an open starts Thot.
 */
public final class ThotWidgetAction extends Activity {

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        final Intent intent = getIntent();
        final String note = intent.getStringExtra(ThotNoteWidget.EXTRA_NOTE);
        String kind = intent.getStringExtra(ThotNoteWidgetService.EXTRA_KIND);
        if (note != null && "tick".equals(kind)) {
            final int line = intent.getIntExtra(ThotNoteWidgetService.EXTRA_LINE, -1);
            final String raw = intent.getStringExtra(ThotNoteWidgetService.EXTRA_RAW);
            final android.content.Context app = getApplicationContext();
            new Thread(new Runnable() {
                @Override public void run() {
                    ThotWidgetStore.State state = ThotWidgetStore.state(app);
                    if (state != null && raw != null) ThotWidgetStore.tick(app, state.vault, note, line, raw);
                    // Ticked or refused because the note changed: draw what the file holds now.
                    ThotWidgetStore.refreshAll(app);
                }
            }, "thot-widget-tick").start();
        } else if (note != null) {
            // Started from this activity, which the widget tap launched: allowed in the foreground.
            startActivity(ThotWidgetStore.openActivity(this, note));
        }
        finish();
    }
}

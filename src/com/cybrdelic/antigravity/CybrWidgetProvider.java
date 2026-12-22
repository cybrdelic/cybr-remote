package com.cybrdelic.antigravity;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;

/**
 * Native Android Home Screen Widget displaying live running/waiting agent counts,
 * top active/recent conversations (1-tap resume), plus quick New Chat & Voice launch.
 */
public final class CybrWidgetProvider extends AppWidgetProvider {
    static final String EXTRA_WIDGET_ACTION = "cybr_widget_action";
    static final String ACTION_NEW_CHAT = "new_chat";
    static final String ACTION_VOICE_CHAT = "voice_chat";

    private static final String PREF_WIDGET = "cybr-widget-snap";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (context == null || appWidgetManager == null || appWidgetIds == null) return;
        for (int appWidgetId : appWidgetIds) {
            appWidgetManager.updateAppWidget(appWidgetId, buildRemoteViews(context));
        }
    }

    static void updateSnapshot(Context ctx, List<Models.ConversationItem> convs, String connLabel) {
        if (ctx == null) return;
        int running = 0;
        int waiting = 0;
        List<Models.ConversationItem> picks = new ArrayList<>();
        if (convs != null) {
            for (Models.ConversationItem c : convs) {
                if (c == null || c.archived) continue;
                if (c.isRunning()) running++;
                if (c.isWaiting()) waiting++;
            }
            for (Models.ConversationItem c : convs) {
                if (c != null && !c.archived && (c.isWaiting() || c.isRunning())) {
                    picks.add(c);
                    if (picks.size() >= 2) break;
                }
            }
            if (picks.size() < 2) {
                for (Models.ConversationItem c : convs) {
                    if (c == null || c.archived) continue;
                    boolean dup = false;
                    for (Models.ConversationItem p : picks) if (p.id.equals(c.id)) { dup = true; break; }
                    if (!dup) {
                        picks.add(c);
                        if (picks.size() >= 2) break;
                    }
                }
            }
        }
        String statusText;
        if (waiting > 0) statusText = waiting + " waiting";
        else if (running > 0) statusText = running + " running";
        else statusText = (connLabel != null && !connLabel.isEmpty()) ? connLabel : "Ready";

        SharedPreferences.Editor ed = ctx.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE).edit();
        ed.putString("status", statusText);
        ed.putInt("statusColor", waiting > 0 ? 0xFFEAB308 : (running > 0 ? 0xFF4ADE80 : 0xFF9EA6B5));
        for (int i = 0; i < 2; i++) {
            String pfx = "r" + (i + 1) + "_";
            if (i < picks.size()) {
                Models.ConversationItem item = picks.get(i);
                ed.putString(pfx + "id", item.id);
                ed.putString(pfx + "title", item.displayTitle());
                String sub = item.isWaiting() ? "Action needed"
                    : (item.isRunning() ? "Working"
                    : (!item.displayPreview().isEmpty() ? item.displayPreview() : item.providerLabel));
                ed.putString(pfx + "sub", sub);
            } else {
                ed.putString(pfx + "id", "");
                ed.putString(pfx + "title", "");
                ed.putString(pfx + "sub", "");
            }
        }
        ed.apply();

        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, CybrWidgetProvider.class));
            if (ids != null && ids.length > 0) {
                RemoteViews rv = buildRemoteViews(ctx);
                for (int id : ids) mgr.updateAppWidget(id, rv);
            }
        } catch (Throwable ignored) {}
    }

    private static RemoteViews buildRemoteViews(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE);
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.cybr_widget);

        rv.setTextViewText(R.id.widget_status, sp.getString("status", "Ready"));
        rv.setTextColor(R.id.widget_status, sp.getInt("statusColor", 0xFF9EA6B5));

        Intent openHome = new Intent(ctx, MainActivity.class);
        openHome.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.widget_brand, makePi(ctx, 1001, openHome));

        bindRow(ctx, rv, sp, "r1_", R.id.widget_row_1, R.id.widget_row_1_title, R.id.widget_row_1_sub, 1011, true);
        bindRow(ctx, rv, sp, "r2_", R.id.widget_row_2, R.id.widget_row_2_title, R.id.widget_row_2_sub, 1012, false);

        Intent newIntent = new Intent(ctx, MainActivity.class);
        newIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        newIntent.putExtra(EXTRA_WIDGET_ACTION, ACTION_NEW_CHAT);
        rv.setOnClickPendingIntent(R.id.widget_btn_new, makePi(ctx, 1021, newIntent));

        Intent voiceIntent = new Intent(ctx, MainActivity.class);
        voiceIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        voiceIntent.putExtra(EXTRA_WIDGET_ACTION, ACTION_VOICE_CHAT);
        rv.setOnClickPendingIntent(R.id.widget_btn_voice, makePi(ctx, 1022, voiceIntent));

        return rv;
    }

    private static void bindRow(Context ctx, RemoteViews rv, SharedPreferences sp, String pfx,
                                int rowId, int titleId, int subId, int reqCode, boolean showFallback) {
        String convId = sp.getString(pfx + "id", "");
        String title = sp.getString(pfx + "title", "");
        String sub = sp.getString(pfx + "sub", "");
        if (convId.isEmpty() && title.isEmpty()) {
            if (showFallback) {
                rv.setViewVisibility(rowId, View.VISIBLE);
                rv.setTextViewText(titleId, "Open CybrRemote");
                rv.setTextViewText(subId, "Tap to view recent threads");
                Intent i = new Intent(ctx, MainActivity.class);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                rv.setOnClickPendingIntent(rowId, makePi(ctx, reqCode, i));
            } else {
                rv.setViewVisibility(rowId, View.GONE);
            }
            return;
        }
        rv.setViewVisibility(rowId, View.VISIBLE);
        rv.setTextViewText(titleId, title);
        rv.setTextViewText(subId, sub);
        Intent openConv = new Intent(ctx, MainActivity.class);
        openConv.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        openConv.putExtra(BridgeMonitorService.EXTRA_OPEN_CONV_ID, convId);
        rv.setOnClickPendingIntent(rowId, makePi(ctx, reqCode, openConv));
    }

    private static PendingIntent makePi(Context ctx, int reqCode, Intent intent) {
        return PendingIntent.getActivity(ctx, reqCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}

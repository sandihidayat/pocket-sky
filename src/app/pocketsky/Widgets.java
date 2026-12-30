// Changelog
// 0.8.0: full-width layout, six slots, kecamatan name, scenery background.
// 0.7.0: concept design; five upcoming slots; three day columns; real fetch time.
package app.pocketsky;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Today and 3-day widgets, both 4x1, sharing one frame. Tapping
 * fetches the latest BMKG forecast; tapping the location opens the app.
 * Nothing ever updates in the background (updatePeriodMillis=0).
 * BMKG attribution lives in the app itself.
 */
final class Widgets {
    private Widgets() {}

    static final String ACTION_REFRESH = "app.pocketsky.action.WIDGET_REFRESH";

    static void updateAll(Context c) {
        drawAll(c, false);
    }

    private static void drawAll(Context c, boolean loading) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(c);
        Class<?>[] today = {TodayWidgetProvider.class, TodayCompactWidgetProvider.class};
        for (Class<?> p : today) {
            for (int id : mgr.getAppWidgetIds(new ComponentName(c, p))) {
                mgr.updateAppWidget(id, buildToday(c, id, p, loading));
            }
        }
        for (int id : mgr.getAppWidgetIds(new ComponentName(c, ThreeDayWidgetProvider.class))) {
            mgr.updateAppWidget(id, buildThreeDay(c, id, loading));
        }
    }

    private static PendingIntent refreshIntent(Context c, Class<?> provider) {
        Intent intent = new Intent(c, provider).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(c, provider.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Time of the last successful BMKG fetch; adds the date if it was not today. */
    private static String updatedLabel(Core.Forecast f) {
        if (f == null || f.fetchedAt <= 0) return "Not updated";
        SimpleDateFormat day = new SimpleDateFormat("yyyyMMdd", Locale.US);
        Date at = new Date(f.fetchedAt);
        if (day.format(at).equals(day.format(new Date()))) {
            return "Updated " + Core.timeLabel(f.fetchedAt);
        }
        return "Updated " + new SimpleDateFormat("d MMM", Locale.ENGLISH).format(at);
    }

    /** Kecamatan only, e.g. "Lembang". */
    private static String placeName(Core.Forecast f) {
        if (f.kecamatan != null && !f.kecamatan.isEmpty()) return f.kecamatan;
        if (f.desa != null && !f.desa.isEmpty()) return f.desa;
        return f.placeLine();
    }

    /** Background bitmap matching this widget's size in portrait. */
    private static void bindBackground(Context c, RemoteViews views, int id) {
        Bundle o = AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
        int wDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int hDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        if (wDp <= 0) wDp = 350;
        if (hDp <= 0) hDp = 100;
        float density = c.getResources().getDisplayMetrics().density;
        // Capped so the bitmap stays well inside the RemoteViews size limit.
        float scale = Math.min(density, 1100f / wDp);
        views.setImageViewBitmap(R.id.wBg, WidgetArt.background(
                Math.round(wDp * scale), Math.round(hDp * scale), scale));
    }

    /**
     * Location and update time, shared by both widgets. The location opens
     * the app, where it is changed; everywhere else refreshes.
     */
    private static void bindFrame(Context c, RemoteViews views, int id, Core.Forecast f,
                                  PendingIntent tap, boolean loading) {
        bindBackground(c, views, id);
        views.setOnClickPendingIntent(R.id.widgetRoot, tap);
        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.wLocation, open);
        views.setTextViewText(R.id.wLocation, f != null ? placeName(f)
                : Core.savedAdm4(c) == null ? "Set location" : "Pocket Sky");
        views.setTextViewText(R.id.wUpdated, loading ? "Updating…" : updatedLabel(f));
        boolean failed = Core.prefs(c).getString("last_error", null) != null;
        views.setTextViewCompoundDrawablesRelative(R.id.wUpdated,
                failed ? R.drawable.ic_clock_warn : R.drawable.ic_clock, 0, 0, 0);
    }

    private static void showMessage(RemoteViews views, int content, boolean empty) {
        views.setViewVisibility(R.id.wCond, empty ? View.VISIBLE : View.GONE);
        views.setViewVisibility(content, empty ? View.GONE : View.VISIBLE);
    }

    private static int slotIcon(Core.Slot s) {
        int icon = Core.iconRes(s.desc);
        int hour = Integer.parseInt(s.time.substring(0, 2));
        boolean night = hour >= 18 || hour < 6;
        return night && icon == R.drawable.ic_wx_sun ? R.drawable.ic_wx_moon : icon;
    }

    static RemoteViews buildToday(Context c, int id, Class<?> provider, boolean loading) {
        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_today_compact);
        Core.Forecast f = Core.cachedForecast(c);
        bindFrame(c, views, id, f, refreshIntent(c, provider), loading);
        views.removeAllViews(R.id.wSlots);
        List<Core.Slot> slots = f == null
                ? Collections.<Core.Slot>emptyList() : Core.upcomingSlots(f, 6);
        showMessage(views, R.id.wSlots, slots.isEmpty());
        for (Core.Slot s : slots) {
            RemoteViews slot = new RemoteViews(c.getPackageName(), R.layout.widget_slot);
            slot.setTextViewText(R.id.sTemp, s.temp + "°");
            slot.setImageViewResource(R.id.sIcon, slotIcon(s));
            slot.setContentDescription(R.id.sIcon, s.desc);
            slot.setTextViewText(R.id.sTime, Core.hourLabel(s.time));
            views.addView(R.id.wSlots, slot);
        }
        return views;
    }

    private static String columnLabel(Core.Forecast f, Core.Day day) {
        if (day.date.equals(f.todayAtLocation())) return "Today";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day.date);
            return new SimpleDateFormat("EEE, MMM d", Locale.ENGLISH).format(d);
        } catch (Exception e) {
            return day.date;
        }
    }

    static RemoteViews buildThreeDay(Context c, int id, boolean loading) {
        RemoteViews views = new RemoteViews(c.getPackageName(), R.layout.widget_3day);
        Core.Forecast f = Core.cachedForecast(c);
        bindFrame(c, views, id, f, refreshIntent(c, ThreeDayWidgetProvider.class), loading);
        views.removeAllViews(R.id.wDays);
        boolean empty = f == null || f.days.isEmpty();
        showMessage(views, R.id.wDays, empty);
        if (empty) return views;
        int start = f.todayIndex();
        // Always three columns so their widths stay equal with an old cache.
        for (int n = 0; n < 3; n++) {
            RemoteViews col = new RemoteViews(c.getPackageName(), R.layout.widget_day_col);
            col.setViewVisibility(R.id.dDivider, n == 0 ? View.INVISIBLE : View.VISIBLE);
            if (start + n < f.days.size()) {
                Core.Day day = f.days.get(start + n);
                Core.Slot head = day.headline();
                col.setTextViewText(R.id.dDay, columnLabel(f, day));
                col.setTextViewText(R.id.dTemps, day.minTemp() + "° / " + day.maxTemp() + "°");
                col.setImageViewResource(R.id.dIcon, Core.iconRes(head.desc));
                col.setContentDescription(R.id.dIcon, head.desc);
            } else {
                col.setTextViewText(R.id.dDay, "");
                col.setViewVisibility(R.id.dIcon, View.INVISIBLE);
            }
            views.addView(R.id.wDays, col);
        }
        return views;
    }

    /** Shared tap handling for both providers. */
    static void handleReceive(final AppWidgetProvider provider, final Context c, Intent intent) {
        if (!ACTION_REFRESH.equals(intent.getAction())) return;
        final String adm4 = Core.savedAdm4(c);
        if (adm4 == null) {
            // No location saved yet: redraw with the setup note, never open the app.
            updateAll(c);
            return;
        }
        drawAll(c, true);
        final AppWidgetProvider.PendingResult pending = provider.goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Core.refresh(c, adm4);
                } catch (Exception e) {
                    Core.saveError(c, String.valueOf(e.getMessage()));
                } finally {
                    updateAll(c);
                    pending.finish();
                }
            }
        }).start();
    }
}

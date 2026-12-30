// Changelog
// 0.8.0: redraw on resize.
// 0.7.0: uses the shared Today design.
package app.pocketsky;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Must be public: Android instantiates manifest receivers by reflection. */
public class TodayWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        // Placement/reboot only redraws the cache; fetching needs a tap.
        Widgets.updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int appWidgetId, Bundle options) {
        Widgets.updateAll(context); // redraw the background at the new size
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        Widgets.handleReceive(this, context, intent);
    }
}

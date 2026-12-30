package app.pocketsky;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Pocket Sky: 3-day BMKG forecast, manual refresh only.
 * Opening the app shows the cached forecast and fetches nothing.
 */
public class MainActivity extends Activity {
    private static final int REQ_LOCATION = 1;

    private TextView locationText;
    private TextView statusText;
    private LinearLayout daysContainer;
    private Button refreshButton;
    private Button locationButton;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        locationText = findViewById(R.id.locationText);
        statusText = findViewById(R.id.statusText);
        daysContainer = findViewById(R.id.daysContainer);
        refreshButton = findViewById(R.id.refreshButton);
        locationButton = findViewById(R.id.locationButton);

        refreshButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String adm4 = Core.savedAdm4(MainActivity.this);
                if (adm4 == null) {
                    Toast.makeText(MainActivity.this,
                            "Tap Update location first", Toast.LENGTH_SHORT).show();
                    return;
                }
                fetch(adm4);
            }
        });
        locationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateLocation();
            }
        });
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render(); // cache only; a widget tap may have refreshed it
    }

    // ---------- rendering ----------
    private void render() {
        Core.Forecast f = Core.cachedForecast(this);
        daysContainer.removeAllViews();
        if (f == null || f.days.isEmpty()) {
            locationText.setText(Core.savedAdm4(this) == null
                    ? "No location saved yet"
                    : "Location saved — tap Refresh");
            statusText.setText(Core.savedAdm4(this) == null
                    ? "Tap Update location once; it stays saved until you update it again."
                    : "");
            return;
        }
        locationText.setText(f.placeLine()
                + (f.provinsi != null ? "\n" + f.provinsi : ""));
        String error = Core.prefs(this).getString("last_error", null);
        statusText.setText("Updated " + Core.dateTimeLabel(f.fetchedAt)
                + (error != null ? "  ·  last update failed" : ""));
        int start = f.todayIndex();
        int shown = 0;
        for (int i = start; i < f.days.size() && shown < 3; i++, shown++) {
            daysContainer.addView(dayCard(f, f.days.get(i)));
        }
    }

    private View dayCard(Core.Forecast f, Core.Day day) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.card_bg);
        int pad = dp(16);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);

        Core.Slot head = day.headline();
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(f.dayLabel(day) + "  ·  " + f.dateLabel(day), 17, "#EAF2F8", true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        header.addView(text(day.minTemp() + "–" + day.maxTemp() + "°C", 17, "#FFC857", true));
        card.addView(header);
        card.addView(text(Core.icon(head.desc) + "  " + head.desc
                + (Core.severity(head.desc) >= 3 ? " from " + head.time : ""),
                14, "#9FB3C8", false));

        for (Core.Slot s : day.slots) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, dp(7));

            TextView time = text(s.time, 14, "#9FB3C8", false);
            time.setWidth(dp(52));
            row.addView(time);

            TextView icon = text(Core.icon(s.desc), 18, "#EAF2F8", false);
            icon.setWidth(dp(38));
            icon.setGravity(Gravity.CENTER);
            row.addView(icon);

            TextView temp = text(s.temp + "°", 15, "#EAF2F8", true);
            temp.setWidth(dp(44));
            row.addView(temp);

            TextView desc = text(s.desc, 14, "#CFE6F2", false);
            desc.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(desc);

            row.addView(text("💧" + s.humidity + "%", 13, "#7FB3D5", false));
            card.addView(row);
        }
        return card;
    }

    private TextView text(String value, int sp, String color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(value);
        tv.setTextSize(sp);
        tv.setTextColor(Color.parseColor(color));
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ---------- actions ----------
    private void setBusy(boolean value, String status) {
        busy = value;
        refreshButton.setEnabled(!value);
        locationButton.setEnabled(!value);
        if (status != null) statusText.setText(status);
    }

    private void fetch(final String adm4) {
        if (busy) return;
        setBusy(true, "Fetching BMKG forecast…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Core.refresh(MainActivity.this, adm4);
                    Widgets.updateAll(MainActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setBusy(false, null);
                            render();
                        }
                    });
                } catch (final Exception e) {
                    Core.saveError(MainActivity.this, String.valueOf(e.getMessage()));
                    Widgets.updateAll(MainActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setBusy(false, null);
                            render();
                            Toast.makeText(MainActivity.this,
                                    "Update failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void updateLocation() {
        if (busy) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            return;
        }
        setBusy(true, "Finding your location (one GPS fix)…");
        final LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        final Handler handler = new Handler(Looper.getMainLooper());
        final boolean[] done = {false};

        final LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(Location location) {
                if (done[0]) return;
                done[0] = true;
                handler.removeCallbacksAndMessages(null);
                try { lm.removeUpdates(this); } catch (Exception ignored) {}
                onFix(location.getLatitude(), location.getLongitude());
            }

            @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
            @Override public void onProviderEnabled(String provider) {}
            @Override public void onProviderDisabled(String provider) {}
        };

        boolean requested = false;
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, listener, Looper.getMainLooper());
                requested = true;
            }
        } catch (Exception ignored) {}
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, listener, Looper.getMainLooper());
                requested = true;
            }
        } catch (Exception ignored) {}

        if (!requested) {
            done[0] = true;
            setBusy(false, null);
            Toast.makeText(this, "Location is turned off on this phone", Toast.LENGTH_LONG).show();
            render();
            return;
        }
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (done[0]) return;
                done[0] = true;
                try { lm.removeUpdates(listener); } catch (Exception ignored) {}
                Location last = null;
                try {
                    for (String provider : lm.getProviders(true)) {
                        Location l = lm.getLastKnownLocation(provider);
                        if (l != null && (last == null || l.getTime() > last.getTime())) last = l;
                    }
                } catch (Exception ignored) {}
                if (last != null) {
                    onFix(last.getLatitude(), last.getLongitude());
                } else {
                    setBusy(false, null);
                    Toast.makeText(MainActivity.this,
                            "Could not get a location fix — try again outdoors",
                            Toast.LENGTH_LONG).show();
                    render();
                }
            }
        }, 25000);
    }

    private void onFix(final double lat, final double lon) {
        statusText.setText("Matching your village…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    double[] dist = new double[1];
                    final String adm4 = Core.nearestAdm4(MainActivity.this, lat, lon, dist);
                    Core.saveLocation(MainActivity.this, adm4, lat, lon);
                    Core.refresh(MainActivity.this, adm4);
                    Widgets.updateAll(MainActivity.this);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setBusy(false, null);
                            render();
                            Toast.makeText(MainActivity.this,
                                    String.format(Locale.US, "Location saved (%s)", adm4),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setBusy(false, null);
                            render();
                            Toast.makeText(MainActivity.this,
                                    "Location update failed: " + e.getMessage(),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_LOCATION) return;
        for (int r : grantResults) {
            if (r == PackageManager.PERMISSION_GRANTED) {
                updateLocation();
                return;
            }
        }
        Toast.makeText(this, "Location permission is needed to find your village",
                Toast.LENGTH_LONG).show();
    }
}

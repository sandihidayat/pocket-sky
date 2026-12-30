// Changelog
// 0.7.0: upcomingSlots() replaces the daylight-only slot filter.
package app.pocketsky;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/** Storage, BMKG fetch/parse, and offline GPS -> village (adm4) matching. */
final class Core {
    private Core() {}

    // ---------- storage ----------
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("pocket_sky", Context.MODE_PRIVATE);
    }

    static String savedAdm4(Context c) {
        return prefs(c).getString("adm4", null);
    }

    static void saveLocation(Context c, String adm4, double lat, double lon) {
        prefs(c).edit()
                .putString("adm4", adm4)
                .putFloat("lat", (float) lat)
                .putFloat("lon", (float) lon)
                .apply();
    }

    static void saveForecast(Context c, String json) {
        prefs(c).edit()
                .putString("forecast_json", json)
                .putLong("fetched_at", System.currentTimeMillis())
                .remove("last_error")
                .apply();
    }

    static void saveError(Context c, String error) {
        prefs(c).edit().putString("last_error", error).apply();
    }

    static Forecast cachedForecast(Context c) {
        String json = prefs(c).getString("forecast_json", null);
        if (json == null) return null;
        try {
            Forecast f = parse(json);
            f.fetchedAt = prefs(c).getLong("fetched_at", 0);
            return f;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- model ----------
    static final class Slot {
        String date;       // yyyy-MM-dd, location-local
        String time;       // HH:mm, location-local
        int temp;
        int humidity;
        String desc;       // English condition
        String descId;     // Indonesian condition
        double windKmh;
        String windDir;
    }

    static final class Day {
        String date;
        final List<Slot> slots = new ArrayList<>();

        int minTemp() {
            int m = Integer.MAX_VALUE;
            for (Slot s : slots) m = Math.min(m, s.temp);
            return m;
        }

        int maxTemp() {
            int m = Integer.MIN_VALUE;
            for (Slot s : slots) m = Math.max(m, s.temp);
            return m;
        }

        /** Rain/thunder headline wins (it is what you plan around); else most frequent. */
        Slot headline() {
            Slot worst = null;
            for (Slot s : slots) {
                if (severity(s.desc) >= 3 && (worst == null || severity(s.desc) > severity(worst.desc))) {
                    worst = s;
                }
            }
            if (worst != null) return worst;
            Map<String, Integer> counts = new LinkedHashMap<>();
            Map<String, Slot> first = new LinkedHashMap<>();
            for (Slot s : slots) {
                counts.put(s.desc, counts.containsKey(s.desc) ? counts.get(s.desc) + 1 : 1);
                if (!first.containsKey(s.desc)) first.put(s.desc, s);
            }
            String best = null;
            int bestN = -1;
            for (Map.Entry<String, Integer> e : counts.entrySet()) {
                if (e.getValue() > bestN) { bestN = e.getValue(); best = e.getKey(); }
            }
            return first.get(best);
        }
    }

    static final class Forecast {
        String adm4;
        String desa;
        String kecamatan;
        String kotkab;
        String provinsi;
        String timezone;   // e.g. Asia/Jakarta
        long fetchedAt;
        final List<Day> days = new ArrayList<>();

        String placeLine() {
            StringBuilder sb = new StringBuilder();
            if (desa != null) sb.append(desa);
            if (kecamatan != null && !kecamatan.equals(desa)) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(kecamatan);
            }
            if (kotkab != null) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(kotkab);
            }
            return sb.toString();
        }

        /** Index of the day that is "today" at the forecast location, or 0. */
        int todayIndex() {
            String today = todayAtLocation();
            for (int i = 0; i < days.size(); i++) {
                if (days.get(i).date.equals(today)) return i;
            }
            // Cache may be from yesterday: first day on/after today, else last day.
            for (int i = 0; i < days.size(); i++) {
                if (days.get(i).date.compareTo(today) > 0) return i;
            }
            return Math.max(0, days.size() - 1);
        }

        String todayAtLocation() {
            TimeZone tz = timezone != null ? TimeZone.getTimeZone(timezone) : TimeZone.getDefault();
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            fmt.setTimeZone(tz);
            return fmt.format(new Date());
        }

        String dayLabel(Day day) {
            String today = todayAtLocation();
            if (day.date.equals(today)) return "Today";
            Calendar cal = Calendar.getInstance(
                    timezone != null ? TimeZone.getTimeZone(timezone) : TimeZone.getDefault());
            cal.add(Calendar.DAY_OF_YEAR, 1);
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            fmt.setTimeZone(cal.getTimeZone());
            if (day.date.equals(fmt.format(cal.getTime()))) return "Tomorrow";
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day.date);
                return new SimpleDateFormat("EEE", Locale.ENGLISH).format(d);
            } catch (Exception e) {
                return day.date;
            }
        }

        String dateLabel(Day day) {
            try {
                Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(day.date);
                return new SimpleDateFormat("EEE, d MMM", Locale.ENGLISH).format(d);
            } catch (Exception e) {
                return day.date;
            }
        }
    }

    static int severity(String desc) {
        if (desc == null) return 0;
        String d = desc.toLowerCase(Locale.US);
        if (d.contains("thunder")) return 5;
        if (d.contains("heavy rain")) return 4;
        if (d.contains("rain")) return 3;
        if (d.contains("fog") || d.contains("haze") || d.contains("smoke")) return 2;
        if (d.contains("cloud") || d.contains("overcast")) return 1;
        return 0;
    }

    static String icon(String desc) {
        if (desc == null) return "☁";
        String d = desc.toLowerCase(Locale.US);
        if (d.contains("thunder")) return "⛈";
        if (d.contains("rain")) return "🌧";
        if (d.contains("fog") || d.contains("haze") || d.contains("smoke")) return "🌫";
        if (d.contains("mostly cloudy") || d.contains("overcast")) return "☁";
        if (d.contains("partly")) return "⛅";
        if (d.contains("sunny") || d.contains("clear")) return "☀";
        return "☁";
    }

    /** Custom flat vector icon for widgets (no emoji). */
    static int iconRes(String desc) {
        if (desc == null) return R.drawable.ic_wx_cloud;
        String d = desc.toLowerCase(Locale.US);
        if (d.contains("thunder")) return R.drawable.ic_wx_thunder;
        if (d.contains("heavy rain")) return R.drawable.ic_wx_heavy;
        if (d.contains("rain") || d.contains("shower")) return R.drawable.ic_wx_rain;
        if (d.contains("fog") || d.contains("haze") || d.contains("smoke")) return R.drawable.ic_wx_fog;
        if (d.contains("mostly cloudy") || d.contains("overcast")) return R.drawable.ic_wx_cloud;
        if (d.contains("partly")) return R.drawable.ic_wx_partly;
        if (d.contains("sunny") || d.contains("clear")) return R.drawable.ic_wx_sun;
        return R.drawable.ic_wx_cloud;
    }

    /** "14:00" -> "2 pm", "08:00" -> "8 am". */
    static String hourLabel(String time) {
        int h = Integer.parseInt(time.substring(0, 2));
        String suffix = h < 12 ? "am" : "pm";
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return h12 + " " + suffix;
    }

    /** The 3-hour slot in progress plus the ones after it, crossing midnight. */
    static List<Slot> upcomingSlots(Forecast f, int max) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        fmt.setTimeZone(f.timezone != null
                ? TimeZone.getTimeZone(f.timezone) : TimeZone.getDefault());
        String cutoff = fmt.format(new Date(System.currentTimeMillis() - 3 * 3600000L));
        List<Slot> out = new ArrayList<>();
        for (Day day : f.days) {
            for (Slot s : day.slots) {
                if (out.size() < max && (s.date + " " + s.time).compareTo(cutoff) > 0) out.add(s);
            }
        }
        return out;
    }

    // ---------- BMKG ----------
    static String fetchJson(String adm4) throws Exception {
        URL url = new URL("https://api.bmkg.go.id/publik/prakiraan-cuaca?adm4=" + adm4);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("User-Agent", "PocketSky/0.1 (Android; BMKG forecast client)");
        conn.setRequestProperty("Accept", "application/json");
        try {
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            if (code < 200 || code >= 300) {
                throw new Exception("BMKG answered HTTP " + code);
            }
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    /** Fetch, cache, and return the forecast. Throws on network/parse failure. */
    static Forecast refresh(Context c, String adm4) throws Exception {
        String json = fetchJson(adm4);
        Forecast f = parse(json);
        if (f.days.isEmpty()) throw new Exception("BMKG returned no forecast slots");
        saveForecast(c, json);
        f.fetchedAt = System.currentTimeMillis();
        return f;
    }

    static Forecast parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject lokasi = root.getJSONObject("lokasi");
        Forecast f = new Forecast();
        f.adm4 = lokasi.optString("adm4", null);
        f.desa = lokasi.optString("desa", null);
        f.kecamatan = lokasi.optString("kecamatan", null);
        f.kotkab = lokasi.optString("kotkab", null);
        f.provinsi = lokasi.optString("provinsi", null);
        f.timezone = lokasi.optString("timezone", null);

        JSONArray data = root.getJSONArray("data");
        if (data.length() == 0) return f;
        JSONArray cuaca = data.getJSONObject(0).getJSONArray("cuaca");
        Map<String, Day> byDate = new LinkedHashMap<>();
        for (int i = 0; i < cuaca.length(); i++) {
            JSONArray group = cuaca.getJSONArray(i);
            for (int j = 0; j < group.length(); j++) {
                JSONObject o = group.getJSONObject(j);
                String local = o.optString("local_datetime", "");
                if (local.length() < 16) continue;
                Slot s = new Slot();
                s.date = local.substring(0, 10);
                s.time = local.substring(11, 16);
                s.temp = o.optInt("t", 0);
                s.humidity = o.optInt("hu", 0);
                s.desc = o.optString("weather_desc_en", o.optString("weather_desc", ""));
                s.descId = o.optString("weather_desc", "");
                s.windKmh = o.optDouble("ws", 0);
                s.windDir = o.optString("wd", "");
                Day day = byDate.get(s.date);
                if (day == null) {
                    day = new Day();
                    day.date = s.date;
                    byDate.put(s.date, day);
                    f.days.add(day);
                }
                day.slots.add(s);
            }
        }
        return f;
    }

    // ---------- offline nearest village ----------
    // assets/villages.bin: "PSKY1" + int32 count, then 11 bytes per village:
    // prov, regency, district (1 byte each), village (2 bytes BE),
    // lat*10000 (3 bytes BE signed), lon*10000 (3 bytes BE unsigned).
    static String nearestAdm4(Context c, double lat, double lon, double[] distanceKmOut) throws Exception {
        byte[] buf;
        try (InputStream in = c.getAssets().open("villages.bin")) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(1 << 20);
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) out.write(chunk, 0, n);
            buf = out.toByteArray();
        }
        int count = ((buf[5] & 0xFF) << 24) | ((buf[6] & 0xFF) << 16) | ((buf[7] & 0xFF) << 8) | (buf[8] & 0xFF);
        double cosLat = Math.cos(Math.toRadians(lat));
        double best = Double.MAX_VALUE;
        int bestOff = -1;
        int off = 9;
        for (int i = 0; i < count; i++, off += 11) {
            int laRaw = ((buf[off + 5] & 0xFF) << 16) | ((buf[off + 6] & 0xFF) << 8) | (buf[off + 7] & 0xFF);
            if ((laRaw & 0x800000) != 0) laRaw -= 0x1000000;
            int loRaw = ((buf[off + 8] & 0xFF) << 16) | ((buf[off + 9] & 0xFF) << 8) | (buf[off + 10] & 0xFF);
            double dLat = laRaw / 10000.0 - lat;
            double dLon = (loRaw / 10000.0 - lon) * cosLat;
            double d = dLat * dLat + dLon * dLon;
            if (d < best) {
                best = d;
                bestOff = off;
            }
        }
        if (bestOff < 0) throw new Exception("Village data is empty");
        int prov = buf[bestOff] & 0xFF;
        int reg = buf[bestOff + 1] & 0xFF;
        int dist = buf[bestOff + 2] & 0xFF;
        int village = ((buf[bestOff + 3] & 0xFF) << 8) | (buf[bestOff + 4] & 0xFF);
        if (distanceKmOut != null && distanceKmOut.length > 0) {
            distanceKmOut[0] = Math.sqrt(best) * 111.32;
        }
        return String.format(Locale.US, "%02d.%02d.%02d.%04d", prov, reg, dist, village);
    }

    static String timeLabel(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis));
    }

    static String dateTimeLabel(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("d MMM, HH:mm", Locale.ENGLISH).format(new Date(millis));
    }
}

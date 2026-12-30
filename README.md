<!-- Changelog
0.8.0: widget section updated.
0.7.0: widget section rewritten for the new design.
-->
# Pocket Sky

A light Android weather app showing the BMKG 3-day forecast (today to the
day after tomorrow, 3-hour slots) for one saved location.

- **Manual only.** Nothing updates in the background. Opening the app shows
  the cached forecast. Tap **Refresh** in the app, or tap anywhere on a
  widget, to fetch the latest data.
- **Two 4×1 widgets:** "Pocket Sky — Today" (six 3-hour slots) and
  "Pocket Sky — 3 days". Both show the kecamatan at top-center and the last
  successful BMKG fetch at bottom-center (amber clock if the latest attempt
  failed), over a mountain background. Tapping the location opens the app;
  tapping elsewhere updates both.
- **Location:** tap **Update location** once. The app takes a single GPS
  fix, matches it offline to the nearest village (desa/kelurahan) code
  (`adm4`), saves that code, and keeps using it until you update location
  again. Exact GPS coordinates never leave the phone; only the village
  code is sent to BMKG.
- Permissions: internet + location (while-in-use only). No background
  service, no alarms, no accounts.

## Data sources

- Forecast: BMKG open data API,
  `https://api.bmkg.go.id/publik/prakiraan-cuaca?adm4={kode}` —
  3 days, 3-hour slots, updated twice a day, 60 requests/minute/IP.
  BMKG is credited in the app and widgets as required.
- Village codes/centers: Kemendagri administrative codes with village
  center coordinates derived from Badan Informasi Geospasial (BIG)
  boundary data (dataset: dmxsan/indonesia-admin-boundaries, village
  table v2026.06). Packed into `assets/villages.bin` (83,536 village
  points, 11 bytes each: code + lat/lon at 4 decimal places).
  Near a village border the nearest-center match can pick the
  neighbouring village; the matched name from BMKG is shown in the app.

## Build

Framework-only Java, no Gradle and no libraries: `./build.sh` runs
aapt2 + javac + d8 + zipalign + apksigner. It expects an Android SDK
(build-tools 34.0.0, platform android-34) and a JDK; adjust the `SDK`
and `JDK` paths at the top of `build.sh` for your machine. A debug
keystore is generated automatically on first build if none exists.
Package `app.pocketsky`, minSdk 26, targetSdk 34.

Binary assets (`assets/villages.bin` and the launcher icon PNGs) are
not in this repository; take them from the source archive attached to
the latest release, or rebuild `villages.bin` from the dataset above.

## License

MIT — see [LICENSE](LICENSE). Forecast data is BMKG's and the village
dataset keeps its own terms; the license covers this app's code.

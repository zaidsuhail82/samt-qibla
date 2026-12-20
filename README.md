# Samt Qibla

An Android Qibla compass built for accuracy. It works with no internet: GPS, the phone's sensors and the maths on the phone are all it needs.

Developed by Muhammad Zaid Suhail.

## How it finds the Qibla

- **The Kaaba point.** Every number uses 21.4224991° N, 39.8261945° E (Plus Code 7GHXCRCG+XFW), the centre of the Kaaba with the Hatim.
- **The direction.** The Qibla is the start of the shortest path over the Earth to that point, solved on the WGS-84 ellipsoid with Charles Karney's geodesic method (GeographicLib). A flat map's straight line gives a different answer: from Slough it would say 133.38° instead of 118.36°.
- **True north.** The phone's compass points to magnetic north. The app turns that into true north with the World Magnetic Model 2025, worked out for your place and date.
- **A steady needle.** The fused rotation sensor is smoothed with a One Euro filter and drawn with a damped spring, so it stays still when you are still and follows quickly when you turn.
- **Checks on the compass.** The measured field strength and dip are compared with the model. When they do not match (metal nearby), the app says so.
- **Without the compass.** The sun, the moon or a shadow give the true direction from their computed positions. After a fix, the gyroscope holds the direction for several minutes, so metal no longer matters.
- **Rooms.** Measure a wall once and the Qibla is given as an angle from that wall.
- **Offline atlas.** About 238,000 towns and cities from GeoNames, searchable with no internet. Accents and well-known other names work too ("Mecca" finds Makkah).
- **Earth.** A globe of place names only (no borders), centred on you, with day and night as they are now. The shortest path to the Kaaba is a straight gold line on it; the phone's direction is a second line, and when they meet you face the Kaaba.

## Prayer times

Worked out on the phone for the exact spot and date, from the sun's position (NOAA solar equations):

- **Sunrise and Maghrib** when the sun's upper edge touches the horizon (0.833° below, with refraction).
- **Zawal** while the sun's disc crosses the meridian; **Dhuhr** once its trailing edge has passed.
- **Asr** when a shadow equals the object's length plus its noon shadow, and the **Hanafi** Asr at twice the length. Both are shown.
- **Fajr and Isha** depend on how far below the horizon the sun must be. Every common method is shown side by side (Muslim World League, Moonsighting Committee, ISNA, Karachi, Egypt, Umm al-Qura, Kuwait, Qatar, Singapore, Tehran) and you pick one. Where the sky never gets dark enough, a night rule applies.
- **Mosques.** About 1,500 of the world's best-known mosques from Wikidata: prayer times at any of them, with distance and Qibla.
- **Alerts** at the exact moment of each time you choose, with the phone's sound, any sound saved on the phone, vibration or silence.

The engine is tested against adhan-js 4.4.6 on 320 cases (8 places, 4 dates, 10 methods): sunrise and Maghrib agree within 3 seconds.

## Build

GitHub Actions builds everything on each push to `main`:

1. `tools/build_atlas.py` downloads GeoNames and writes `app/src/main/assets/atlas/places.bin`, and the mosque list with each mosque's town and time zone. The list itself (`tools/data/mosques.tsv`) comes from Wikidata through `tools/fetch_mosques.py` (the "Fetch mosque data" workflow).
2. Gradle runs the unit tests, then builds the test APK and the Play Store bundle.
3. The test APK goes on the **Test build** release.

To build on a computer, run the atlas step first:

```
python3 tools/build_atlas.py --download --out app/src/main/assets/atlas/places.bin
./gradlew assembleDebug
```

The Play Store bundle is signed when these repository secrets are set: `SAMT_KEYSTORE_BASE64`, `SAMT_KEYSTORE_PASSWORD`, `SAMT_KEY_ALIAS`, `SAMT_KEY_PASSWORD`.

## Tests

The unit tests check the maths against outside references: GeographicLib for the geodesics, all 12 official NOAA test values for WMM2025, astropy for the sun and moon, Google's Open Location Code for Plus Codes, and a numerical march along the ellipsoid for the rhumb line.

## Credits

- GeographicLib by Charles Karney, MIT licence
- World Magnetic Model 2025 by NOAA and the British Geological Survey, public domain
- Place names from [GeoNames](https://www.geonames.org), CC BY 4.0
- Mosque list from [Wikidata](https://www.wikidata.org), CC0
- Fonts: Reem Kufi, Amiri, Cormorant Garamond and EB Garamond, SIL Open Font Licence

© 2026 Muhammad Zaid Suhail

<p align="center">
  <a href="https://github.com/zaidsuhail82/samt-qibla/releases/tag/test-build"><img src="docs/banner.svg" width="100%" alt="Samt Qibla. An offline Qibla compass with exact prayer times, developed by Muhammad Zaid Suhail. It finds the shortest path to the Kaaba over the real shape of the Earth."></a>
</p>

<p align="center">
  <a href="https://github.com/zaidsuhail82/samt-qibla/releases/tag/test-build"><img src="docs/download.svg" height="64" alt="Download the Android test app"></a>
</p>

<p align="center">
  <a href="https://github.com/zaidsuhail82/samt-qibla/actions/workflows/android.yml"><img src="https://github.com/zaidsuhail82/samt-qibla/actions/workflows/android.yml/badge.svg" alt="Android build"></a>
  <img src="https://img.shields.io/badge/Android-8.0%20and%20newer-121E45" alt="Android 8.0 and newer">
  <img src="https://img.shields.io/badge/internet-not%20needed-8C6A2B" alt="No internet needed">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-1B2B5A" alt="Kotlin and Jetpack Compose">
</p>

# Samt Qibla

Samt Qibla is an Android app that shows the exact direction to the Kaaba, and the prayer times for the exact spot you are standing on. It works with no internet at all: GPS, the phone's sensors and the maths on the phone are all it needs. The app has no internet permission, so nothing you do in it can leave your phone.

*Samt al-qibla* (سمت القبلة) is Arabic for the direction of the Qibla. The English word *azimuth* comes from the same Arabic word.

Developed by Muhammad Zaid Suhail.

## Contents

- [What it does](#what-it-does)
- [Screens](#screens)
- [How it finds the Qibla](#how-it-finds-the-qibla)
- [Prayer times](#prayer-times)
- [Install](#install)
- [Build it yourself](#build-it-yourself)
- [How the code is laid out](#how-the-code-is-laid-out)
- [Tests](#tests)
- [Credits](#credits)

## What it does

| | |
|---|---|
| **The exact Qibla** | The direction of the shortest path to the Kaaba over the real shape of the Earth. From Slough it is 118.36° from true north. |
| **True north** | A phone's compass points to magnetic north. The app corrects it with the World Magnetic Model 2025 for your place and date. |
| **A steady needle** | The needle stays still when you do and follows quickly when you turn. |
| **Compass check** | The app compares the magnetic field the phone measures with the one the Earth should have there, and tells you when metal nearby is bending it. |
| **No compass needed** | The sun, the moon or a shadow give the true direction from their computed positions. After a fix, the gyroscope holds it for several minutes. |
| **Rooms** | Put the back of the phone flat on a wall and the app tells you how far to turn from it. Save each room for next time. |
| **Earth** | A globe of place names, centred on you, with day and night as they are right now. The shortest path to the Kaaba is a straight gold line on it, and your phone is a second line. When they meet, you face the Kaaba. |
| **Prayer times** | Fajr, sunrise, zawal, Dhuhr, both Asr times, Maghrib, Isha, midnight and the last third of the night, worked out for your exact spot and date. Every common method is shown side by side, and you pick one. |
| **Alerts** | An alert at the exact second of each time you choose, with the phone's sound, any sound saved on the phone, vibration only or silence. |
| **Mosques** | About 1,600 of the world's best-known mosques. Pick one to see its prayer times on its own local clock, with its distance from you and its Qibla. |
| **Offline atlas** | About 238,000 towns and cities. Search them with no internet; other spellings work too, so "Mecca" finds Makkah. |
| **Private** | No account, no tracking, no ads and no internet permission. |

## Screens

<p align="center"><img src="docs/screens.jpg" width="100%" alt="The Qibla compass turning to the Qibla and facing it, the Earth globe, prayer times, alerts, mosques, the sun and the room screens"></p>
<p align="center"><sub>Drawn by the automatic screen test on a simulated phone in Slough, on every build.</sub></p>

## How it finds the Qibla

- **The Kaaba point.** Every number uses 21.4224991° N, 39.8261945° E (Plus Code 7GHXCRCG+XFW), the centre of the Kaaba with the Hatim.
- **The direction.** The Qibla is the start of the shortest path over the Earth to that point, solved on the WGS-84 ellipsoid with Charles Karney's geodesic method (GeographicLib). A straight line on a flat map gives a different answer: from Slough it would say 133.38° instead of 118.36°.
- **True north.** The phone's compass points to magnetic north. The app turns that into true north with the World Magnetic Model 2025, worked out for your place and date.
- **A steady needle.** The fused rotation sensor is smoothed with a One Euro filter and drawn with a damped spring.
- **Checks on the compass.** The measured field strength and dip are compared with the model. Only a large difference that lasts a few seconds counts, so normal indoor noise does not set off a warning.
- **Without the compass.** The sun, the moon or a shadow give the true direction from their computed positions. After a fix, the gyroscope holds the direction, so metal no longer matters.
- **Offline atlas.** Built from GeoNames into a compact file inside the app, with accents and well-known other names searchable.

## Prayer times

Every time is worked out on the phone from the sun's position, for the exact spot and second. No timetable is downloaded.

- **Sunrise and Maghrib** are when the sun's top edge touches the horizon: 0.833° below it, allowing for the air bending the light.
- **Zawal** is while the sun's disc crosses its highest point, about two minutes. **Dhuhr** starts once its trailing edge has passed.
- **Asr** is when a shadow equals the object's length plus its noon shadow (twice the length for the Hanafi Asr). Shadows are cast by the sun as you see it, so both shadows are taken from the sun lifted by the air, which most apps leave out.
- **Fajr and Isha** depend on how dark the sky must be. The app groups the methods: by the seasons (the Moonsighting Committee, with the general, red and white shafaq) and by a fixed angle (Muslim World League, ISNA, Karachi, Egypt, Umm al-Qura, Kuwait, Qatar, Singapore, Tehran).
- **Summer nights.** Where the sign never comes, as in UK summers, the app uses the local relative estimation agreed by the Muslim World League Fiqh Council and the International Astronomical Center (2009): the real time whenever the sign is there, however late, and on nights it never comes, this place's own share of the night, averaged over the year, with 5-minute steps so nothing jumps. The classic seventh, middle and angle rules are there too.
- **The night.** Its middle counted from sunset to Fajr (and to sunrise, which some use), Tahajjud in the last third, and the prayer of Dawud.

In Slough on 20 December 2026 the Muslim World League puts Isha at 17:53 and the Moonsighting Committee at 17:34. In June the sun there never gets 17° below the horizon; the app shows how each rule handles that, with the year's numbers for that exact place. The maths screen in the app gives every formula with today's values.

The Prayer tab takes the colour of the real sky over you, worked out from sunlight scattering in the air (Rayleigh and haze), ozone absorption and the Earth's shadow, for the sun's exact depth below the horizon. A home screen widget shows the next prayer with a countdown.

The Hijri date follows the Umm al-Qura calendar. Where the month starts by local moon sighting, it can differ by a day.

## Install

1. On your phone, open the [Test build release](https://github.com/zaidsuhail82/samt-qibla/releases/tag/test-build) and download **samt-qibla-test.apk**.
2. Open the file. If Android asks, allow installs from your browser or file manager.
3. Open Samt Qibla and allow location. The camera is used only for the sky fix, and notifications only for prayer alerts.

The test app is built again from `main` after every change.

## Build it yourself

GitHub Actions builds everything on each push to `main`:

1. `tools/build_atlas.py` downloads GeoNames and writes the offline atlas, then the mosque list with each mosque's town and time zone. The list itself, `tools/data/mosques.tsv`, comes from Wikidata through `tools/fetch_mosques.py` (the *Fetch mosque data* workflow).
2. Gradle runs the unit tests, then builds the test APK and the Play Store bundle, and checks that the app asks for no internet permission.
3. The screen test draws every screen on a simulated phone, and the test APK goes on the Test build release.

To build on a computer, run the atlas step first:

```
python3 tools/build_atlas.py --download --out app/src/main/assets/atlas/places.bin \
    --mosques tools/data/mosques.tsv --mosques-out app/src/main/assets/atlas/mosques.tsv
./gradlew assembleDebug
```

The Play Store bundle is signed when these repository secrets are set: `SAMT_KEYSTORE_BASE64`, `SAMT_KEYSTORE_PASSWORD`, `SAMT_KEY_ALIAS`, `SAMT_KEY_PASSWORD`.

## How the code is laid out

```
app/src/main/java/com/zaidsuhail/samt/
    core/        The maths: geodesics, World Magnetic Model, sun and moon, prayer times, globe, atlas file
    sensors/     Heading from the rotation sensor, and calibration
    location/    GPS and the last saved position
    atlas/       Opens the offline atlas
    alerts/      Prayer alerts and their notifications
    data/        Settings, rooms, mosques and the crash report
    ui/          Screens, the astrolabe dial, the calligraphy and the theme
tools/
    build_atlas.py      The offline atlas from GeoNames, and the mosque list for the app
    fetch_mosques.py    The mosque list from Wikidata
    art/                Calligraphy outlines and the app icon
    brand/              The pictures in this README
```

## Tests

The unit tests check the maths against outside references:

- GeographicLib for the geodesics
- all 12 official NOAA test values for the World Magnetic Model 2025
- astropy for the sun and the moon
- Google's Open Location Code for Plus Codes
- a numerical march along the ellipsoid for the rhumb line
- adhan-js on 320 prayer time cases (8 places, 4 dates, 10 methods), where sunrise and Maghrib agree within 3 seconds

## Credits

- GeographicLib by Charles Karney, MIT licence
- World Magnetic Model 2025 by NOAA and the British Geological Survey, public domain
- Place names from [GeoNames](https://www.geonames.org), CC BY 4.0
- Mosques from [OpenStreetMap](https://www.openstreetmap.org/copyright) (© OpenStreetMap contributors, ODbL) and [Wikidata](https://www.wikidata.org), CC0
- Sky colours from a physical model after Bruneton's precomputed atmospheric scattering (sunlight spectrum ASTM G-173, ozone cross-sections from the University of Bremen) and Hillaire's multiple scattering
- adhan-js, MIT licence, used only as a reference in the tests
- Fonts: Reem Kufi, Amiri, Cormorant Garamond and EB Garamond, SIL Open Font Licence

<p align="center"><br>© 2026 Muhammad Zaid Suhail</p>

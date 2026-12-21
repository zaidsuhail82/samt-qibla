package com.zaidsuhail.samt.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.alerts.PrayerAlarms
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.NightRule
import com.zaidsuhail.samt.core.PrayerDay
import com.zaidsuhail.samt.core.PrayerMethod
import com.zaidsuhail.samt.core.PrayerTimes
import com.zaidsuhail.samt.core.Shafaq
import com.zaidsuhail.samt.core.SunCalc
import com.zaidsuhail.samt.core.SunPosition
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.InfoRow
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

private class MathsNow(
    val sun: SunPosition,
    val day: PrayerDay,
    val agreed: PrayerDay,
    val method: PrayerMethod,
    val relative: PrayerTimes.Relative?,
    val equalAngles: PrayerTimes.Relative?,
    val date: LocalDate,
    val zone: ZoneId,
    val lat: Double,
    val lon: Double,
)

private val HMS: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.UK)

/** Every formula behind the times and the sky, with today's numbers for this place. */
@Composable
fun MathsScreen(vm: SamtViewModel, onBack: () -> Unit) {
    val place by vm.place.collectAsState()
    val s by vm.prayer.collectAsState()
    val mosque = s.mosque
    val ready = mosque != null || place.ready
    val lat = mosque?.lat ?: place.lat
    val lon = mosque?.lon ?: place.lon
    val zone = mosque?.let { PrayerAlarms.zoneOf(it.tz) } ?: place.zone
    var live by remember { mutableStateOf<MathsNow?>(null) }
    LaunchedEffect(ready, lat, lon, zone, s.method, s.rule) {
        if (!ready) return@LaunchedEffect
        val now = System.currentTimeMillis()
        // The agreed times are built from the methods, so the formulas below show the Muslim World League's.
        val method = s.method?.takeUnless { it.combined } ?: PrayerMethod.MWL
        val rule = s.rule ?: NightRule.recommended(lat)
        live = withContext(Dispatchers.Default) {
            val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            MathsNow(
                SunCalc.position(now, lat, lon),
                PrayerTimes.day(lat, lon, date, zone, method, rule),
                PrayerTimes.day(lat, lon, date, zone, PrayerMethod.AGREED, rule),
                method,
                PrayerTimes.relative(lat, lon, date, zone, method),
                PrayerTimes.relative(lat, lon, date, zone, PrayerMethod.KARACHI),
                date, zone, lat, lon,
            )
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(ArtData.titlePrayer, "الحساب", "THE MATHS · FOR THE CURIOUS", left = { FrameIconButton("back", "Back", onBack) })
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val l = live
            Para("Nothing here is looked up in a table. Every time is worked out on the phone from the sun's position for this exact spot and second. The numbers in gold are today's, for ${if (ready) "${Angles.latDec(lat, 3)}, ${Angles.lonDec(lon, 3)}" else "your place"}.")

            Block("1 · Where the sun is") {
                Para("Time is counted in Julian centuries T since noon on 1 January 2000, on the steady clock of the planets (Terrestrial Time, 69 seconds ahead of our clocks because the Earth's spin is slowing).")
                Formula("L₀ = 280.46646° + 36000.76983° T")
                Formula("M = 357.52911° + 35999.05029° T")
                Para("L₀ is where the sun would be on an evenly circular orbit, M how far round its real, slightly oval orbit the Earth has gone. The oval adds the equation of the centre:")
                Formula("C = 1.914602° sin M + 0.019993° sin 2M + 0.000289° sin 3M")
                Formula("λ = L₀ + C − 0.00569° − 0.00478° sin Ω")
                Para("The 0.00569° is the aberration of light, 20.5 arcseconds: the Earth runs at 30 km/s while the light arrives, the way rain seems to slant when you walk. The other term is nutation, the wobble of the Earth's axis, with Ω the Moon's node. The sun you see left it 8 minutes 19 seconds ago.")
                Formula("sin δ = sin ε · sin λ")
                Para("δ is the sun's declination, ε the tilt of the Earth's axis, 23.44°. The equation of time E is how far the sun runs ahead of or behind the clock.")
                if (l != null) {
                    Live("Declination now", "${Angles.fmt(l.sun.declination, 4)}°")
                    Live("Equation of time now", "${if (l.sun.equationOfTime >= 0) "+" else "−"}${Angles.fmt(abs(l.sun.equationOfTime), 2)} min")
                    Live("Sun's altitude now", "${Angles.fmt(l.sun.altitude, 3)}°")
                    Live("Sun's azimuth now", "${Angles.fmt(l.sun.azimuth, 3)}°", last = true)
                }
            }

            Block("2 · When the sun reaches an angle") {
                Formula("sin h = sin φ sin δ + cos φ cos δ cos H")
                Para("For latitude φ, the sun's altitude h and its hour angle H (15° an hour from noon) are tied by this one line of spherical trigonometry. Turned round, it gives the moment the sun reaches any altitude:")
                Formula("cos H₀ = (sin h − sin φ sin δ) / (cos φ cos δ)")
                Para("δ and E move a little during the day, so the app takes them at its first guess, solves, and repeats. Three or four rounds land within a tenth of a second. Where the sun only just reaches the angle, it halves the interval instead.")
                Para("Sunrise and sunset use h = −0.833°: the air lifts the sun by 34 arcminutes at the horizon, and its upper edge is 16 arcminutes above its centre.")
                Para("Zawal lasts while the sun's disc crosses the meridian, which takes 2·arcsin(sin 16′ / cos δ) ÷ 15° hours. Dhuhr starts when the whole disc is past.")
                if (l != null) {
                    l.day.sunrise?.let { Live("Sunrise today", hms(it, l.zone)) }
                    Live("Zawal today", "${hms(l.day.zawalStart, l.zone)} to ${hms(l.day.dhuhr, l.zone)}")
                    l.day.sunset?.let { Live("Sunset today", hms(it, l.zone)) }
                    val cross = Angles.deg(asin(sin(Angles.rad(0.2666)) / cos(Angles.rad(l.sun.declination)))) / 15.0 * 3600 * 2
                    Live("The disc takes", "${Angles.fmt(cross, 1)} s to cross", last = true)
                }
            }

            Block("3 · Asr from the shadow") {
                Formula("cot h = k + cot h₀")
                Para("Asr starts when a stick's shadow is k times its length (1 for most schools, 2 for the Hanafi) plus its shadow at noon, cot h₀. Shadows are cast by the sun you see, which the air lifts by a few arcminutes, so the app takes both shadows from the seen sun and then finds the true altitude it needs. Leaving the bending out, as most apps do, starts Asr 10 to 50 seconds early.")
                if (l != null) {
                    l.day.asrStandard?.let { Live("Asr today (k = 1)", hms(it, l.zone)) }
                    l.day.asrHanafi?.let { Live("Asr today (k = 2)", hms(it, l.zone), last = true) }
                }
            }

            Block("4 · Fajr and Isha") {
                Para("By a fixed angle: the same formula as sunrise, with h = −18°, −17°, −15° and so on, set by each method.")
                Para("The Moonsighting Committee instead uses minutes from sunrise and sunset that follow the seasons. Four values, each 75 minutes plus a share of the latitude, are joined by straight lines over the days since the winter solstice: a at the solstice, b at 91 days, c at 137, d at 183 (the summer solstice), then back through c and b.")
                Formula("Fajr: a = 75 + 28.65|φ|/55, b = 75 + 19.44|φ|/55, c = 75 + 32.74|φ|/55, d = 75 + 48.10|φ|/55")
                Formula("Isha, general: a = 75 + 25.60|φ|/55, b = 75 + 2.05|φ|/55, c = 75 − 9.21|φ|/55, d = 75 + 6.14|φ|/55")
                Formula("Isha, red glow: a = 62 + 17.40|φ|/55, b = 62 − 7.16|φ|/55, c = 62 + 5.12|φ|/55, d = 62 + 19.44|φ|/55")
                Formula("Isha, white glow: a = 75 + 25.60|φ|/55, b = 75 + 7.16|φ|/55, c = 75 + 36.84|φ|/55, d = 75 + 81.84|φ|/55")
                if (l != null) {
                    Live("Fajr, minutes before sunrise today", Angles.fmt(PrayerTimes.seasonalMorningMinutes(l.lat, l.date), 1))
                    Live("Isha general, minutes after sunset", Angles.fmt(PrayerTimes.seasonalEveningMinutes(l.lat, l.date, Shafaq.GENERAL), 1))
                    Live("Isha red glow", Angles.fmt(PrayerTimes.seasonalEveningMinutes(l.lat, l.date, Shafaq.RED), 1))
                    Live("Isha white glow", Angles.fmt(PrayerTimes.seasonalEveningMinutes(l.lat, l.date, Shafaq.WHITE), 1), last = true)
                }
            }

            Block("5 · Summer nights: this place's own share") {
                Para("Past about 48.6° the summer sun never gets 18° below the horizon, so the sign never comes. The Muslim World League Fiqh Council and the International Astronomical Center agreed in 2009 on the local relative estimation:")
                Formula("r = (Isha − sunset) / (sunrise − sunset)")
                Para("On every night of the year the sign is there and steady (its time moves less than 10 minutes from the night before and after), take Isha's share r of the night. Average them over the year into one number R for this place. Fajr the same way, counted back from sunrise.")
                Formula("Isha = sunset + R · night,   Fajr = sunrise − R · night")
                Para("That is used only on nights the sign is missing or jumping. Whenever it is there, the real time is used, however late. Between the two, Isha moves 5 minutes earlier a day (Fajr 5 minutes later) until it is within 5 minutes of the estimate, so the times never jump.")
                Para("At the same angle, Fajr's average share equals Isha's: over a year, the morning sky is the evening sky in a mirror.")
                if (l != null) {
                    val rel = l.relative
                    if (rel == null) {
                        Para(if (l.method.seasonal) "Your method, the Moonsighting Committee, covers the summer with its seasonal minutes, so this isn't used." else "Here the sign comes every night of the year, so the real times are always used.")
                    } else {
                        rel.isha?.let { Live("Isha share here, ${Angles.fmt(l.method.ishaAngle, 1)}°", share(it.share, it.daysCounted)) }
                        rel.fajr?.let { Live("Fajr share here, ${Angles.fmt(l.method.fajrAngle, 1)}°", share(it.share, it.daysCounted)) }
                        l.equalAngles?.let { e ->
                            Live("Both at 18°: Isha / Fajr", "${pct(e.isha?.share)} / ${pct(e.fajr?.share)}", last = true)
                        }
                    }
                }
            }

            Block("6 · The night") {
                Formula("middle = sunset + ½ (Fajr − sunset)")
                Formula("Tahajjud = sunset + ⅔ (Fajr − sunset)")
                Formula("Dawud's prayer: ½ to ⅚ of the night")
                Para("The night of the shariah runs from sunset to Fajr. Its middle ends Isha's chosen time (Muslim 612). The last third is the time of the descent (Bukhari 1145, Muslim 758). Counting to sunrise instead puts the middle later; the app shows both.")
                if (l != null && l.day.midnight != null) {
                    Live("Middle tonight", hms(l.day.midnight!!, l.zone))
                    l.day.midnightToSunrise?.let { Live("Middle, to sunrise", hms(it, l.zone)) }
                    l.day.lastThird?.let { Live("Last third begins", hms(it, l.zone), last = true) }
                }
            }

            Block("7 · Every method agrees") {
                Para("Each of the twelve methods m gives its own Fajr and Isha. The times all of them agree on are:")
                Formula("Fajr = max Fajrₘ,   Isha = max Ishaₘ")
                Formula("stop eating = min Fajrₘ,   middle = min middleₘ")
                Formula("last third from max (sunset + ⅔ nightₘ) to min Fajr'ₘ")
                Para("By the latest start every method says the prayer has begun. By the earliest end none says it has finished. Fajr' is the next morning's Fajr, where the night ends.")
                if (l != null) {
                    l.agreed.fajr?.let { Live("Fajr, from ${l.agreed.agreedFajr?.title ?: "—"}", hms(it, l.zone)) }
                    l.agreed.fastFrom?.let { Live("Stop eating, the earliest Fajr", hms(it, l.zone)) }
                    l.agreed.isha?.let { Live("Isha, from ${l.agreed.agreedIsha?.title ?: "—"}", hms(it, l.zone)) }
                    l.agreed.midnight?.let { Live("Earliest middle of the night", hms(it, l.zone), last = true) }
                }
            }

            Block("8 · The colour of the sky") {
                Para("The Prayer tab is painted the colour of the clear sky over you, worked out from the physics of sunlight in air, not drawn by hand.")
                Formula("β(λ) = 1.24 × 10⁻⁶ · λ⁻⁴ per metre   (λ in micrometres)")
                Para("Air scatters short waves far more than long ones: blue at 440 nm about 5.7 times more than red at 680 nm. Einstein worked this out in 1910 from the tiny, random crowding of air molecules, and it is why the day sky is blue.")
                Para("The deep blue after sunset is mostly ozone: high in the air it soaks up orange light (the Chappuis band), so the twilight sky stays blue when scattering alone would turn it grey.")
                Para("The model follows sunlight from 360 to 830 nm through an atmosphere 120 km deep around a round Earth: air thinning every 8 km, haze (optical depth 0.1) every 1.2 km, 300 Dobson units of ozone between 10 and 40 km, the Earth's shadow, and light scattered many times (summed as L₂ / (1 − f), after Hillaire). The result is shown on a log scale of brightness, from the night sky at 0.0002 cd/m² to the bright day horizon.")
                Para("City lights and cloud aren't in it: it is the sky as it would look on a clear night far from lights.")
                if (l != null) Live("Sun now", "${Angles.fmt(l.sun.altitude, 2)}°", last = true)
            }

            Block("9 · The Qibla") {
                Para("The shortest path over the real shape of the Earth, an ellipsoid 21 km flatter at the poles (WGS-84: a = 6 378 137 m, f = 1/298.257223563), by Karney's geodesic algorithm, exact to 15 nanometres. True north comes from the World Magnetic Model 2025, a sum of spherical harmonics up to degree 12.")
                Formula("x = cos φ sin(λ − λ₀),   y = cos φ₀ sin φ − sin φ₀ cos φ cos(λ − λ₀)")
                Para("The Earth tab draws the globe in this orthographic projection, the Earth as seen from far away.")
            }
            Text("", modifier = Modifier.padding(bottom = 18.dp))
        }
    }
}

private fun hms(t: Long, zone: ZoneId) = Instant.ofEpochMilli(t).atZone(zone).format(HMS)
private fun pct(x: Double?) = x?.let { "%.2f%%".format(Locale.UK, it * 100) } ?: "—"
private fun share(x: Double?, n: Int) = "${pct(x)} of the night, $n nights"

@Composable
private fun Block(title: String, content: @Composable ColumnScope.() -> Unit) {
    SmallCaps(title, Modifier.padding(top = 10.dp, bottom = 2.dp))
    Jadwal(Modifier.fillMaxWidth(), content = content)
}

@Composable
private fun Para(text: String) {
    Text(text, style = Type.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
}

@Composable
private fun Formula(text: String) {
    Text(
        text,
        style = Type.body.copy(fontFamily = Fonts.Body, fontStyle = FontStyle.Italic, fontSize = 15.sp, color = Palette.GoldPale),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
    )
}

@Composable
private fun Live(label: String, value: String, last: Boolean = false) {
    InfoRow(label, value, last = last, valueStyle = Type.body.copy(color = Palette.Gold))
}

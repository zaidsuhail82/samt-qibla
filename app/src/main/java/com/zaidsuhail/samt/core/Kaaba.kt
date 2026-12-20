package com.zaidsuhail.samt.core

/**
 * The point used for every calculation in the app.
 *
 * The centre of the rectangle that takes in the Kaaba and the Hatim, set by the developer as a dropped pin on
 * Google Maps: 21.4224991, 39.8261945 (Plus Code 7GHXCRCG+XFW). From the UK, moving this point by 10 m changes
 * the Qibla by about 0.0001°.
 */
object Kaaba {
    const val LAT = 21.4224991
    const val LON = 39.8261945
    const val PLUS_CODE = "7GHXCRCG+XFW"

    /** Makkah keeps Arabia Standard Time all year. */
    const val UTC_OFFSET_HOURS = 3
}

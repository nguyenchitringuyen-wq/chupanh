package com.congtrinh.photo

import kotlin.math.*

data class Vn2000Coord(val x: Double, val y: Double, val ktt: String, val mui: Int)

object Vn2000Converter {
    // Tham số elipsoid WGS84
    private const val a = 6378137.0
    private const val f = 1.0 / 298.257223563
    private val e2 = 2 * f - f * f

    /**
     * Chuyển đổi gần đúng WGS84 (Lat/Lon) sang VN-2000 (X, Y)
     * phục vụ đóng dấu ảnh hiện trường (sai số vài mét theo GPS điện thoại).
     */
    fun wgs84ToVn2000(latDeg: Double, lonDeg: Double, kttDeg: Double, mui: Int = 3): Vn2000Coord {
        val k0 = if (mui == 3) 0.9999 else 0.9996
        val lat = Math.toRadians(latDeg)
        val lon = Math.toRadians(lonDeg)
        val lon0 = Math.toRadians(kttDeg)

        val ePrime2 = e2 / (1.0 - e2)
        val n = a / sqrt(1.0 - e2 * sin(lat).pow(2))
        val t = tan(lat).pow(2)
        val c = ePrime2 * cos(lat).pow(2)
        val A = cos(lat) * (lon - lon0)

        val M = a * (
            (1 - e2 / 4 - 3 * e2.pow(2) / 64 - 5 * e2.pow(3) / 256) * lat
                - (3 * e2 / 8 + 3 * e2.pow(2) / 32 + 45 * e2.pow(3) / 1024) * sin(2 * lat)
                + (15 * e2.pow(2) / 256 + 45 * e2.pow(3) / 1024) * sin(4 * lat)
                - (35 * e2.pow(3) / 3072) * sin(6 * lat)
            )

        // Easting (Y theo quy ước Việt Nam) & Northing (X theo quy ước Việt Nam)
        val easting = k0 * n * (
            A + (1 - t + c) * A.pow(3) / 6
                + (5 - 18 * t + t.pow(2) + 72 * c - 58 * ePrime2) * A.pow(5) / 120
            ) + 500000.0

        val northing = k0 * (
            M + n * tan(lat) * (
                A.pow(2) / 2
                    + (5 - t + 9 * c + 4 * c.pow(2)) * A.pow(4) / 24
                    + (61 - 58 * t + t.pow(2) + 600 * c - 330 * ePrime2) * A.pow(6) / 720
                )
            )

        // Dịch chuyển gần đúng WGS84 -> VN-2000 khu vực Việt Nam
        val xVn = northing + 115.0
        val yVn = easting - 191.0

        val deg = kttDeg.toInt()
        val min = ((kttDeg - deg) * 60).roundToInt()
        val kttLabel = "${deg}°${min.toString().padStart(2, '0')}'"
        return Vn2000Coord(xVn, yVn, kttLabel, mui)
    }
}

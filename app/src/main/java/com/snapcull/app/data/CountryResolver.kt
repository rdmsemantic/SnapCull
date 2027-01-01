package com.snapcull.app.data

import android.content.Context
import org.json.JSONArray
import java.io.FileNotFoundException

/**
 * Resuelve coordenadas (lat, lon) a país de forma 100 % local usando los
 * polígonos de Natural Earth (dominio público) empaquetados en assets/countries.json.
 */
class CountryResolver(context: Context) {

    private val appContext = context.applicationContext

    private class Poly(val outer: DoubleArray, val holes: List<DoubleArray>)

    private class Country(
        val code: String,
        val name: String,
        val minLon: Double,
        val minLat: Double,
        val maxLon: Double,
        val maxLat: Double,
        val polys: List<Poly>,
    )

    @Volatile
    private var countries: List<Country>? = null

    /** Devuelve (código ISO, nombre en español) del país que contiene el punto, o null. */
    fun countryFor(lat: Double, lon: Double): Pair<String, String>? {
        if (lat.isNaN() || lon.isNaN() || lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return null
        val list = countries ?: synchronized(this) { countries ?: load().also { countries = it } }
        for (c in list) {
            if (lat < c.minLat || lat > c.maxLat || lon < c.minLon || lon > c.maxLon) continue
            for (p in c.polys) {
                if (!ringContains(p.outer, lon, lat)) continue
                var inHole = false
                for (h in p.holes) {
                    if (ringContains(h, lon, lat)) { inHole = true; break }
                }
                if (!inHole) return c.code to c.name
            }
        }
        return null
    }

    private fun load(): List<Country> {
        val text = try {
            appContext.assets.open("countries.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: FileNotFoundException) {
            return emptyList()
        }
        val arr = JSONArray(text)
        val out = ArrayList<Country>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val code = o.getString("c")
            val name = o.getString("n")
            val b = o.getJSONArray("b")
            val minLon = b.getDouble(0)
            val minLat = b.getDouble(1)
            val maxLon = b.getDouble(2)
            val maxLat = b.getDouble(3)
            val polysArr = o.getJSONArray("p")
            val polys = ArrayList<Poly>(polysArr.length())
            for (pi in 0 until polysArr.length()) {
                val ringsArr = polysArr.getJSONArray(pi)
                val rings = ArrayList<DoubleArray>(ringsArr.length())
                for (ri in 0 until ringsArr.length()) {
                    val ringArr = ringsArr.getJSONArray(ri)
                    val flat = DoubleArray(ringArr.length() * 2)
                    for (k in 0 until ringArr.length()) {
                        val pt = ringArr.getJSONArray(k)
                        flat[k * 2] = pt.getDouble(0)
                        flat[k * 2 + 1] = pt.getDouble(1)
                    }
                    rings.add(flat)
                }
                if (rings.isNotEmpty()) polys.add(Poly(rings[0], rings.drop(1)))
            }
            if (polys.isNotEmpty()) out.add(Country(code, name, minLon, minLat, maxLon, maxLat, polys))
        }
        return out
    }

    /** Ray casting sobre un anillo aplanado [lon0, lat0, lon1, lat1, ...]. */
    private fun ringContains(ring: DoubleArray, lon: Double, lat: Double): Boolean {
        val n = ring.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = ring[i * 2]
            val yi = ring[i * 2 + 1]
            val xj = ring[j * 2]
            val yj = ring[j * 2 + 1]
            val intersects = ((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / (yj - yi) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }
}

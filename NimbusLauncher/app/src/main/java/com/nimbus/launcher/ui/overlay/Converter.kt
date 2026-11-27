package com.nimbus.launcher.ui.overlay

import android.content.Context
import com.nimbus.launcher.util.Exec
import java.util.Locale

/**
 * Unit and currency converter for Search (like Kvaesitso): "5 km to miles", "70 kg", "30 c in f",
 * "2 gb in mb", "100 usd to inr", "₹500 in usd". Units work offline; currency rates are fetched
 * from open.er-api.com at most twice a day (nothing about you is sent) and cached.
 */
object Converter {
    class Result(val value: String, val detail: String)

    private class U(val dim: String, val factor: Double)

    private val units: Map<String, U> = buildMap {
        fun put(dim: String, f: Double, vararg names: String) { val u = U(dim, f); for (n in names) this[n] = u }
        put("len", 0.001, "mm", "millimeter", "millimeters", "millimetre", "millimetres")
        put("len", 0.01, "cm", "centimeter", "centimeters", "centimetre", "centimetres")
        put("len", 1.0, "m", "meter", "meters", "metre", "metres")
        put("len", 1000.0, "km", "kilometer", "kilometers", "kilometre", "kilometres", "kms")
        put("len", 0.0254, "in", "inch", "inches")
        put("len", 0.3048, "ft", "foot", "feet")
        put("len", 0.9144, "yd", "yard", "yards")
        put("len", 1609.344, "mi", "mile", "miles")
        put("mass", 0.001, "mg", "milligram", "milligrams")
        put("mass", 1.0, "g", "gram", "grams", "gm")
        put("mass", 1000.0, "kg", "kilo", "kilos", "kilogram", "kilograms", "kgs")
        put("mass", 1_000_000.0, "t", "ton", "tons", "tonne", "tonnes")
        put("mass", 453.59237, "lb", "lbs", "pound", "pounds")
        put("mass", 28.349523125, "oz", "ounce", "ounces")
        put("vol", 0.001, "ml", "milliliter", "milliliters", "millilitre")
        put("vol", 1.0, "l", "liter", "liters", "litre", "litres", "ltr")
        put("vol", 3.785411784, "gal", "gallon", "gallons")
        put("vol", 0.24, "cup", "cups")
        put("vol", 0.0147868, "tbsp", "tablespoon", "tablespoons")
        put("vol", 0.00492892, "tsp", "teaspoon", "teaspoons")
        put("speed", 1.0, "km/h", "kmh", "kmph", "kph")
        put("speed", 1.609344, "mph")
        put("speed", 3.6, "m/s", "mps")
        put("speed", 1.852, "knot", "knots", "kn")
        put("data", 1.0, "b", "byte", "bytes")
        put("data", 1024.0, "kb", "kilobyte", "kilobytes")
        put("data", 1024.0 * 1024, "mb", "megabyte", "megabytes")
        put("data", 1024.0 * 1024 * 1024, "gb", "gigabyte", "gigabytes")
        put("data", 1024.0 * 1024 * 1024 * 1024, "tb", "terabyte", "terabytes")
        put("time", 1.0, "s", "sec", "secs", "second", "seconds")
        put("time", 60.0, "min", "mins", "minute", "minutes")
        put("time", 3600.0, "h", "hr", "hrs", "hour", "hours")
        put("time", 86400.0, "day", "days")
        put("time", 604800.0, "week", "weeks")
        put("area", 1.0, "sqm", "m2", "sq m")
        put("area", 0.092903, "sqft", "ft2", "sq ft")
        put("area", 4046.8564224, "acre", "acres")
        put("area", 10000.0, "ha", "hectare", "hectares")
        put("temp", 0.0, "c", "°c", "celsius", "degc")
        put("temp", 0.0, "f", "°f", "fahrenheit", "degf")
        put("temp", 0.0, "k", "kelvin")
    }

    private val defaults = mapOf(
        "km" to "mi", "mi" to "km", "m" to "ft", "ft" to "m", "cm" to "in", "in" to "cm", "kg" to "lb", "lb" to "kg", "g" to "oz", "oz" to "g",
        "l" to "gal", "gal" to "l", "ml" to "cup", "km/h" to "mph", "mph" to "km/h", "gb" to "mb", "mb" to "gb", "c" to "f", "f" to "c", "k" to "c",
        "h" to "min", "min" to "s", "day" to "h", "week" to "day", "acre" to "sqft", "sqft" to "sqm", "sqm" to "sqft", "ha" to "acre"
    )

    private val canon = mapOf("kilometer" to "km", "mile" to "mi")

    private val currencies = mapOf(
        "usd" to "USD", "$" to "USD", "dollar" to "USD", "dollars" to "USD", "inr" to "INR", "₹" to "INR", "rs" to "INR", "rupee" to "INR", "rupees" to "INR",
        "eur" to "EUR", "€" to "EUR", "euro" to "EUR", "euros" to "EUR", "gbp" to "GBP", "£" to "GBP", "pound sterling" to "GBP", "aed" to "AED", "dirham" to "AED",
        "jpy" to "JPY", "yen" to "JPY", "sgd" to "SGD", "aud" to "AUD", "cad" to "CAD", "cny" to "CNY", "yuan" to "CNY", "sar" to "SAR", "riyal" to "SAR",
        "qar" to "QAR", "kwd" to "KWD", "myr" to "MYR", "thb" to "THB", "chf" to "CHF", "npr" to "NPR", "lkr" to "LKR", "bdt" to "BDT", "krw" to "KRW"
    )

    private val PATTERN = Regex("^\\s*([₹$€£]?)\\s*(-?[0-9][0-9,]*(?:\\.[0-9]+)?)\\s*([a-z°/²₹$€£ ]*?)\\s*(?:(?:to|in|into|=|->)\\s*([a-z°/²₹$€£ ]+))?\\s*$", RegexOption.IGNORE_CASE)

    private fun fmt(v: Double): String {
        val a = kotlin.math.abs(v)
        val s = when {
            a == 0.0 -> "0"
            a >= 1e6 || a < 1e-4 -> String.format(Locale.US, "%.4g", v)
            a >= 100 -> String.format(Locale.US, "%,.2f", v)
            else -> String.format(Locale.US, "%,.4f", v)
        }
        return if (s.contains('.') && !s.contains('e')) s.trimEnd('0').trimEnd('.') else s
    }

    private fun temp(v: Double, from: String, to: String): Double {
        val c = when (from) { "f" -> (v - 32) * 5 / 9; "k" -> v - 273.15; else -> v }
        return when (to) { "f" -> c * 9 / 5 + 32; "k" -> c + 273.15; else -> c }
    }

    private fun short(u: String): String {
        val f = units[u] ?: return u
        return units.entries.firstOrNull { it.value === f }?.key ?: u
    }

    /**
     * Returns a result, or null when the text isn't a conversion. [onRates] runs (on the main thread)
     * when fresh currency rates arrive, so Search can show the answer.
     */
    fun convert(ctx: Context, query: String, onRates: () -> Unit): Result? {
        val m = PATTERN.matchEntire(query.trim().lowercase()) ?: return null
        val symbol = m.groupValues[1]
        val n = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
        val fromRaw = (if (symbol.isNotEmpty()) symbol else m.groupValues[3]).trim()
        val toRaw = m.groupValues[4].trim()
        if (fromRaw.isEmpty()) return null

        // Currency
        val fc = currencies[fromRaw]
        if (fc != null) {
            val tc = if (toRaw.isEmpty()) (if (fc == "INR") "USD" else "INR") else currencies[toRaw] ?: return null
            val rates = rates(ctx, onRates) ?: return Result(if (failed) "Couldn't get exchange rates" else "Getting exchange rates…", if (failed) "Check your internet and search again" else "$fc → $tc")
            val rf = rates[fc] ?: return null
            val rt = rates[tc] ?: return null
            val v = n / rf * rt
            return Result("${fmt(v)} $tc", "${fmt(n)} $fc · tap to copy")
        }

        // Units
        val fu = units[fromRaw] ?: units[fromRaw.removePrefix("°")] ?: return null
        val fromKey = canon[fromRaw] ?: short(fromRaw.removePrefix("°"))
        val toKey = if (toRaw.isEmpty()) defaults[fromKey] ?: return null else short(toRaw.removePrefix("°"))
        val tu = units[toKey] ?: return null
        if (fu.dim != tu.dim) return null
        val v = if (fu.dim == "temp") temp(n, fromKey, toKey) else n * fu.factor / tu.factor
        val unitLabel = if (fu.dim == "temp") "°" + toKey.uppercase() else toKey
        return Result("${fmt(v)} $unitLabel", "${fmt(n)} ${if (fu.dim == "temp") "°" + fromKey.uppercase() else fromKey} · tap to copy")
    }

    // ---------------------------------------------------------------- currency rates (cached 12 h)

    @Volatile private var memRates: Map<String, Double>? = null
    @Volatile private var memAt = 0L
    @Volatile private var fetching = false
    @Volatile private var failed = false
    @Volatile private var lastTry = 0L

    private fun download(url: String): String {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "NimbusLauncher/1.8 (Android)")
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode !in 200..299) throw java.io.IOException("HTTP " + c.responseCode)
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** USD-based rates from open.er-api.com, or from frankfurter.app (ECB) if that fails. */
    private fun fetchRates(): org.json.JSONObject {
        val errors = ArrayList<String>()
        try { return org.json.JSONObject(download("https://open.er-api.com/v6/latest/USD")).getJSONObject("rates") } catch (e: Exception) { errors += "er-api: $e" }
        try {
            val r = org.json.JSONObject(download("https://api.frankfurter.app/latest?from=USD")).getJSONObject("rates")
            r.put("USD", 1.0)
            return r
        } catch (e: Exception) { errors += "frankfurter: $e" }
        throw java.io.IOException(errors.joinToString("; "))
    }

    private fun rates(ctx: Context, onRates: () -> Unit): Map<String, Double>? {
        val sp = ctx.getSharedPreferences("nimbus_prefs", Context.MODE_PRIVATE)
        if (memRates == null) {
            val raw = sp.getString("fx_rates", null)
            if (raw != null) try {
                val o = org.json.JSONObject(raw)
                val r = o.getJSONObject("rates")
                memRates = r.keys().asSequence().associateWith { r.getDouble(it) }
                memAt = o.optLong("at", 0L)
            } catch (_: Exception) {}
        }
        val stale = System.currentTimeMillis() - memAt > 12 * 3600_000L
        if ((memRates == null || stale) && !fetching && System.currentTimeMillis() - lastTry > 60_000L) {
            fetching = true
            lastTry = System.currentTimeMillis()
            Thread({
                try {
                    val r = fetchRates()
                    val map = r.keys().asSequence().associateWith { r.getDouble(it) }
                    val now = System.currentTimeMillis()
                    sp.edit().putString("fx_rates", org.json.JSONObject().put("at", now).put("rates", r).toString()).apply()
                    memRates = map; memAt = now
                } catch (e: Throwable) {
                    failed = memRates == null
                    android.util.Log.w("NimbusConverter", "Exchange rates failed", e)
                } finally {
                    fetching = false
                    Exec.main.post { onRates() }
                }
            }, "nimbus-fx").start()
        }
        return memRates
    }
}

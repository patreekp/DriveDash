package com.patreek.drivedash.obd.pid

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Carica assets/obd_pids.json in modo LAZY: il parsing avviene solo alla prima apertura della
 * pagina OBD, mai al cold start del launcher. Usa org.json (incluso in Android, costo zero di
 * dipendenza) dato che il file è piccolo — niente Gson/Moshi solo per questo.
 */
class PidRegistry(private val context: Context) {

    private var cached: List<PidDefinition>? = null

    suspend fun getAll(): List<PidDefinition> {
        cached?.let { return it }
        return withContext(Dispatchers.IO) {
            cached ?: load().also { cached = it }
        }
    }

    private fun load(): List<PidDefinition> {
        val json = context.assets.open("obd_pids.json").bufferedReader().use { it.readText() }
        val array = org.json.JSONArray(json)
        return (0 until array.length()).map { i -> parseEntry(array.getJSONObject(i)) }
    }

    private fun parseEntry(obj: JSONObject): PidDefinition {
        val formulaObj = obj.getJSONObject("formula")
        val formula: PidFormula = when (formulaObj.getString("type")) {
            "computed" -> PidFormula.Computed(
                computedId = formulaObj.getString("computedId"),
                inputs = formulaObj.getJSONArray("inputs").let { arr ->
                    (0 until arr.length()).map { arr.getString(it) }
                }
            )
            else -> PidFormula.Linear(
                bytes = formulaObj.getInt("bytes"),
                scale = formulaObj.getDouble("scale").toFloat(),
                offset = formulaObj.getDouble("offset").toFloat()
            )
        }
        return PidDefinition(
            id = obj.getString("id"),
            name = obj.getString("name"),
            mode = obj.optNullableString("mode"),
            pidHex = obj.optNullableString("pidHex"),
            responseByteCount = obj.optInt("responseByteCount", 1),
            formula = formula,
            unit = obj.optString("unit", ""),
            min = obj.optDouble("min", 0.0).toFloat(),
            max = obj.optDouble("max", 100.0).toFloat(),
            category = obj.optString("category", "general")
        )
    }

    /** obj.optString(key, null) genera un warning di nullabilità su alcune versioni di org.json. */
    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else getString(key)
}

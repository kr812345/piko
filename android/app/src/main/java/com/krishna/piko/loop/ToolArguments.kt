package com.krishna.piko.loop

import com.krishna.piko.hands.PhoneNumbers
import org.json.JSONException
import org.json.JSONObject

object ToolArguments {
    private val PHONE_KEYS = listOf("who", "number", "phone")

    fun parse(value: Any?): JSONObject {
        when (value) {
            is JSONObject -> return normalizePhoneFields(JSONObject(value.toString()))
            is String -> {
                if (value.isBlank()) return JSONObject()
                return normalizePhoneFields(parseString(value.trim()))
            }
            else -> return JSONObject()
        }
    }

    private fun parseString(raw: String): JSONObject {
        return try {
            JSONObject(raw)
        } catch (_: JSONException) {
            parseLoose(raw)
        }
    }

    /**
     * Recover arguments when the model emits almost-JSON, e.g.
     * `{"who": +91 98765 43210}` (unquoted phone with spaces).
     */
    internal fun parseLoose(raw: String): JSONObject {
        val obj = JSONObject()
        for (key in PHONE_KEYS) {
            extractField(raw, key)?.let { obj.put(key, it) }
        }
        Regex(""""body"\s*:\s*"((?:\\.|[^"\\])*)"""", RegexOption.DOT_MATCHES_ALL)
            .find(raw)
            ?.groupValues
            ?.get(1)
            ?.let { obj.put("body", it.replace("\\\"", "\"").replace("\\n", "\n")) }
        if (obj.length() == 0) {
            Regex(""""body"\s*:\s*([^,}\n]+)""")
                .find(raw)
                ?.groupValues
                ?.get(1)
                ?.trim()
                ?.trim('"')
                ?.let { if (it.isNotEmpty()) obj.put("body", it) }
        }
        return obj
    }

    private fun extractField(raw: String, key: String): String? {
        val quoted = Regex(""""$key"\s*:\s*"([^"]*)"""", RegexOption.IGNORE_CASE).find(raw)
        if (quoted != null) return quoted.groupValues[1].trim()
        val loose = Regex(""""$key"\s*:\s*([^,}\n]+)""", RegexOption.IGNORE_CASE).find(raw)
        return loose?.groupValues?.get(1)?.trim()?.trim('"')?.takeIf { it.isNotEmpty() }
    }

    private fun normalizePhoneFields(obj: JSONObject): JSONObject {
        for (key in PHONE_KEYS) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val raw = obj.optString(key).trim()
            if (raw.isEmpty()) continue
            if (looksLikeDialable(raw)) {
                obj.put(key, PhoneNumbers.normalizeDialable(raw))
            }
        }
        return obj
    }

    private fun looksLikeDialable(value: String): Boolean {
        val digits = value.count { it.isDigit() }
        return digits >= 7 && value.all { it.isDigit() || it in "+()-./" || it.isWhitespace() }
    }
}
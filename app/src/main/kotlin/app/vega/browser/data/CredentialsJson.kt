package app.vega.browser.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Pure JSON (de)serialization of the saved logins. A broken entry is skipped, never fatal. */
object CredentialsJson {

    fun toJson(items: List<Credential>): String {
        val arr = JSONArray()
        for (c in items) {
            arr.put(
                JSONObject()
                    .put("site", c.site)
                    .put("username", c.username)
                    .put("password", c.password)
                    .put("updatedAt", c.updatedAt)
            )
        }
        return arr.toString()
    }

    fun fromJson(json: String): List<Credential> {
        if (json.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val site = o.optString("site")
                if (site.isBlank()) return@mapNotNull null
                Credential(
                    site = site,
                    username = o.optString("username"),
                    password = o.optString("password"),
                    updatedAt = o.optLong("updatedAt", 0L)
                )
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }
}

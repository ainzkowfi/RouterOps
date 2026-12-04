package com.example.network

import android.util.Base64
import com.example.model.RouterProfile
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.json.JSONArray
import org.json.JSONObject

class RouterOsRestClient(
  private val profile: RouterProfile,
  private val useHttps: Boolean,
) {
  private val baseUrl: String
    get() {
      val scheme = if (useHttps) "https" else "http"
      return "$scheme://${profile.host.trim()}:${profile.port}/rest"
    }

  private val authHeader: String
    get() {
      val creds = "${profile.username.trim()}:${profile.password}"
      val encoded = Base64.encodeToString(creds.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
      return "Basic $encoded"
    }

  fun verifyConnection(): Boolean {
    return try {
      request("GET", "/system/identity", null)
      true
    } catch (_: Throwable) {
      false
    }
  }

  fun executeCliCommand(command: String, isRebootCommand: Boolean = false): String {
    val parts =
      command.split(';').map { it.trim() }.filter { it.isNotEmpty() }
    val outputs = mutableListOf<String>()
    for (part in parts) {
      val res = executeSingle(part, isRebootCommand)
      if (res.isNotBlank() && res != "Command completed (no output)") {
        outputs.add(res)
      }
    }
    return if (outputs.isEmpty()) "Command completed (no output)" else outputs.joinToString("\n")
  }

  private fun executeSingle(cmd: String, isRebootCommand: Boolean): String {
    val lower = cmd.lowercase()

    if (lower.startsWith("/system resource print")) {
      val json = request("GET", "/system/resource", null)
      val rows = parseJsonList(json)
      return RouterOsApiClient.formatResourceRows(rows)
    }

    if (lower.contains("""/system script get [find name="q-apply"]""") ||
      (lower.startsWith("/system script print") && lower.contains("q-apply"))
    ) {
      val json = request("GET", "/system/script?name=q-apply", null)
      val rows = parseJsonList(json)
      val comment = rows.firstOrNull()?.get("comment")
      return if (comment.isNullOrBlank()) "Not set" else comment
    }

    if (lower.startsWith("/system script run ")) {
      val scriptName = cmd.substringAfter(" run ").trim().trim('"')
      val body = JSONObject().put("number", scriptName).toString()
      request("POST", "/system/script/run", body)
      return "Script '$scriptName' executed."
    }

    if (lower.startsWith("/ip hotspot user remove")) {
      return deleteMatching("/ip/hotspot/user", "hotspot users (kept default-trial)") {
        it["name"] != "default-trial"
      }
    }

    if (lower.startsWith("/ip hotspot cookie remove")) {
      return deleteMatching("/ip/hotspot/cookie", "hotspot cookies") { true }
    }

    if (lower.startsWith("/system scheduler remove")) {
      return deleteMatching("/system/scheduler", "schedulers") { true }
    }

    if (lower.startsWith("/ip firewall connection remove")) {
      return deleteMatching("/ip/firewall/connection", "firewall connections") { true }
    }

    if (lower.startsWith("/file remove") && lower.contains("hotspot/data")) {
      val hotspotRegex = Regex("""^(flash/)?hotspot/data/.+""")
      return deleteMatching("/file", "hotspot/data files (kept site-id.txt)") { row ->
        val name = row["name"].orEmpty()
        hotspotRegex.containsMatchIn(name) && !name.endsWith("site-id.txt")
      }
    }

    if (lower.startsWith("/file print") && lower.contains("hotspot/data")) {
      val hotspotRegex = Regex("""^(flash/)?hotspot/data/.+""")
      val rows = parseJsonList(request("GET", "/file", null))
        .filter { hotspotRegex.containsMatchIn(it["name"].orEmpty()) }
      return RouterOsApiClient.formatTerseRows(rows)
    }

    if (lower.startsWith("/ppp active remove")) {
      val targetName = extractQuotedName(cmd)
      return deleteMatching("/ppp/active", "PPPoE active session") {
        targetName == null || it["name"] == targetName
      }
    }

    if (lower.startsWith("/ppp secret set")) {
      val targetName = extractQuotedName(cmd)
      val disabled =
        Regex("""disabled=(\S+)""", RegexOption.IGNORE_CASE).find(cmd)?.groupValues?.get(1)
      val rows =
        parseJsonList(
          request(
            "GET",
            if (targetName != null) "/ppp/secret?name=${java.net.URLEncoder.encode(targetName, "UTF-8")}"
            else "/ppp/secret",
            null,
          )
        )
      var updated = 0
      for (row in rows) {
        val id = row[".id"] ?: continue
        val body = JSONObject()
        if (disabled != null) {
          body.put("disabled", disabled.equals("yes", true) || disabled.equals("true", true))
        }
        request("PATCH", "/ppp/secret/$id", body.toString())
        updated++
      }
      return "Updated $updated PPPoE secret(s)."
    }

    val apiWords = RouterOsApiClient.translateCliToApiWords(cmd)
    val apiPath = apiWords.first()
    val method: String
    val endpoint: String
    var bodyJson: String? = null

    when {
      apiPath.endsWith("/print") -> {
        method = "GET"
        val base = apiPath.removeSuffix("/print")
        val queryParams =
          apiWords.drop(1).filter { it.startsWith("?") }.joinToString("&") { it.drop(1) }
        endpoint = if (queryParams.isNotBlank()) "$base?$queryParams" else base
      }
      apiPath.endsWith("/add") -> {
        method = "PUT"
        endpoint = apiPath.removeSuffix("/add")
        val obj = JSONObject()
        apiWords.drop(1).filter { it.startsWith("=") }.forEach {
          val b = it.drop(1)
          val eq = b.indexOf('=')
          if (eq > 0) obj.put(b.substring(0, eq), b.substring(eq + 1))
        }
        bodyJson = obj.toString()
      }
      else -> {
        method = "POST"
        endpoint = apiPath
        val attrs = apiWords.drop(1).filter { it.startsWith("=") }
        if (attrs.isNotEmpty()) {
          val obj = JSONObject()
          attrs.forEach {
            val b = it.drop(1)
            val eq = b.indexOf('=')
            if (eq > 0) obj.put(b.substring(0, eq), b.substring(eq + 1))
          }
          bodyJson = obj.toString()
        }
      }
    }

    val response = request(method, endpoint, bodyJson)
    if (isRebootCommand) return "Reboot command sent to ${profile.host}."
    if (endpoint.startsWith("/system/resource")) {
      return RouterOsApiClient.formatResourceRows(parseJsonList(response))
    }
    val rows = parseJsonList(response)
    return if (rows.isNotEmpty()) RouterOsApiClient.formatTerseRows(rows)
    else response.ifBlank { "Command completed (no output)" }
  }

  private fun deleteMatching(
    resourcePath: String,
    label: String,
    predicate: (Map<String, String>) -> Boolean,
  ): String {
    val rows = parseJsonList(request("GET", resourcePath, null)).filter(predicate)
    if (rows.isEmpty()) return "0 $label matched for removal."
    var count = 0
    for (row in rows) {
      val id = row[".id"] ?: continue
      request("DELETE", "$resourcePath/$id", null)
      count++
    }
    return "Removed $count $label."
  }

  private fun request(method: String, path: String, jsonBody: String?): String {
    val url = URL("$baseUrl$path")
    val conn = (url.openConnection() as HttpURLConnection).apply {
      requestMethod = method
      connectTimeout = 8_000
      readTimeout = 12_000
      setRequestProperty("Authorization", authHeader)
      setRequestProperty("Accept", "application/json")
      if (this is HttpsURLConnection) {
        sslSocketFactory = createTrustAllSslContext().socketFactory
        hostnameVerifier = HostnameVerifier { _, _ -> true }
      }
      if (jsonBody != null) {
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
      }
    }

    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val bodyText =
      stream?.let { s ->
        BufferedReader(InputStreamReader(s, Charsets.UTF_8)).use { it.readText() }
      }.orEmpty()
    conn.disconnect()

    if (code == 401 || code == 403) {
      throw IllegalStateException("REST API auth failed (HTTP $code) for '${profile.username}'")
    }
    if (code !in 200..299) {
      val detail =
        try {
          JSONObject(bodyText).optString("detail").ifBlank { bodyText }
        } catch (_: Throwable) {
          bodyText
        }
      throw IllegalStateException("REST HTTP $code: ${detail.ifBlank { "Request failed" }}")
    }
    return bodyText
  }

  private fun parseJsonList(raw: String): List<Map<String, String>> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()
    return try {
      if (trimmed.startsWith("[")) {
        val arr = JSONArray(trimmed)
        buildList {
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            add(jsonObjToMap(obj))
          }
        }
      } else if (trimmed.startsWith("{")) {
        listOf(jsonObjToMap(JSONObject(trimmed)))
      } else {
        emptyList()
      }
    } catch (_: Throwable) {
      emptyList()
    }
  }

  private fun jsonObjToMap(obj: JSONObject): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    val keys = obj.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      map[k] = obj.opt(k)?.toString().orEmpty()
    }
    return map
  }

  private fun extractQuotedName(cmd: String): String? {
    val m = Regex("""name="([^"]+)"""").find(cmd)
      ?: Regex("""name=([^\s\]]+)""").find(cmd)
    return m?.groupValues?.get(1)
  }

  private fun createTrustAllSslContext(): SSLContext {
    val trustAll =
      arrayOf<TrustManager>(
        object : X509TrustManager {
          override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
          override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
          override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
      )
    return SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }
  }
}

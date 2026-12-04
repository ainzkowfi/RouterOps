package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.model.ConnectionProtocol
import com.example.model.RouterProfile
import com.example.model.RouterRole
import org.json.JSONArray
import org.json.JSONObject

class PreferencesRepository(context: Context) {
  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun hasCompletedOnboarding(): Boolean =
    prefs.getBoolean(KEY_ONBOARDING, false)

  fun setCompletedOnboarding(completed: Boolean) {
    prefs.edit().putBoolean(KEY_ONBOARDING, completed).apply()
  }

  fun isSoundMuted(): Boolean =
    prefs.getBoolean(KEY_SOUND_MUTED, false)

  fun setSoundMuted(muted: Boolean) {
    prefs.edit().putBoolean(KEY_SOUND_MUTED, muted).apply()
  }

  fun getSelectedRouterId(): String? =
    prefs.getString(KEY_SELECTED_ROUTER_ID, null)

  fun setSelectedRouterId(id: String?) {
    prefs.edit().putString(KEY_SELECTED_ROUTER_ID, id).apply()
  }

  fun getRouterProfiles(): List<RouterProfile> {
    val raw = prefs.getString(KEY_ROUTER_PROFILES, null) ?: return emptyList()
    return try {
      val array = JSONArray(raw)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.getJSONObject(i)
          val roleStr = obj.optString("role", RouterRole.HOTSPOT_VENDO.name)
          val role =
            RouterRole.entries.firstOrNull { it.name == roleStr }
              ?: RouterRole.HOTSPOT_VENDO
          val protocolStr = obj.optString("protocol", ConnectionProtocol.SSH.name)
          val protocol =
            ConnectionProtocol.entries.firstOrNull { it.name == protocolStr }
              ?: ConnectionProtocol.SSH
          add(
            RouterProfile(
              id = obj.getString("id"),
              name = obj.getString("name"),
              host = obj.getString("host"),
              port = obj.optInt("port", protocol.defaultPort),
              username = obj.optString("username", "admin"),
              password = obj.optString("password", ""),
              role = role,
              protocol = protocol,
            )
          )
        }
      }
    } catch (_: Throwable) {
      emptyList()
    }
  }

  fun saveRouterProfiles(profiles: List<RouterProfile>) {
    val array = JSONArray()
    profiles.forEach { profile ->
      val obj =
        JSONObject().apply {
          put("id", profile.id)
          put("name", profile.name)
          put("host", profile.host)
          put("port", profile.port)
          put("username", profile.username)
          put("password", profile.password)
          put("role", profile.role.name)
          put("protocol", profile.protocol.name)
        }
      array.put(obj)
    }
    prefs.edit().putString(KEY_ROUTER_PROFILES, array.toString()).apply()
  }

  fun getKeepAliveDuration(): com.example.model.KeepAliveDuration {
    val saved = prefs.getString(KEY_KEEP_ALIVE_DURATION, null)
    return com.example.model.KeepAliveDuration.entries.firstOrNull { it.name == saved }
      ?: com.example.model.KeepAliveDuration.FIVE_MIN
  }

  fun setKeepAliveDuration(duration: com.example.model.KeepAliveDuration) {
    prefs.edit().putString(KEY_KEEP_ALIVE_DURATION, duration.name).apply()
  }

  companion object {
    private const val PREFS_NAME = "routerops_prefs"
    private const val KEY_ONBOARDING = "has_completed_onboarding"
    private const val KEY_SOUND_MUTED = "sound_muted"
    private const val KEY_SELECTED_ROUTER_ID = "selected_router_id"
    private const val KEY_ROUTER_PROFILES = "router_profiles_json"
    private const val KEY_KEEP_ALIVE_DURATION = "ssh_keep_alive_duration"
  }
}

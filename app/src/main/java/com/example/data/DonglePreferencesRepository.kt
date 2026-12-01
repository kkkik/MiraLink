package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppLanguage
import com.example.model.AppSettings
import com.example.model.SavedDongleRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.miraLinkDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "miralink_preferences")

class DonglePreferencesRepository(private val context: Context) {

  private object Keys {
    val AUTO_SCAN = booleanPreferencesKey("auto_scan_on_open")
    val SHOW_ALL_PEERS = booleanPreferencesKey("show_all_wifi_peers")
    val APP_LANGUAGE = stringPreferencesKey("app_language")
    val SAVED_DONGLES_JSON = stringPreferencesKey("saved_dongles_json")
  }

  val settingsFlow: Flow<AppSettings> = context.miraLinkDataStore.data.map { prefs ->
    AppSettings(
      autoScanOnOpen = prefs[Keys.AUTO_SCAN] ?: true,
      showAllWifiPeers = prefs[Keys.SHOW_ALL_PEERS] ?: false,
      language = AppLanguage.fromTag(prefs[Keys.APP_LANGUAGE]),
    )
  }

  val savedDonglesFlow: Flow<List<SavedDongleRecord>> = context.miraLinkDataStore.data.map { prefs ->
    parseSavedDongles(prefs[Keys.SAVED_DONGLES_JSON].orEmpty())
  }

  suspend fun setAutoScanOnOpen(enabled: Boolean) {
    context.miraLinkDataStore.edit { it[Keys.AUTO_SCAN] = enabled }
  }

  suspend fun setShowAllWifiPeers(enabled: Boolean) {
    context.miraLinkDataStore.edit { it[Keys.SHOW_ALL_PEERS] = enabled }
  }

  suspend fun setAppLanguage(language: AppLanguage) {
    context.miraLinkDataStore.edit { it[Keys.APP_LANGUAGE] = language.tag }
  }

  suspend fun upsertSavedDongle(record: SavedDongleRecord) {
    context.miraLinkDataStore.edit { prefs ->
      val current = parseSavedDongles(prefs[Keys.SAVED_DONGLES_JSON].orEmpty()).toMutableList()
      val existingIndex = current.indexOfFirst { it.id == record.id }
      if (existingIndex >= 0) {
        current[existingIndex] = record
      } else {
        current.add(0, record)
      }
      prefs[Keys.SAVED_DONGLES_JSON] = serializeSavedDongles(current)
    }
  }

  suspend fun removeSavedDongle(id: String) {
    context.miraLinkDataStore.edit { prefs ->
      val current = parseSavedDongles(prefs[Keys.SAVED_DONGLES_JSON].orEmpty())
        .filterNot { it.id == id }
      prefs[Keys.SAVED_DONGLES_JSON] = serializeSavedDongles(current)
    }
  }

  private fun parseSavedDongles(rawJson: String): List<SavedDongleRecord> {
    if (rawJson.isBlank()) return emptyList()
    return runCatching {
      val array = JSONArray(rawJson)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.getJSONObject(i)
          add(
            SavedDongleRecord(
              id = obj.optString("id"),
              originalName = obj.optString("originalName"),
              alias = obj.optString("alias"),
              address = obj.optString("address"),
              protocolName = obj.optString("protocolName"),
              isPinned = obj.optBoolean("isPinned", true),
              lastConnectedAt = obj.optLong("lastConnectedAt", System.currentTimeMillis()),
            )
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun serializeSavedDongles(records: List<SavedDongleRecord>): String {
    val array = JSONArray()
    records.forEach { record ->
      array.put(
        JSONObject().apply {
          put("id", record.id)
          put("originalName", record.originalName)
          put("alias", record.alias)
          put("address", record.address)
          put("protocolName", record.protocolName)
          put("isPinned", record.isPinned)
          put("lastConnectedAt", record.lastConnectedAt)
        }
      )
    }
    return array.toString()
  }
}

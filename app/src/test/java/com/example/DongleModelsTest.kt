package com.example

import com.example.model.AppLanguage
import com.example.model.ConnectionState
import com.example.model.DiscoveredDongle
import com.example.model.DiscoveryProtocol
import com.example.model.DongleCategory
import com.example.model.DongleUiState
import com.example.model.SavedDongleRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DongleModelsTest {

  private val sampleDongles = listOf(
    DiscoveredDongle(
      id = "p2p_1",
      name = "AnyCast-A1B2",
      customAlias = "Living Room Dongle",
      address = "02:11:22:33:44:55",
      protocol = DiscoveryProtocol.WIFI_P2P,
      category = DongleCategory.MIRACAST_DONGLE,
      connectionState = ConnectionState.AVAILABLE,
      isWfdCapable = true,
      deviceTypeLabel = "Miracast",
      isPinned = true,
    ),
    DiscoveredDongle(
      id = "nsd_2",
      name = "EZCast-4K",
      address = "192.168.1.42:80",
      protocol = DiscoveryProtocol.MDNS_CAST,
      category = DongleCategory.CAST_RECEIVER,
      connectionState = ConnectionState.CONNECTED,
      isWfdCapable = false,
      deviceTypeLabel = "Cast",
      port = 80,
      hostAddress = "192.168.1.42",
      isPinned = false,
    ),
  )

  @Test
  fun `displayName prefers customAlias when present`() {
    assertEquals("Living Room Dongle", sampleDongles[0].displayName)
    assertEquals("EZCast-4K", sampleDongles[1].displayName)
  }

  @Test
  fun `portalUrl omits default port 80 and includes custom port`() {
    assertEquals("http://192.168.1.42", sampleDongles[1].portalUrl)
    assertNull(sampleDongles[0].portalUrl)

    val customPort = sampleDongles[1].copy(port = 8080)
    assertEquals("http://192.168.1.42:8080", customPort.portalUrl)
  }

  @Test
  fun `offlineSavedDongles excludes currently discovered devices`() {
    val saved = listOf(
      SavedDongleRecord(
        id = "p2p_1",
        originalName = "AnyCast-A1B2",
        address = "02:11:22:33:44:55",
        protocolName = "WIFI_P2P",
      ),
      SavedDongleRecord(
        id = "p2p_offline",
        originalName = "Bedroom TV",
        address = "02:99:88:77:66:55",
        protocolName = "WIFI_P2P",
      ),
    )

    val state = DongleUiState(discoveredDongles = sampleDongles, savedDongles = saved)
    assertEquals(1, state.offlineSavedDongles.size)
    assertEquals("p2p_offline", state.offlineSavedDongles.first().id)
  }

  @Test
  fun `appLanguage parses tags safely`() {
    assertEquals(AppLanguage.ARABIC, AppLanguage.fromTag("ar"))
    assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
    assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
  }
}

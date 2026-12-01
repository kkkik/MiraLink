package com.example

import com.example.model.AppLanguage
import com.example.model.ConnectionState
import com.example.model.DiscoveredDongle
import com.example.model.DiscoveryProtocol
import com.example.model.DongleCategory
import com.example.model.DongleUiState
import com.example.model.SavedDongleRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DongleModelsTest {

  private val sampleDongles = listOf(
    DiscoveredDongle(
      id = "p2p_02:11:22:33:44:55",
      name = "AnyCast-A1B2",
      customAlias = "Living Room Dongle",
      address = "02:11:22:33:44:55",
      protocol = DiscoveryProtocol.WIFI_P2P,
      category = DongleCategory.MIRACAST_DONGLE,
      connectionState = ConnectionState.AVAILABLE,
      isWfdCapable = true,
      isPinned = true,
    ),
    DiscoveredDongle(
      id = "host_192.168.1.42",
      name = "Living Room TV",
      modelName = "Chromecast",
      address = "192.168.1.42:80",
      protocol = DiscoveryProtocol.MDNS_CAST,
      category = DongleCategory.CAST_RECEIVER,
      connectionState = ConnectionState.CONNECTED,
      isWfdCapable = false,
      port = 80,
      hostAddress = "192.168.1.42",
      hasWebPortal = true,
      isPinned = false,
    ),
  )

  @Test
  fun `displayName prefers customAlias when present`() {
    assertEquals("Living Room Dongle", sampleDongles[0].displayName)
    assertEquals("Living Room TV", sampleDongles[1].displayName)
  }

  @Test
  fun `portalUrl only exposed when hasWebPortal is true`() {
    assertEquals("http://192.168.1.42", sampleDongles[1].portalUrl)
    assertNull(sampleDongles[0].portalUrl)

    val noPortal = sampleDongles[1].copy(hasWebPortal = false)
    assertNull(noPortal.portalUrl)
  }

  @Test
  fun `isDisplayOrDongle distinguishes displays from phones and speakers`() {
    assertTrue(DongleCategory.MIRACAST_DONGLE.isDisplayOrDongle)
    assertTrue(DongleCategory.SMART_TV.isDisplayOrDongle)
    assertTrue(DongleCategory.CAST_RECEIVER.isDisplayOrDongle)
    assertTrue(DongleCategory.WIRELESS_DISPLAY.isDisplayOrDongle)
    assertFalse(DongleCategory.PHONE.isDisplayOrDongle)
    assertFalse(DongleCategory.COMPUTER.isDisplayOrDongle)
    assertFalse(DongleCategory.AUDIO_SPEAKER.isDisplayOrDongle)
  }

  @Test
  fun `offlineSavedDongles excludes currently discovered devices`() {
    val saved = listOf(
      SavedDongleRecord(
        id = "p2p_02:11:22:33:44:55",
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

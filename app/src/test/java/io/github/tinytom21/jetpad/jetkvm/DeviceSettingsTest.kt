package io.github.tinytom21.jetpad.jetkvm

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceSettingsTest {
    @Test
    fun parsesLayoutsAndMacros() {
        val list = DeviceSettings.parseNamed(
            JSONArray("""[{"id":"en-UK","name":"English (UK)"},{"id":"de-DE"},{"name":"no id"}]"""),
        )
        assertEquals(listOf(Named("en-UK", "English (UK)"), Named("de-DE", "de-DE")), list)
        assertEquals(emptyList<Named>(), DeviceSettings.parseNamed(null))
    }

    @Test
    fun parsesVirtualMedia() {
        assertNull(DeviceSettings.parseMedia(null))
        assertNull(DeviceSettings.parseMedia(JSONObject("""{"source":"","mode":"","size":0}""")))
        assertEquals(
            MediaState("HTTP", "CDROM", "https://example.com/a.iso"),
            DeviceSettings.parseMedia(JSONObject("""{"source":"HTTP","mode":"CDROM","url":"https://example.com/a.iso","size":5}""")),
        )
        assertEquals(
            "OS Services installer",
            DeviceSettings.parseMedia(JSONObject("""{"source":"Builtin","mode":"CDROM","size":5}"""))!!.name,
        )
        assertEquals(
            listOf(StorageFile("mint.iso", 3_000_000_000)),
            DeviceSettings.parseFiles(JSONObject("""{"files":[{"filename":"mint.iso","size":3000000000,"createdAt":"2026-01-01T00:00:00Z"}]}""")),
        )
    }

    @Test
    fun wakeOnLanDevicesRoundTrip() {
        val devices = listOf(WolDevice("Desk PC", "AA:BB:CC:DD:EE:FF"), WolDevice("NAS", "11-22-33-44-55-66", "192.168.1.255"))
        assertEquals(devices, DeviceSettings.parseWol(DeviceSettings.wolJson(devices)))
        assertFalse(DeviceSettings.wolJson(devices.take(1)).getJSONObject(0).has("broadcastIP"))
    }

    @Test
    fun checksMacAddresses() {
        assertTrue(DeviceSettings.validMac("aa:bb:cc:dd:ee:ff"))
        assertTrue(DeviceSettings.validMac(" AA-BB-CC-DD-EE-FF "))
        assertFalse(DeviceSettings.validMac("aa:bb:cc:dd:ee"))
        assertFalse(DeviceSettings.validMac("zz:bb:cc:dd:ee:ff"))
    }

    @Test
    fun parsesUpdateStatusAndErrors() {
        val u = DeviceSettings.parseUpdate(
            JSONObject("""{"appUpdateAvailable":true,"systemUpdateAvailable":false,"remote":{"appVersion":"0.5.13","systemVersion":"0.2.7"}}"""),
        )
        assertTrue(u.available)
        assertEquals("0.5.13", u.remoteApp)
        assertEquals(
            "file not found",
            DeviceSettings.errorText(JSONObject("""{"error":{"code":-32603,"message":"Internal error","data":"file not found"}}""")),
        )
    }
}

package com.workofaditya.scinet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingCodeCodecTest {
    private val sessionId = "0123456789abcdef0123456789abcdef"

    @Test
    fun lanCodeRoundTripsWithTheDeviceAddress() {
        val original = PairingCode(
            sessionId = sessionId,
            mode = PairingMode.JOIN_LAN,
            deviceId = "device-123",
            hostAddress = "192.168.1.24"
        )
        assertEquals(original, PairingCodeCodec.decode(PairingCodeCodec.encode(original)))
    }

    @Test
    fun rejectsMalformedAddressesAndTemporaryHotspotCodes() {
        val malformedLan = """{"type":"scinet-link-pair","version":1,"session":"0123456789abcdef0123456789abcdef","mode":"JOIN_LAN","deviceId":"device-1","host":"not-an-ip","port":8765}"""
        val temporaryHotspot = """{"type":"scinet-link-pair","version":1,"session":"0123456789abcdef0123456789abcdef","mode":"JOIN_HOTSPOT","deviceId":"device-1","ssid":"SciNET","passphrase":"correct-horse-battery","port":8765}"""
        assertNull(PairingCodeCodec.decode("not a pairing code"))
        assertNull(PairingCodeCodec.decode(malformedLan))
        assertNull(PairingCodeCodec.decode(temporaryHotspot))
    }
}

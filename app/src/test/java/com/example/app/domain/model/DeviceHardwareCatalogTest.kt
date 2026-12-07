package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceHardwareCatalogTest {

    @Test
    fun `resolves Samsung Galaxy A36 5G hardware profile accurately`() {
        val profile = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_8f3a2c91abcdef",
            deviceName = "Ayon's A36",
            manufacturer = "samsung",
            model = "SM-A366B/DS",
            androidVersion = "15"
        )

        assertEquals("Ayon's A36", profile.displayTitle)
        assertEquals("Galaxy A36 5G", profile.productName)
        assertEquals("SM-A366B/DS", profile.modelName)
        assertEquals("SG-8F3A2C91", profile.shortShieldId)
        assertEquals("Android 15", profile.androidVersionLabel)
        assertEquals(PhoneCameraStyle.SAMSUNG_PILL, profile.cameraStyle)
        assertEquals(PhoneFinishPalette.LAVENDER_MINT, profile.finishPalette)
    }

    @Test
    fun `resolves Xiaomi Mi A2 hardware profile accurately`() {
        val profile = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_19a4b7c0",
            deviceName = "Supti's Mi A2",
            manufacturer = "Xiaomi",
            model = "Mi A2",
            androidVersion = "10"
        )

        assertEquals("Supti's Mi A2", profile.displayTitle)
        assertEquals("Mi A2", profile.productName)
        assertEquals("Mi A2", profile.modelName)
        assertEquals(PhoneCameraStyle.XIAOMI_DUAL, profile.cameraStyle)
        assertEquals(PhoneFinishPalette.GLACIER_BLUE, profile.finishPalette)
    }

    @Test
    fun `infers device model and style from nickname when hardware fields are blank`() {
        val a36 = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_11223344",
            deviceName = "Ayon's A36"
        )
        assertEquals("Galaxy A36", a36.productName)
        assertEquals("SM-A366B", a36.modelName)
        assertEquals(PhoneCameraStyle.SAMSUNG_PILL, a36.cameraStyle)

        val miA2 = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_55667788",
            deviceName = "Supti's Mi A2"
        )
        assertEquals("Mi A2", miA2.productName)
        assertEquals("Mi A2", miA2.modelName)
        assertEquals(PhoneCameraStyle.XIAOMI_DUAL, miA2.cameraStyle)
    }

    @Test
    fun `applies parent overrides for product name and finish`() {
        val overridden = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_9900aabb",
            deviceName = "Custom Phone",
            manufacturer = "Google",
            model = "Pixel 8",
            explicitProductName = "Pixel 8 Pro",
            explicitFinish = "SUNSET_ROSE",
            androidVersion = "15"
        )

        assertEquals("Pixel 8 Pro", overridden.productName)
        assertEquals(PhoneCameraStyle.PIXEL_VISOR, overridden.cameraStyle)
        assertEquals(PhoneFinishPalette.SUNSET_ROSE, overridden.finishPalette)
    }
}

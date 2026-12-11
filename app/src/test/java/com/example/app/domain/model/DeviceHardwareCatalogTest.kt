package com.example.app.domain.model

import com.example.app.ui.parent.filterPairedDevices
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
        assertEquals(PhoneFrontStyle.PUNCH_HOLE, profile.frontStyle)
        assertEquals(PhoneFinishPalette.LAVENDER_MINT, profile.finishPalette)
    }

    @Test
    fun `recognizes the Galaxy A50 notch from its model code`() {
        val profile = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_a50",
            deviceName = "Ayon's phone",
            manufacturer = "Samsung",
            model = "SM-A505F"
        )

        assertEquals("Galaxy A50", profile.productName)
        assertEquals(PhoneFrontStyle.WATERDROP, profile.frontStyle)
        assertEquals(PhoneCameraStyle.SAMSUNG_PILL, profile.cameraStyle)
    }

    @Test
    fun `distinguishes Realme circular and dual camera models`() {
        val realme12Pro = DeviceHardwareCatalog.resolveProfile("child_12", "Phone", "realme", "RMX3842")
        val realmeC55 = DeviceHardwareCatalog.resolveProfile("child_c55", "Phone", "realme", "C55")

        assertEquals(PhoneCameraStyle.CIRCLE_HALO, realme12Pro.cameraStyle)
        assertEquals(PhoneCameraStyle.REALME_DUAL, realmeC55.cameraStyle)
    }

    @Test
    fun `distinguishes the iPhone 14 Pro, 16 and 16e silhouettes`() {
        val pro = DeviceHardwareCatalog.resolveProfile("child_14", "Phone", "Apple", "iPhone 14 Pro")
        val standard = DeviceHardwareCatalog.resolveProfile("child_16", "Phone", "Apple", "iPhone 16")
        val economy = DeviceHardwareCatalog.resolveProfile("child_16e", "Phone", "Apple", "iPhone 16e")

        assertEquals(PhoneFrontStyle.ISLAND, pro.frontStyle)
        assertEquals(PhoneCameraStyle.IPHONE_PRO, pro.cameraStyle)
        assertEquals(PhoneFrontStyle.ISLAND, standard.frontStyle)
        assertEquals(PhoneCameraStyle.IPHONE_VERTICAL_DUAL, standard.cameraStyle)
        assertEquals(PhoneFrontStyle.NOTCH, economy.frontStyle)
        assertEquals(PhoneCameraStyle.IPHONE_SINGLE, economy.cameraStyle)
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

    @Test
    fun `dynamically builds valid preview profiles for any new brand or unknown phone`() {
        val realme = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_realme_01",
            deviceName = "Rafi's Phone",
            manufacturer = "realme",
            brand = "realme",
            model = "RMX3890",
            androidVersion = "14"
        )
        assertEquals("Rafi's Phone", realme.displayTitle)
        assertEquals("Realme RMX3890", realme.productName)
        assertEquals("RMX3890", realme.modelName)
        assertEquals(PhoneCameraStyle.REALME_DUAL, realme.cameraStyle)

        val redmi = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_redmi_02",
            deviceName = "Nadia's Redmi",
            manufacturer = "Xiaomi",
            brand = "Redmi",
            model = "23129RAA4G",
            androidVersion = "14"
        )
        assertEquals("Redmi Note 13", redmi.productName)
        assertEquals(PhoneCameraStyle.REDMI_SQUARE, redmi.cameraStyle)

        val unknownBrand = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_walton_03",
            deviceName = "Study Phone",
            manufacturer = "Walton",
            brand = "Walton",
            model = "Primo S8",
            androidVersion = "13"
        )
        assertEquals("Study Phone", unknownBrand.displayTitle)
        assertEquals("Walton Primo S8", unknownBrand.productName)
        assertEquals("Primo S8", unknownBrand.modelName)
        assertEquals(PhoneCameraStyle.MODERN_DUAL, unknownBrand.cameraStyle)

        val emulator = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_emu_04",
            deviceName = "Test Phone",
            manufacturer = "Google",
            model = "sdk_gphone64_x86_64",
            androidVersion = "15"
        )
        assertEquals("Android Virtual Device", emulator.productName)
        assertEquals("Android Emulator", emulator.modelName)
    }

    @Test
    fun `filters multiple paired child devices by name, product, model, or shield ID`() {
        val devA = ChildDeviceDashboardState(
            policy = ChildDevicePolicy(
                childDeviceId = "child_8f3a2c91",
                parentId = "p1",
                deviceName = "Ayon's A36",
                deviceManufacturer = "Samsung",
                deviceModel = "SM-A366B/DS",
                productName = "Galaxy A36 5G"
            )
        )
        val devB = ChildDeviceDashboardState(
            policy = ChildDevicePolicy(
                childDeviceId = "child_19a4b7c0",
                parentId = "p1",
                deviceName = "Supti's Mi A2",
                deviceManufacturer = "Xiaomi",
                deviceModel = "Mi A2",
                productName = "Mi A2"
            )
        )
        val all = listOf(devA, devB)

        assertEquals(2, filterPairedDevices(all, "").size)
        assertEquals(listOf(devA), filterPairedDevices(all, "ayon"))
        assertEquals(listOf(devA), filterPairedDevices(all, "SM-A366B"))
        assertEquals(listOf(devB), filterPairedDevices(all, "mi a2"))
        assertEquals(listOf(devB), filterPairedDevices(all, "SG-19A4"))
        assertEquals(0, filterPairedDevices(all, "iphone 16").size)
    }

    @Test
    fun `inferProductFromNickname handles leading whitespace and unicode case expansion safely`() {
        val leadingSpace = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_u1",
            deviceName = " Redmi Note 13"
        )
        assertEquals("Redmi Note 13", leadingSpace.productName)

        val unicodeExpansion = DeviceHardwareCatalog.resolveProfile(
            childDeviceId = "child_u2",
            deviceName = "İrem Redmi 13"
        )
        assertEquals("Redmi 13", unicodeExpansion.productName)
    }
}

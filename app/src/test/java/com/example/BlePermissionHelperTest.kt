package com.example

import android.Manifest
import android.os.Build
import com.example.data.scanner.BlePermissionHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlePermissionHelperTest {

    @Test
    fun requiredBlePermissionsMatchAndroidVersion() {
        val android10 = BlePermissionHelper.requiredBleOnlyPermissions(sdkInt = Build.VERSION_CODES.Q)
        assertTrue(android10.contains(Manifest.permission.ACCESS_FINE_LOCATION))
        assertFalse(android10.contains(Manifest.permission.BLUETOOTH_SCAN))

        val android12 = BlePermissionHelper.requiredBleOnlyPermissions(sdkInt = Build.VERSION_CODES.S)
        assertTrue(android12.contains(Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(android12.contains(Manifest.permission.BLUETOOTH_CONNECT))
        assertFalse(android12.contains(Manifest.permission.ACCESS_FINE_LOCATION))

        val android14 = BlePermissionHelper.requiredBleOnlyPermissions(sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertTrue(android14.contains(Manifest.permission.BLUETOOTH_SCAN))
        assertTrue(android14.contains(Manifest.permission.BLUETOOTH_CONNECT))
        assertTrue(android14.contains(Manifest.permission.POST_NOTIFICATIONS))
    }
}

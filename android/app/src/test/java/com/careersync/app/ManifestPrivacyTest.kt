package com.careersync.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.w3c.dom.Element

class ManifestPrivacyTest {
    private val androidNamespace = "http://schemas.android.com/apk/res/android"
    private val manifestPath = checkNotNull(System.getProperty("careersync.mergedManifest")) {
        "The Android unit-test task must provide the merged manifest path."
    }
    private val manifest = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder().parse(File(manifestPath))

    @Test
    fun starterDisablesAndroidBackup() {
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttributeNS(androidNamespace, "allowBackup"))
    }

    @Test
    fun starterHasNoInternetPermission() {
        for (tag in listOf("uses-permission", "uses-permission-sdk-23")) {
            val permissions = manifest.getElementsByTagName(tag)
            assertFalse((0 until permissions.length).any { index ->
                val permission = permissions.item(index) as Element
                permission.getAttributeNS(androidNamespace, "name") == "android.permission.INTERNET"
            })
        }
    }
}

package com.sangeeta.careersync.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun declaresInternetPermissionAndDeniesLegacyCleartext() {
        val permissions = manifest.getElementsByTagName("uses-permission")
        assertTrue((0 until permissions.length).any { index ->
            val permission = permissions.item(index) as Element
            permission.getAttributeNS(androidNamespace, "name") == "android.permission.INTERNET"
        })
        val application = manifest.getElementsByTagName("application").item(0) as Element
        assertEquals("false", application.getAttributeNS(androidNamespace, "usesCleartextTraffic"))
        assertEquals("@xml/network_security_config", application.getAttributeNS(androidNamespace, "networkSecurityConfig"))
    }

    @Test
    fun pdfParserIsIsolatedAndPickerRequiresNoBroadStoragePermissions() {
        val services = manifest.getElementsByTagName("service")
        val parser = (0 until services.length).map { services.item(it) as Element }
            .single { it.getAttributeNS(androidNamespace, "name").endsWith(".PdfValidationService") }
        assertEquals("true", parser.getAttributeNS(androidNamespace, "isolatedProcess"))
        assertEquals("false", parser.getAttributeNS(androidNamespace, "exported"))
        val broad = setOf("READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE")
        for (tag in listOf("uses-permission", "uses-permission-sdk-23")) {
            val nodes = manifest.getElementsByTagName(tag)
            assertFalse((0 until nodes.length).map { nodes.item(it) as Element }.any {
                val permission = it.getAttributeNS(androidNamespace, "name").substringAfterLast('.')
                permission in broad || permission.startsWith("READ_MEDIA_")
            })
        }
    }

    @Test
    fun previewAndShareArePrivateComponents() {
        val services = manifest.getElementsByTagName("service")
        val preview = (0 until services.length).map { services.item(it) as Element }
            .single { it.getAttributeNS(androidNamespace, "name").endsWith(".PdfPreviewService") }
        assertEquals("true", preview.getAttributeNS(androidNamespace, "isolatedProcess"))
        assertEquals("false", preview.getAttributeNS(androidNamespace, "exported"))
        val providers = manifest.getElementsByTagName("provider")
        val share = (0 until providers.length).map { providers.item(it) as Element }
            .single { it.getAttributeNS(androidNamespace, "name").endsWith(".ResumeShareProvider") }
        assertEquals("false", share.getAttributeNS(androidNamespace, "exported"))
        assertEquals("true", share.getAttributeNS(androidNamespace, "grantUriPermissions"))
        val config = share.getElementsByTagName("meta-data").item(0) as Element
        assertEquals("@xml/resume_share_paths", config.getAttributeNS(androidNamespace, "resource"))
    }
}

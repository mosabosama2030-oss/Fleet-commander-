package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class AndroidBackupPolicyTest {
    private fun parse(path: String) =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(File(path))

    @Test
    fun manifestExplicitlyDisablesAutoBackupAndReferencesBothRuleSets() {
        val document = parse("src/main/AndroidManifest.xml")
        val application = document.getElementsByTagName("application").item(0) as Element

        assertEquals("false", application.getAttributeNS(
            "http://schemas.android.com/apk/res/android",
            "allowBackup",
        ))
        assertEquals("@xml/data_extraction_rules", application.getAttributeNS(
            "http://schemas.android.com/apk/res/android",
            "dataExtractionRules",
        ))
        assertEquals("@xml/backup_rules", application.getAttributeNS(
            "http://schemas.android.com/apk/res/android",
            "fullBackupContent",
        ))
    }

    @Test
    fun modernRulesExplicitlyExcludeCloudAndDeviceTransfer() {
        val document = parse("src/main/res/xml/data_extraction_rules.xml")
        val cloud = document.getElementsByTagName("cloud-backup").item(0)
        val transfer = document.getElementsByTagName("device-transfer").item(0)
        assertNotNull(cloud)
        assertNotNull(transfer)
        assertRootExcluded(cloud as Element)
        assertRootExcluded(transfer as Element)
    }

    @Test
    fun legacyRulesExplicitlyExcludeAllAppPrivateRootData() {
        val document = parse("src/main/res/xml/backup_rules.xml")
        val root = document.documentElement
        assertEquals("full-backup-content", root.tagName)
        assertRootExcluded(root)
    }

    private fun assertRootExcluded(parent: Element) {
        val excludes = parent.getElementsByTagName("exclude")
        assertEquals(1, excludes.length)
        val exclude = excludes.item(0) as Element
        assertEquals("root", exclude.getAttribute("domain"))
        assertEquals(".", exclude.getAttribute("path"))
    }
}

package com.example

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.core.security.BoundedStreamReader
import com.example.core.security.DatabasePassphraseManager
import com.example.core.security.KeystoreUnavailableException
import com.example.core.security.SecretCryptoEngine
import com.example.core.security.StreamLimitExceededException
import com.example.engine.ai.AiProviderRegistry
import com.example.engine.ai.defaultGeminiCatalog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1SecurityTests {

    private class FailingCryptoEngine : SecretCryptoEngine {
        override fun encrypt(plainText: String): String {
            throw KeystoreUnavailableException("Simulated Keystore unavailable")
        }

        override fun decrypt(cipherText: String): String {
            throw KeystoreUnavailableException("Simulated Keystore unavailable")
        }
    }

    private class FakeAesCryptoEngine : SecretCryptoEngine {
        override fun encrypt(plainText: String): String =
            "enc_v1:" + Base64.encodeToString(plainText.reversed().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        override fun decrypt(cipherText: String): String {
            if (!cipherText.startsWith("enc_v1:")) {
                throw KeystoreUnavailableException("Unknown ciphertext format")
            }
            val raw = Base64.decode(cipherText.removePrefix("enc_v1:"), Base64.NO_WRAP)
            return String(raw, Charsets.UTF_8).reversed()
        }
    }

    // --- SEC-001: Fail-Closed API Key Vault & Legacy Migration ---

    @Test
    fun sec001_legacyFbEntry_migratedToEncryptedAndFbPrefixPurged() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("mindsparq_ai_provider_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val sampleKey = "AIzaSyTestMigrationKey1234567890"
        val legacyFb = "fb:" + Base64.encodeToString(sampleKey.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        prefs.edit().putString("enc_gemini_key", legacyFb).commit()

        val registry = AiProviderRegistry(context, FakeAesCryptoEngine())
        assertTrue(registry.state.value.hasGeminiKey)

        val storedAfter = prefs.getString("enc_gemini_key", null)
        assertNotNull(storedAfter)
        assertFalse("Legacy fb: prefix must be purged after migration", storedAfter!!.startsWith("fb:"))
        assertTrue("Migrated secret must use encrypted format", storedAfter.startsWith("enc_v1:"))
        assertFalse("Plaintext key must never appear in prefs", storedAfter.contains(sampleKey))
    }

    @Test
    fun sec001_legacyFbEntry_purgedWhenKeystoreUnavailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("mindsparq_ai_provider_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val sampleKey = "AIzaSyTestPurgeKey1234567890"
        val legacyFb = "fb:" + Base64.encodeToString(sampleKey.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        prefs.edit().putString("enc_gemini_key", legacyFb).commit()

        val registry = AiProviderRegistry(context, FailingCryptoEngine())
        assertFalse("Key must not be loaded when Keystore fails", registry.state.value.hasGeminiKey)
        assertNull("Insecure legacy fb: entry must be removed when migration fails", prefs.getString("enc_gemini_key", null))
    }

    // --- SEC-002: Database Passphrase Manager & Plaintext Detection ---

    @Test
    fun sec002_databasePassphrase_is32BytesStableAndNeverPlaintextInPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("mindsparq_db_key_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val manager = DatabasePassphraseManager(context, FakeAesCryptoEngine())
        val first = manager.getOrCreatePassphrase()
        val second = manager.getOrCreatePassphrase()

        assertEquals(32, first.size)
        assertArrayEquals(first, second)

        val stored = prefs.getString("enc_db_passphrase_v1", null)
        assertNotNull(stored)
        assertTrue(stored!!.startsWith("enc_v1:"))
    }

    @Test
    fun sec002_databasePassphrase_failsClosedWhenKeystoreUnavailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("mindsparq_db_key_vault", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val manager = DatabasePassphraseManager(context, FailingCryptoEngine())
        try {
            manager.getOrCreatePassphrase()
            fail("Expected KeystoreUnavailableException when Keystore is unavailable")
        } catch (_: KeystoreUnavailableException) {
            // Expected fail-closed behavior
        }
        assertNull(prefs.getString("enc_db_passphrase_v1", null))
    }

    @Test
    fun sec002_isPlaintextSqliteFile_distinguishesPlaintextFromEncrypted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = DatabasePassphraseManager(context, FakeAesCryptoEngine())

        val plainFile = File.createTempFile("plain_test", ".db")
        val encFile = File.createTempFile("enc_test", ".db")
        try {
            plainFile.writeBytes("SQLite format 3\u0000some_payload_bytes".toByteArray(Charsets.US_ASCII))
            encFile.writeBytes(ByteArray(64) { (it * 7 + 13).toByte() })

            assertTrue(manager.isPlaintextSqliteFile(plainFile))
            assertFalse(manager.isPlaintextSqliteFile(encFile))
        } finally {
            plainFile.delete()
            encFile.delete()
        }
    }

    // --- SEC-004: BoundedStreamReader & ZIP/XML Protections ---

    @Test
    fun sec004_readBytesBounded_rejectsOversizedStream() {
        val payload = ByteArray(2048) { 0x41 }
        try {
            BoundedStreamReader.readBytesBounded(ByteArrayInputStream(payload), maxBytes = 1024, label = "Test")
            fail("Expected StreamLimitExceededException for oversized stream")
        } catch (_: StreamLimitExceededException) {
            // Expected
        }
    }

    @Test
    fun sec004_zipReader_rejectsPathTraversalAndEntryOverflow() {
        assertFalse(BoundedStreamReader.isSafeZipEntryName("../evil.xml"))
        assertFalse(BoundedStreamReader.isSafeZipEntryName("/etc/passwd"))
        assertFalse(BoundedStreamReader.isSafeZipEntryName("word\\..\\..\\evil.xml"))
        assertTrue(BoundedStreamReader.isSafeZipEntryName("word/document.xml"))

        val traversalZip = buildZip(mapOf("../evil.xml" to "<root/>"))
        try {
            BoundedStreamReader.readAllZipXmlEntriesBounded(ByteArrayInputStream(traversalZip))
            fail("Expected StreamLimitExceededException for path traversal entry")
        } catch (_: StreamLimitExceededException) {
            // Expected
        }
    }

    @Test
    fun sec004_zipReader_enforcesAggregateSizeLimitAndZipBombRatio() {
        val multiEntryZip = buildZip(
            mapOf(
                "a.xml" to "<a/>".repeat(200),
                "b.xml" to "<b/>".repeat(200),
                "c.xml" to "<c/>".repeat(200)
            )
        )
        try {
            BoundedStreamReader.readAllZipXmlEntriesBounded(
                ByteArrayInputStream(multiEntryZip),
                maxEntryBytes = 1000,
                maxTotalBytes = 1500
            )
            fail("Expected StreamLimitExceededException for aggregate expanded byte limit")
        } catch (_: StreamLimitExceededException) {
            // Expected
        }

        // Highly compressible payload (256 KB of 'A' compresses to < 1 KB -> ratio > 250:1)
        val bombZip = buildZip(mapOf("word/document.xml" to "A".repeat(256 * 1024)))
        try {
            BoundedStreamReader.readZipEntryTextBounded(
                ByteArrayInputStream(bombZip),
                targetPath = "word/document.xml",
                maxEntryBytes = 512 * 1024,
                maxCompressionRatio = 100.0
            )
            fail("Expected StreamLimitExceededException for ZIP bomb compression ratio")
        } catch (_: StreamLimitExceededException) {
            // Expected
        }
    }

    @Test
    fun sec004_safeXmlFactory_blocksDoctypeXxe() {
        val xxeXml = """
            <?xml version="1.0"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <root>&xxe;</root>
        """.trimIndent()
        val factory = BoundedStreamReader.newSafeDocumentBuilderFactory()
        val builder = factory.newDocumentBuilder()
        try {
            builder.parse(ByteArrayInputStream(xxeXml.toByteArray(Charsets.UTF_8)))
            fail("Expected XXE/DOCTYPE XML to be rejected")
        } catch (_: Exception) {
            // Expected: SAXParseException because DOCTYPE is disallowed
        }
    }

    // --- AI-003: Updated Default Gemini Model Catalog ---

    @Test
    fun ai003_defaultGeminiCatalog_containsCurrentSupportedModelsOnly() {
        val ids = defaultGeminiCatalog().map { it.id }
        assertTrue("gemini-4-hydrogen" in ids)
        assertTrue("gemini-4-carbon" in ids)
        assertTrue("gemini-3.5-flash-lite" in ids)
        assertFalse("gemini-2.0-flash" in ids)
        assertFalse(ids.any { it.startsWith("gemini-2.5") })
    }

    @Test
    fun biometricLockManager_persistsToggleSafely() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = com.example.core.security.BiometricLockManager(context)
        assertFalse(manager.isLockEnabled())
        manager.setLockEnabled(true)
        assertTrue(manager.isLockEnabled())
        manager.setLockEnabled(false)
        assertFalse(manager.isLockEnabled())
    }

    private fun buildZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}

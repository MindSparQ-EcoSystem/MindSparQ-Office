package com.example.core.security

import android.content.Context
import android.util.Base64
import android.util.Log
import net.zetetic.database.sqlcipher.SQLiteDatabase
import java.io.File
import java.security.SecureRandom

private const val TAG = "DbPassphraseManager"
private const val DB_KEY_PREFS = "mindsparq_db_key_vault"
private const val KEY_DB_PASSPHRASE_ENC = "enc_db_passphrase_v1"
private const val DB_KEYSTORE_ALIAS = "mindsparq_db_key_aes_gcm"
private const val PASSPHRASE_BYTES = 32
private val SQLITE_PLAIN_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

/**
 * SEC-002: Generates and persists a 256-bit random SQLCipher database passphrase
 * encrypted exclusively via Android Keystore AES-256-GCM (fail-closed).
 * Also handles one-time non-destructive migration of legacy plaintext v1 SQLite databases.
 */
class DatabasePassphraseManager(
    context: Context,
    private val cryptoEngine: SecretCryptoEngine = AndroidKeystoreSecretCrypto(DB_KEYSTORE_ALIAS)
) {
    private val prefs = context.applicationContext.getSharedPreferences(DB_KEY_PREFS, Context.MODE_PRIVATE)

    /**
     * Returns the 32-byte database passphrase. Generates and Keystore-encrypts a new one
     * on first run. Fails closed with [KeystoreUnavailableException] if Keystore is unavailable.
     */
    @Throws(KeystoreUnavailableException::class)
    fun getOrCreatePassphrase(): ByteArray {
        val stored = prefs.getString(KEY_DB_PASSPHRASE_ENC, null)
        if (!stored.isNullOrBlank()) {
            val decodedB64 = cryptoEngine.decrypt(stored)
            val bytes = Base64.decode(decodedB64, Base64.NO_WRAP)
            if (bytes.size == PASSPHRASE_BYTES) {
                return bytes
            }
            throw KeystoreUnavailableException("Stored database passphrase failed integrity length check.")
        }

        val rawBytes = ByteArray(PASSPHRASE_BYTES).apply { SecureRandom().nextBytes(this) }
        val encodedB64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
        val encrypted = cryptoEngine.encrypt(encodedB64)
        val saved = prefs.edit().putString(KEY_DB_PASSPHRASE_ENC, encrypted).commit()
        if (!saved) {
            rawBytes.fill(0)
            throw KeystoreUnavailableException("Failed to persist encrypted database passphrase.")
        }
        return rawBytes
    }

    /**
     * Detects whether [dbFile] is an existing unencrypted SQLite 3 database by inspecting its
     * 16-byte magic header (`SQLite format 3\0`).
     */
    fun isPlaintextSqliteFile(dbFile: File): Boolean {
        if (!dbFile.exists() || dbFile.length() < SQLITE_PLAIN_HEADER.size) return false
        return runCatching {
            val header = ByteArray(SQLITE_PLAIN_HEADER.size)
            dbFile.inputStream().use { input ->
                var offset = 0
                while (offset < header.size) {
                    val read = input.read(header, offset, header.size - offset)
                    if (read == -1) return false
                    offset += read
                }
            }
            header.contentEquals(SQLITE_PLAIN_HEADER)
        }.getOrDefault(false)
    }

    /**
     * Migrates a legacy unencrypted SQLite database at [dbFile] into a SQLCipher-encrypted
     * database using `sqlcipher_export`, preserving all existing tables, rows, and user_version.
     * The original file is only replaced after the encrypted copy is committed cleanly.
     */
    fun migratePlaintextDatabaseIfNeeded(dbFile: File, passphrase: ByteArray) {
        if (!isPlaintextSqliteFile(dbFile)) return

        val parentDir = dbFile.parentFile ?: return
        val encryptedTemp = File(parentDir, "${dbFile.name}.enc.tmp")
        if (encryptedTemp.exists()) encryptedTemp.delete()

        val hexKey = passphrase.joinToString("") { "%02x".format(it) }
        val plainDb = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            ByteArray(0),
            null,
            SQLiteDatabase.OPEN_READWRITE,
            null,
            null
        )
        try {
            val userVersion = plainDb.version
            plainDb.rawExecSQL(
                "ATTACH DATABASE '${encryptedTemp.absolutePath.replace("'", "''")}' " +
                    "AS encrypted KEY \"x'$hexKey'\";"
            )
            plainDb.rawExecSQL("SELECT sqlcipher_export('encrypted');")
            plainDb.rawExecSQL("DETACH DATABASE encrypted;")
            plainDb.close()

            // Preserve Room's PRAGMA user_version in the encrypted database
            val encDb = SQLiteDatabase.openDatabase(
                encryptedTemp.absolutePath,
                passphrase,
                null,
                SQLiteDatabase.OPEN_READWRITE,
                null,
                null
            )
            try {
                encDb.version = userVersion
            } finally {
                encDb.close()
            }

            // Remove old WAL/SHM sidecar files before swapping
            File(parentDir, "${dbFile.name}-wal").delete()
            File(parentDir, "${dbFile.name}-shm").delete()
            File(parentDir, "${dbFile.name}-journal").delete()

            if (!dbFile.delete() || !encryptedTemp.renameTo(dbFile)) {
                throw IllegalStateException("Failed to swap migrated encrypted database into place.")
            }
            Log.i(TAG, "Successfully migrated plaintext database '${dbFile.name}' to SQLCipher.")
        } catch (e: Exception) {
            runCatching { plainDb.close() }
            runCatching { encryptedTemp.delete() }
            throw e
        }
    }
}

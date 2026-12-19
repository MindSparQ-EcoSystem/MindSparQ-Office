package com.example.core.brand

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import java.io.File
import java.security.MessageDigest

enum class DistributionChannel(val label: String, val updateStrategy: String) {
    GOOGLE_PLAY(
        label = "Google Play Store",
        updateStrategy = "Managed via Google Play In-App Updates API (Flexible & Immediate). External APK self-replacement is disabled for Play builds."
    ),
    DIRECT_APK(
        label = "Official Direct APK",
        updateStrategy = "HTTPS signed release manifest with SHA-256 checksum & signing certificate verification prior to user-approved Android Package Installer."
    )
}

enum class ReleaseTrack(val label: String) {
    STABLE("Stable"),
    BETA("Beta")
}

data class InstalledBuildInfo(
    val versionName: String,
    val versionCode: Int,
    val applicationId: String,
    val distributionChannel: DistributionChannel,
    val installerPackage: String?,
    val releaseManifestConfigured: Boolean = false
)

/**
 * Dual-channel update readiness & integrity helper.
 * Detects whether this APK was installed from Google Play or Direct APK,
 * enforces non-conflicting update routing, and provides real SHA-256 checksum verification.
 */
object DistributionUpdateManager {

    private const val PLAY_STORE_PACKAGE = "com.android.vending"

    fun inspectCurrentBuild(context: Context): InstalledBuildInfo {
        val installer = resolveInstallerPackage(context)
        val channel = if (installer == PLAY_STORE_PACKAGE) {
            DistributionChannel.GOOGLE_PLAY
        } else {
            DistributionChannel.DIRECT_APK
        }
        return InstalledBuildInfo(
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            applicationId = BuildConfig.APPLICATION_ID,
            distributionChannel = channel,
            installerPackage = installer,
            releaseManifestConfigured = false
        )
    }

    fun resolveInstallerPackage(context: Context): String? {
        return runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(context.packageName)
            }
        }.getOrNull()
    }

    /**
     * Computes SHA-256 hex digest of any downloaded release APK file for integrity verification.
     */
    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyFileSha256(file: File, expectedSha256Hex: String): Boolean {
        if (!file.exists() || expectedSha256Hex.isBlank()) return false
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(8192)
                var read = input.read(buffer)
                while (read != -1) {
                    md.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            val actual = md.digest().joinToString("") { "%02x".format(it) }
            actual.equals(expectedSha256Hex.trim(), ignoreCase = true)
        }.getOrDefault(false)
    }
}

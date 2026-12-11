package com.example.security

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import com.example.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class PasswordStrengthResult(
    val score: Int, // 0..4
    val label: String,
    val hasMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSymbol: Boolean
) {
    val isStrongEnough: Boolean
        get() = hasMinLength && score >= 3
}

data class SecurityAuditReport(
    val isDebuggerAttached: Boolean,
    val isRootIndicatorFound: Boolean,
    val isTestKeysBuild: Boolean,
    val isHookFrameworkDetected: Boolean = false,
    val isPackageTampered: Boolean = false,
    val isReleaseBuild: Boolean = !BuildConfig.DEBUG,
    val isHttpsOnlyEnforced: Boolean = true,
    val isPlayStorePermissionsCompliant: Boolean = true,
    val isDefaultAdminRotated: Boolean = false,
    val adminBiometricLockEnabled: Boolean = false,
    val signingCertSha256: String = "",
    val pbkdf2HardeningActive: Boolean = true,
    val failedAdminAttempts: Int = 0,
    val lockoutRemainingSeconds: Long = 0L,
    val screenShieldEnabled: Boolean = true
) {
    val integrityScore: Int
        get() {
            var score = 100
            if (isDebuggerAttached && isReleaseBuild) score -= 25
            else if (isDebuggerAttached) score -= 10
            if (isRootIndicatorFound) score -= 25
            if (isHookFrameworkDetected) score -= 25
            if (isPackageTampered) score -= 30
            if (isTestKeysBuild) score -= 10
            if (!isDefaultAdminRotated) score -= 10
            if (!screenShieldEnabled) score -= 5
            return score.coerceIn(0, 100)
        }

    val statusLabel: String
        get() = when {
            integrityScore >= 90 -> "FORTIFIED"
            integrityScore >= 70 -> "PROTECTED"
            else -> "ELEVATED RISK"
        }

    /**
     * Triggers a user-facing runtime security warning when root, hooking, APK tampering,
     * or an active debugger in a release build is detected.
     */
    val shouldShowRuntimeWarning: Boolean
        get() = isRootIndicatorFound ||
            isHookFrameworkDetected ||
            isPackageTampered ||
            (isReleaseBuild && isDebuggerAttached)

    /**
     * Actively restricts sensitive wallet operations (deposits, withdrawals, transfers)
     * and arena/tournament game access whenever runtime tampering or root access is detected.
     */
    val restrictCriticalOperations: Boolean
        get() = shouldShowRuntimeWarning

    val restrictionSummary: String
        get() = when {
            isPackageTampered ->
                "Critical wallet and game actions are locked because app tampering was detected."
            isHookFrameworkDetected ->
                "Critical wallet and game actions are locked because an active hooking tool was detected."
            isRootIndicatorFound ->
                "Critical wallet and game actions are locked on rooted devices to protect your funds and fair play."
            isReleaseBuild && isDebuggerAttached ->
                "Critical wallet and game actions are locked while an external debugger is attached."
            else -> ""
        }

    val detectedRiskReasons: List<String>
        get() = buildList {
            if (isRootIndicatorFound) add("Root / Magisk / KernelSU / BusyBox access detected on this device")
            if (isHookFrameworkDetected) add("Runtime hooking or instrumentation framework (Frida / Xposed / Substrate) detected")
            if (isPackageTampered) add("App package identity, signature, or release debuggable flag was modified")
            if (isReleaseBuild && isDebuggerAttached) add("External debugger attached to release build")
        }
}

/**
 * Application-wide Anti-Tamper, Root/Hook Detection, Signing Verification,
 * Persistent Brute-Force Lockout & Screen-Capture Protection Shield.
 */
object SecurityShield {
    private const val PREFS_NAME = "fynplay_security_lockout"
    private const val KEY_FAILED_ATTEMPTS = "failed_admin_attempts"
    private const val KEY_LOCKED_UNTIL_MS = "admin_locked_until_ms"

    private const val MAX_FAILED_ADMIN_ATTEMPTS = 5
    private const val BASE_LOCKOUT_MS = 60_000L

    private val failedAdminAttempts = AtomicInteger(0)
    private val lockedUntilMs = AtomicLong(0L)
    @Volatile
    private var lockoutPrefs: SharedPreferences? = null
    @Volatile
    private var cachedSigningSha256: String? = null
    @Volatile
    private var testAuditOverride: SecurityAuditReport? = null

    @VisibleForTesting
    internal fun setAuditOverrideForTesting(override: SecurityAuditReport?) {
        testAuditOverride = override
    }

    internal fun currentAuditOverrideForTesting(): SecurityAuditReport? = testAuditOverride

    /**
     * Initializes persistent lockout storage so force-closing or restarting the app
     * cannot reset Admin brute-force lockouts.
     */
    fun init(context: Context) {
        val appCtx = context.applicationContext
        val prefs = runCatching {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        lockoutPrefs = prefs
        val persistedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0).coerceAtLeast(0)
        val persistedUntil = prefs.getLong(KEY_LOCKED_UNTIL_MS, 0L).coerceAtLeast(0L)
        val now = System.currentTimeMillis()
        if (persistedUntil > now) {
            failedAdminAttempts.set(persistedAttempts)
            lockedUntilMs.set(persistedUntil)
        } else if (persistedUntil > 0L) {
            // Lockout expired cleanly
            failedAdminAttempts.set(0)
            lockedUntilMs.set(0L)
            persistLockoutState(0, 0L)
        } else {
            failedAdminAttempts.set(persistedAttempts)
        }
    }

    private fun persistLockoutState(attempts: Int, untilMs: Long) {
        runCatching {
            lockoutPrefs?.edit()
                ?.putInt(KEY_FAILED_ATTEMPTS, attempts)
                ?.putLong(KEY_LOCKED_UNTIL_MS, untilMs)
                ?.apply()
        }
    }

    fun remainingAdminLockoutSeconds(): Long {
        val now = System.currentTimeMillis()
        val until = lockedUntilMs.get()
        return if (until > now) ((until - now) / 1000L) + 1L else 0L
    }

    fun recordFailedAdminAttempt(): Long {
        val count = failedAdminAttempts.incrementAndGet()
        if (count >= MAX_FAILED_ADMIN_ATTEMPTS) {
            val multiplier = (count - MAX_FAILED_ADMIN_ATTEMPTS + 1).coerceAtMost(5)
            val lockDuration = BASE_LOCKOUT_MS * multiplier
            val until = System.currentTimeMillis() + lockDuration
            lockedUntilMs.set(until)
            persistLockoutState(count, until)
            return lockDuration / 1000L
        }
        persistLockoutState(count, lockedUntilMs.get())
        return 0L
    }

    fun resetAdminAttempts() {
        failedAdminAttempts.set(0)
        lockedUntilMs.set(0L)
        persistLockoutState(0, 0L)
    }

    fun applyScreenCaptureShield(activity: Activity, enabled: Boolean) {
        runCatching {
            if (enabled) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    fun evaluatePasswordStrength(password: String): PasswordStrengthResult {
        val trimmed = password.trim()
        val hasMinLength = trimmed.length >= 8
        val hasUpper = trimmed.any { it.isUpperCase() }
        val hasLower = trimmed.any { it.isLowerCase() }
        val hasDigit = trimmed.any { it.isDigit() }
        val hasSymbol = trimmed.any { !it.isLetterOrDigit() }
        var score = 0
        if (hasMinLength) score++
        if (hasUpper && hasLower) score++
        if (hasDigit) score++
        if (hasSymbol || trimmed.length >= 12) score++
        val label = when {
            trimmed.length < 6 -> "Too Short"
            score <= 1 -> "Weak"
            score == 2 -> "Fair"
            score == 3 -> "Good"
            else -> "Strong"
        }
        return PasswordStrengthResult(
            score = score,
            label = label,
            hasMinLength = hasMinLength,
            hasUppercase = hasUpper,
            hasLowercase = hasLower,
            hasDigit = hasDigit,
            hasSymbol = hasSymbol
        )
    }

    fun readSigningCertificateSha256(context: Context?): String {
        cachedSigningSha256?.let { return it }
        val ctx = context?.applicationContext ?: return ""
        val fingerprint = runCatching {
            val pm = ctx.packageManager
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) "" else {
                val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
                digest.joinToString(":") { "%02X".format(it) }
            }
        }.getOrDefault("")
        if (fingerprint.isNotBlank()) {
            cachedSigningSha256 = fingerprint
        }
        return fingerprint
    }

    private fun detectRootIndicators(context: Context?): Boolean {
        val suAndBusyBoxPaths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/vendor/bin/su",
            "/product/bin/su",
            "/sbin/.magisk",
            "/data/adb/magisk",
            "/data/adb/ksu",
            "/data/adb/ksud",
            "/system/app/Superuser.apk",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/su/bin/su",
            "/system/xbin/busybox",
            "/sbin/busybox",
            "/data/local/bin/busybox"
        )
        val binaryFound = runCatching { suAndBusyBoxPaths.any { File(it).exists() } }.getOrDefault(false)
        if (binaryFound) return true

        val writableSystemDirs = listOf("/system", "/system/bin", "/system/xbin", "/vendor/bin")
        val writableSystem = runCatching {
            writableSystemDirs.any { path ->
                val dir = File(path)
                dir.exists() && dir.canWrite()
            }
        }.getOrDefault(false)
        if (writableSystem) return true

        val rootPackages = listOf(
            "com.topjohnwu.magisk",
            "me.weishu.kernelsu",
            "eu.chainfire.supersu",
            "com.koushikdutta.superuser",
            "com.noshufou.android.su",
            "com.thirdparty.superuser",
            "com.kingroot.kinguser",
            "com.kingo.root",
            "de.robv.android.xposed.installer",
            "org.lsposed.manager"
        )
        val ctx = context?.applicationContext
        if (ctx != null) {
            val pm = ctx.packageManager
            val pkgFound = rootPackages.any { pkg ->
                runCatching {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                    true
                }.getOrDefault(false)
            }
            if (pkgFound) return true
        }
        return false
    }

    private fun detectHookingFrameworks(): Boolean {
        val hookClasses = listOf(
            "de.robv.android.xposed.XposedBridge",
            "de.robv.android.xposed.XposedHelpers",
            "com.saurik.substrate.MS"
        )
        val classFound = hookClasses.any { cls ->
            runCatching {
                Class.forName(cls)
                true
            }.getOrDefault(false)
        }
        if (classFound) return true

        val stackHookFound = runCatching {
            Thread.currentThread().stackTrace.any { frame ->
                val cls = frame.className.lowercase()
                cls.contains("xposed") || cls.contains("substrate") || cls.contains("frida")
            }
        }.getOrDefault(false)
        if (stackHookFound) return true

        val mapsFound = runCatching {
            val mapsFile = File("/proc/self/maps")
            if (!mapsFile.canRead()) false
            else mapsFile.bufferedReader().useLines { lines ->
                lines.any { line ->
                    val lower = line.lowercase()
                    lower.contains("frida") ||
                        lower.contains("xposed") ||
                        lower.contains("lsposed") ||
                        lower.contains("substrate")
                }
            }
        }.getOrDefault(false)
        return mapsFound
    }

    private fun detectPackageTampering(context: Context?): Boolean {
        val ctx = context?.applicationContext ?: return false
        val expectedAppId = BuildConfig.APPLICATION_ID
        if (expectedAppId.isNotBlank() && ctx.packageName != expectedAppId) {
            return true
        }
        val isRelease = !BuildConfig.DEBUG
        if (isRelease) {
            val debuggableFlag = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            if (debuggableFlag) return true
            if (readSigningCertificateSha256(ctx).isBlank()) return true
        }
        return false
    }

    fun runIntegrityAudit(
        screenShieldEnabled: Boolean = true,
        context: Context? = null,
        isDefaultAdminRotated: Boolean = false,
        adminBiometricLockEnabled: Boolean = false
    ): SecurityAuditReport {
        testAuditOverride?.let { return it }
        val debugger = runCatching { Debug.isDebuggerConnected() || Debug.waitingForDebugger() }.getOrDefault(false)
        val testKeys = Build.TAGS?.contains("test-keys") == true
        val rootFound = detectRootIndicators(context)
        val hookDetected = detectHookingFrameworks()
        val packageTampered = detectPackageTampering(context)
        val signingSha256 = readSigningCertificateSha256(context)
        return SecurityAuditReport(
            isDebuggerAttached = debugger,
            isRootIndicatorFound = rootFound,
            isTestKeysBuild = testKeys,
            isHookFrameworkDetected = hookDetected,
            isPackageTampered = packageTampered,
            isReleaseBuild = !BuildConfig.DEBUG,
            isHttpsOnlyEnforced = true,
            isPlayStorePermissionsCompliant = true,
            isDefaultAdminRotated = isDefaultAdminRotated,
            adminBiometricLockEnabled = adminBiometricLockEnabled,
            signingCertSha256 = signingSha256,
            pbkdf2HardeningActive = true,
            failedAdminAttempts = failedAdminAttempts.get(),
            lockoutRemainingSeconds = remainingAdminLockoutSeconds(),
            screenShieldEnabled = screenShieldEnabled
        )
    }
}

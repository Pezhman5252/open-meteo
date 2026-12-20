package com.example.ui.util

import android.app.Activity
import android.content.Context
import android.util.Log
import com.farsitel.bazaar.updater.AutoUpdateState
import com.farsitel.bazaar.updater.BazaarAutoUpdater
import com.farsitel.bazaar.updater.BazaarUpdater
import com.farsitel.bazaar.updater.NewVersionState

/**
 * پوشش نازک روی BazaarUpdater SDK (راهنمای رسمی کافه‌بازار:
 * developers.cafebazaar.ir/fa/guidelines/feature/bazaarupdater-sdk).
 *
 * SDK خودش اتصال به سرویس بازار، بررسی نسخه، جریان دانلود/نصب و
 * سازگاری با نسخه‌های قدیمی‌تر بازار را مدیریت می‌کند؛ اینجا فقط
 * سیاست نمایش یادآور و انتخاب عملیات مناسب را داریم.
 */
object BazaarUpdaterManager {

    private const val TAG = "BazaarUpdater"

    const val DAY_MS = 24L * 60L * 60L * 1000L

    /**
     * وضعیت به‌روزرسانی این اپ را از بازار می‌پرسد و فقط وقتی نسخه‌ی
     * جدید واقعاً در دسترس یا دانلودشده باشد، callback را صدا می‌زند.
     * در نبود بازار، خطا یا به‌روز بودن اپ کاملاً بی‌صدا است.
     */
    fun checkForUpdate(
        activity: Activity,
        onUpdateAvailable: (NewVersionState) -> Unit
    ) {
        BazaarUpdater.getNewVersionState(context = activity) { result ->
            when (val state = result.getState()) {
                NewVersionState.NEW_VERSION_AVAILABLE,
                NewVersionState.NEW_VERSION_DOWNLOADED -> onUpdateAvailable(state)
                NewVersionState.NO_NEW_VERSION -> {
                    Log.d(TAG, "Bazaar update check: already up to date")
                }
                NewVersionState.UNKNOWN -> {
                    val error = result.getError()
                    Log.d(TAG, "Bazaar update check: no state (${error?.message ?: "unknown"})")
                }
            }
        }
    }

    /**
     * جریان به‌روزرسانی دستی بازار را باز می‌کند. کاربر بدون خروج از
     * برنامه، صفحه‌ی مودال بازار را برای دانلود و نصب نسخه‌ی جدید می‌بیند.
     */
    fun startUpdate(activity: Activity) {
        runCatching {
            BazaarUpdater.updateApplication(context = activity)
        }.onFailure { error ->
            Log.w(TAG, "Could not open Bazaar update flow", error)
        }
    }

    /**
     * اگر بازار نسخه‌ی جدید را از قبل دانلود کرده باشد (NEW_VERSION_DOWNLOADED)،
     * فقط مرحله‌ی نصب را باز می‌کند. در صورت خطا به جریان عادی به‌روزرسانی
     * بازار برمی‌گردیم تا کاربر بدون بن‌بست بتواند نسخه‌ی جدید را بگیرد.
     */
    fun installDownloadedUpdate(activity: Activity) {
        BazaarUpdater.installDownloadedUpdate(context = activity) { result ->
            val error = result.getError()
            if (error != null) {
                Log.w(TAG, "Could not install downloaded update; falling back to Bazaar update flow", error)
                startUpdate(activity)
            }
        }
    }

    /**
     * وضعیت به‌روزرسانی خودکار کافه‌بازار را برای این اپ می‌پرسد.
     * نتیجه در صورت نصب‌نبودن یا قدیمی‌بودن بازار، NOT_SUPPORTED است.
     */
    fun checkAutoUpdateState(
        context: Context,
        onState: (AutoUpdateState) -> Unit
    ) {
        runCatching {
            BazaarAutoUpdater.getLastAutoUpdateState(context = context) { result ->
                onState(result.getState())
            }
        }.onFailure { error ->
            Log.w(TAG, "Could not check Bazaar auto-update state", error)
            onState(AutoUpdateState.NOT_SUPPORTED)
        }
    }

    /**
     * صفحه‌ی فعال‌سازی به‌روزرسانی خودکار بازار را باز می‌کند. فعال‌سازی
     * نهایی نیاز به تأیید کاربر در کافه‌بازار دارد (نسخه ۲۶.۲.۰+).
     */
    fun enableAutoUpdate(context: Context) {
        runCatching {
            BazaarAutoUpdater.enableAutoUpdate(context = context)
        }.onFailure { error ->
            Log.w(TAG, "Could not open Bazaar auto-update flow", error)
        }
    }

    /**
     * سیاست نمایش یادآور (خالص و تست‌پذیر):
     *  - فقط برای وضعیت‌های دارای نسخه‌ی جدید نمایش داده می‌شود.
     *  - گذار از «موجود» به «دانلودشده» فوراً نمایش داده می‌شود تا کاربر
     *    بتواند نصب را تمام کند.
     *  - در غیر این صورت برای هر وضعیت حداکثر یک بار در روز نمایش داده می‌شود.
     */
    fun shouldShowUpdateReminder(
        candidateState: NewVersionState,
        lastShownState: String,
        lastShownAtMillis: Long,
        nowMillis: Long
    ): Boolean {
        if (candidateState != NewVersionState.NEW_VERSION_AVAILABLE &&
            candidateState != NewVersionState.NEW_VERSION_DOWNLOADED
        ) {
            return false
        }
        if (candidateState == NewVersionState.NEW_VERSION_DOWNLOADED &&
            lastShownState != candidateState.name
        ) {
            return true
        }
        return nowMillis - lastShownAtMillis >= DAY_MS
    }
}

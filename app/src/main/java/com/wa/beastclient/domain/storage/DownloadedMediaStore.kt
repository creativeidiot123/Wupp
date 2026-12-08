package com.wa.beastclient.domain.storage

import android.content.Context
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.data.db.MessageMediaRef
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.stealth.GlobalStealthConfig
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Removes downloaded chat media from the phone while the messages stay, so a file can be
 * downloaded again later. Used by "Delete downloaded media" (#464) and by "Keep media", which
 * clears received photos and videos nobody opened or saved for a while. Phone-only: nothing here talks
 * to WhatsApp.
 */
internal object DownloadedMediaStore {
    private const val TAG = "DownloadedMediaStore"
    private const val PREFS = "wupp_media_keep"
    private const val KEY_GRACE_START_MS = "grace_start_ms"
    private const val KEY_LAST_RUN_MS = "last_run_ms"
    /** Messages the user tapped Save on; "Keep media" never clears them. */
    private const val KEY_KEPT_IDS = "kept_message_ids"
    private const val DAY_MS = 86_400_000L
    /** Cleanup runs at most this often, however many times the service starts. */
    private const val MIN_RUN_GAP_MS = 20 * 60 * 60 * 1000L

    /** Manual delete and the daily cleanup never run over each other. */
    private val mutex = Mutex()

    /** Space used by downloaded media that "Delete downloaded media" would free. */
    suspend fun downloadedBytes(context: Context, dao: WaDao, chatJid: String?): Long = withContext(Dispatchers.IO) {
        val roots = storageRoots(context)
        planDownloadedMediaCleanup(dao.getMessageMediaRefs(), chatJid).files
            .sumOf { path -> ownedFile(roots, path)?.takeIf { it.isFile }?.length() ?: 0L }
    }

    /** Deletes downloaded media for one chat or all of them (null). Returns the bytes freed. */
    suspend fun deleteDownloaded(context: Context, dao: WaDao, chatJid: String?): Long = withContext(Dispatchers.IO) {
        mutex.withLock {
            val refs = dao.getMessageMediaRefs()
            remove(context, dao, refs, planDownloadedMediaCleanup(refs, chatJid), forgetUnowned = true) { _, _ -> true }
        }
    }

    /**
     * Removes received photos and videos older than their chat's "Keep media" time. Does nothing
     * if it already ran in the last 20 hours. Returns the bytes freed.
     */
    suspend fun removeExpiredIfDue(
        context: Context,
        dao: WaDao,
        cfg: GlobalStealthConfig = StealthMatrixManager.config.value,
        nowMs: Long = System.currentTimeMillis()
    ): Long = withContext(Dispatchers.IO) {
        val prefs = AccountManager.getScopedPreferences(context, PREFS)
        val lastRun = prefs.getLong(KEY_LAST_RUN_MS, 0L)
        if (nowMs - lastRun in 0 until MIN_RUN_GAP_MS) return@withContext 0L
        prefs.edit().putLong(KEY_LAST_RUN_MS, nowMs).apply()

        val anyLimit = cfg.keepMediaDays > 0 || cfg.perChatKeepMediaDays.values.any { it > 0 }
        if (!anyLimit) return@withContext 0L
        // The first run starts the clock, so media already on the phone gets a full period too.
        val graceStart = prefs.getLong(KEY_GRACE_START_MS, 0L).takeIf { it > 0L }
            ?: nowMs.also { prefs.edit().putLong(KEY_GRACE_START_MS, it).apply() }

        mutex.withLock {
            val refs = dao.getMessageMediaRefs()
            val seenMtime = HashMap<String, Long>()
            val plan = planExpiredMediaCleanup(
                refs = refs,
                nowMs = nowMs,
                graceStartMs = graceStart,
                keepMsFor = { jid -> StealthMatrixManager.keepMediaMs(jid, cfg) },
                lastTouchedMs = { path -> seenMtime.getOrPut(path) { File(path).lastModified() } },
                keptIds = prefs.getStringSet(KEY_KEPT_IDS, emptySet()).orEmpty()
            )
            // Skip a file that was opened (or downloaded again) since it was picked.
            val freed = remove(context, dao, refs, plan, forgetUnowned = false) { path, file ->
                file.lastModified() == seenMtime[path]
            }
            if (plan.files.isNotEmpty()) {
                AppLogManager.log("INFO", TAG, "Keep media: removed ${plan.files.size} old file(s), freed $freed bytes")
            }
            freed
        }
    }

    /** The user saved this message's photo or video: "Keep media" leaves it on the phone for good. */
    fun markKept(context: Context, messageId: String) {
        if (messageId.isBlank()) return
        synchronized(this) {
            val prefs = AccountManager.getScopedPreferences(context, PREFS)
            val ids = prefs.getStringSet(KEY_KEPT_IDS, emptySet()).orEmpty()
            if (messageId !in ids) prefs.edit().putStringSet(KEY_KEPT_IDS, ids + messageId).apply()
        }
    }

    /**
     * Restarts a file's "Keep media" clock when someone opens it. At most once a day per file,
     * because the image cache keys on the file date and would decode it again.
     */
    fun markOpened(context: Context, path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = ownedFile(storageRoots(context), path) ?: return
            val now = System.currentTimeMillis()
            if (file.isFile && now - file.lastModified() > DAY_MS) file.setLastModified(now)
        }
    }

    /**
     * Deletes [plan]'s files and forgets them on the messages whose file is really gone, so a
     * file that couldn't be deleted keeps showing. [forgetUnowned] also forgets paths outside
     * Wupp's storage without touching them.
     */
    private suspend fun remove(
        context: Context,
        dao: WaDao,
        refs: List<MessageMediaRef>,
        plan: DownloadedMediaCleanupPlan,
        forgetUnowned: Boolean,
        stillRemovable: (path: String, file: File) -> Boolean
    ): Long {
        var freed = 0L
        val gone = HashSet<String>()
        val roots = storageRoots(context)
        plan.files.forEach { path ->
            val file = ownedFile(roots, path)
            when {
                file == null -> if (forgetUnowned) gone += path
                !file.exists() -> gone += path
                stillRemovable(path, file) -> {
                    val size = file.length()
                    if (file.delete()) {
                        freed += size
                        gone += path
                    }
                }
            }
        }
        val planned = plan.messageIds.toHashSet()
        refs.filter { it.id in planned && it.localMediaPath in gone }
            .map { it.id }
            .chunked(500)
            .forEach { dao.clearLocalMediaPaths(it) }
        return freed
    }

    /** Wupp's own storage folders, internal and external. */
    private fun storageRoots(context: Context): List<String> = runCatching {
        listOfNotNull(context.filesDir?.parentFile, context.getExternalFilesDir(null)?.parentFile)
            .map { it.canonicalPath + File.separator }
    }.getOrDefault(emptyList())

    /** [path] as a file, only when it sits inside [roots]; never touch anything else. */
    private fun ownedFile(roots: List<String>, path: String): File? = runCatching {
        File(path).canonicalFile.takeIf { f -> roots.any { f.path.startsWith(it) } }
    }.getOrNull()
}

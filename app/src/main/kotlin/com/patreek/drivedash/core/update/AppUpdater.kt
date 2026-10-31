package com.patreek.drivedash.core.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.getSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

private const val LATEST_RELEASE_URL = "https://api.github.com/repos/patreekp/DriveDash/releases/latest"
private const val UPDATE_FILE_NAME = "DriveDash-update.apk"

data class ReleaseInfo(
    val versionName: String,
    val apkName: String,
    val apkUrl: String,
    val sizeBytes: Long
)

sealed class DownloadProgress {
    data class Running(val downloadedBytes: Long, val totalBytes: Long) : DownloadProgress()
    data class Done(val file: File) : DownloadProgress()
    data class Failed(val reason: Int) : DownloadProgress()
}

/**
 * Aggiornamento dall'ultima release GitHub, senza root: controllo versione, download con
 * DownloadManager (riprende da solo dopo cadute di rete — il Wi-Fi dei head unit economici
 * perde pacchetti e ha latenze di centinaia di ms) e installazione tramite l'installer
 * standard di Android (una conferma dell'utente; da API 26 serve anche il permesso
 * "installa app sconosciute" per DriveDash, richiesto da [install] la prima volta).
 *
 * Gli APK della release sono nominati DriveDash-<versione>-<abi>.apk + "-universal" (vedi
 * .github/workflows/release.yml): qui si sceglie quello per l'ABI del device.
 */
class AppUpdater(private val context: Context) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val updateFile: File
        get() = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), UPDATE_FILE_NAME)

    fun installedVersionName(): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    /** null = GitHub non raggiungibile, o release senza un APK compatibile con questo device. */
    suspend fun fetchLatestRelease(): ReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val json = JSONObject(response.body?.string() ?: return@runCatching null)
                val version = json.getString("tag_name").removePrefix("v")
                val assets = json.getJSONArray("assets")
                val apks = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .filter { it.getString("name").endsWith(".apk") }
                val suffixes = Build.SUPPORTED_ABIS.map { "-$it.apk" } + "-universal.apk"
                val asset = suffixes.firstNotNullOfOrNull { suffix ->
                    apks.firstOrNull { it.getString("name").endsWith(suffix) }
                } ?: return@runCatching null
                ReleaseInfo(
                    versionName = version,
                    apkName = asset.getString("name"),
                    apkUrl = asset.getString("browser_download_url"),
                    sizeBytes = asset.optLong("size")
                )
            }
        }.getOrNull()
    }

    fun isNewer(release: ReleaseInfo): Boolean = compareVersions(release.versionName, installedVersionName()) > 0

    /** Un download precedente della stessa versione già completo (es. l'utente era uscito per
     * concedere il permesso di installazione): si installa direttamente senza riscaricare. */
    fun alreadyDownloaded(release: ReleaseInfo): File? {
        val file = updateFile
        if (!file.exists()) return null
        val info = context.packageManager.getPackageArchiveInfo(file.path, 0) ?: return null
        return file.takeIf { info.packageName == context.packageName && info.versionName == release.versionName }
    }

    /** Avvia il download ed emette l'avanzamento finché non termina. */
    suspend fun download(release: ReleaseInfo, onProgress: (DownloadProgress) -> Unit) {
        val manager = context.getSystemService<DownloadManager>() ?: run {
            onProgress(DownloadProgress.Failed(-1)); return
        }
        updateFile.delete()
        val request = DownloadManager.Request(Uri.parse(release.apkUrl))
            .setTitle("DriveDash ${release.versionName}")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, UPDATE_FILE_NAME)
        val id = manager.enqueue(request)

        while (true) {
            val (status, downloaded, total, reason) = manager.query(DownloadManager.Query().setFilterById(id)).use { c ->
                if (!c.moveToFirst()) { onProgress(DownloadProgress.Failed(-1)); return }
                listOf(
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                )
            }
            when (status.toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    // Verifica minima che il file sia un APK integro di questa app: un download
                    // troncato o una pagina d'errore salvata come .apk finirebbero altrimenti in
                    // un generico "errore di analisi del pacchetto" dell'installer.
                    if (alreadyDownloaded(release) != null) onProgress(DownloadProgress.Done(updateFile))
                    else onProgress(DownloadProgress.Failed(-2))
                    return
                }
                DownloadManager.STATUS_FAILED -> { onProgress(DownloadProgress.Failed(reason.toInt())); return }
                else -> onProgress(DownloadProgress.Running(downloaded, if (total > 0) total else release.sizeBytes))
            }
            delay(1000)
        }
    }

    /** true se l'installer è stato aperto; false se prima serve il permesso "installa app
     * sconosciute" (si apre la relativa schermata: al ritorno l'utente ripremerà il pulsante). */
    fun install(file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        // Da API 24 un file:// passato a un'altra app causa FileUriExposedException.
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        } else {
            Uri.fromFile(file)
        }
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}

/** Confronto numerico per componenti ("0.10.0" > "0.9.3"); parti non numeriche valgono 0. */
internal fun compareVersions(a: String, b: String): Int {
    val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
    val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val diff = pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 }
        if (diff != 0) return diff
    }
    return 0
}

package app.himuse.office

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val notes: String,
                      val downloadUrl: String, val assetName: String,
                      val assetSize: Long)

/** GitHub in-app updater against arybishal/GoMuse releases.
 *  The repo may not exist yet / no release published: every failure is a
 *  silent no-op for the automatic check (manual check reports it). */
object UpdateChecker {
    private const val LATEST_URL =
        "https://api.github.com/repos/arybishal/GoMuse/releases/latest"

    /** Returns (info, error). info == null + error == null means the
     *  latest release is not newer than [currentVersion]. */
    fun check(currentVersion: String): Pair<UpdateInfo?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000; readTimeout = 6000
                setRequestProperty("User-Agent", "GoMuse-Android")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            val code = conn.responseCode
            if (code == 404) return null to tr("Ahile release publish bhako chhaina", "No release published yet")
            if (code != 200) return null to tr("GitHub check bhayena (HTTP $code)", "GitHub check failed (HTTP $code)")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim().removePrefix("v").removePrefix("V")
            if (tag.isBlank()) return null to tr("Release tag bujhina", "Could not read release tag")
            if (compareSemver(tag, currentVersion) <= 0) return null to null
            val assets = json.optJSONArray("assets")
            var apk: JSONObject? = null
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").lowercase().endsWith(".apk")) { apk = a; break }
            }
            if (apk == null) return null to tr("Release v$tag ma APK asset chhaina", "Release v$tag has no APK asset")
            val url = apk.optString("browser_download_url")
            if (!isTrustedDownloadUrl(url)) return null to tr("Download URL trusted chhaina", "Download URL is not trusted")
            UpdateInfo(tag, cleanNotes(json.optString("body")), url,
                apk.optString("name", "GoMuse-v$tag.apk"),
                apk.optLong("size", -1L)) to null
        } catch (e: Exception) {
            null to tr("Update check bhayena — internet check gara (${e.javaClass.simpleName})", "Update check failed — check internet (${e.javaClass.simpleName})")
        } finally {
            conn?.disconnect()
        }
    }

    /** Only GitHub-hosted release assets of this repo are accepted. The
     *  asset URL comes from the repo's own latest-release API response;
     *  Android's installer additionally enforces same package + signer. */
    fun isTrustedDownloadUrl(url: String): Boolean = try {
        val u = URL(url)
        val host = u.host.lowercase()
        u.protocol == "https" && (host == "github.com" ||
            host.endsWith(".githubusercontent.com")) &&
            (host != "github.com" || u.path.startsWith("/arybishal/GoMuse/"))
    } catch (_: Exception) { false }

    fun compareSemver(a: String, b: String): Int {
        fun parts(v: String) = v.substringBefore("-").split(".")
            .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a); val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** Markdown release notes -> plain feature lines for the update card. */
    fun cleanNotes(body: String): String {
        val lines = body.lines().map { raw ->
            var l = raw.trim()
            l = l.replace(Regex("^#{1,6}\\s*"), "")
            l = l.replace(Regex("^[-*+]\\s+"), "• ")
            l = l.replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            l = l.replace(Regex("\\[(.+?)]\\(.+?\\)"), "$1")
            l.replace("`", "").trim()
        }.filter { it.isNotBlank() }
        val bullets = lines.filter { it.startsWith("•") }
        val chosen = if (bullets.isNotEmpty()) bullets else lines
        return chosen.take(14).joinToString("\n")
            .ifBlank { "• Naya version ma improvements chhan." }
    }

    /** Download the APK to [dest]; progress 0..100 (-1 = unknown size).
     *  Returns an error message, or null on success (size verified > 0,
     *  and against the release asset size when GitHub reported it). */
    fun download(info: UpdateInfo, dest: File, onProgress: (Int) -> Unit): String? {
        var conn: HttpURLConnection? = null
        return try {
            dest.parentFile?.mkdirs()
            conn = (URL(info.downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000; readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "GoMuse-Android")
            }
            if (conn.responseCode != 200)
                return tr("Download bhayena (HTTP ${conn.responseCode}) — feri try gara", "Download failed (HTTP ${conn.responseCode}) — try again")
            val total = if (info.assetSize > 0) info.assetSize else conn.contentLengthLong
            var done = 0L; var lastPct = -2
            conn.inputStream.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else -1
                        if (pct != lastPct) { lastPct = pct; onProgress(pct) }
                    }
                }
            }
            when {
                done <= 0L || !dest.exists() || dest.length() <= 0L ->
                    tr("Download khali bhayo — feri try gara", "Download was empty — try again")
                info.assetSize > 0 && dest.length() != info.assetSize ->
                    tr("Download adha bhayo (${dest.length()}/${info.assetSize} bytes) — feri try gara", "Download incomplete (${dest.length()}/${info.assetSize} bytes) — try again")
                else -> null
            }
        } catch (e: Exception) {
            tr("Download bhayena — internet check garera feri try gara (${e.javaClass.simpleName})", "Download failed — check internet and try again (${e.javaClass.simpleName})")
        } finally {
            conn?.disconnect()
        }
    }
}

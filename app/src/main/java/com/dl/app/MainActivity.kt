package com.dl.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {

    private val BG = Color.parseColor("#0E1014")
    private val CARD = Color.parseColor("#181B22")
    private val FIELD = Color.parseColor("#232733")
    private val ACCENT = Color.parseColor("#4F8CFF")
    private val MUTED = Color.parseColor("#9AA3B2")
    private val DANGER = Color.parseColor("#FF5C5C")

    private lateinit var urlInput: EditText
    private lateinit var btnDownload: Button
    private lateinit var btnCancel: Button
    private lateinit var btnUpdate: Button
    private lateinit var progress: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var logText: TextView

    private val modeChips = ArrayList<TextView>()
    private val qualityChips = ArrayList<TextView>()
    private val qualities = arrayOf("Terbaik", "1080p", "720p", "480p", "360p")
    private val heights = intArrayOf(0, 1080, 720, 480, 360)
    private var audioMode = false
    private var qualityIdx = 0

    @Volatile private var ready = false
    @Volatile private var busy = false
    @Volatile private var cancelled = false
    private val processId = "dl-process"

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun ui(block: () -> Unit) = runOnUiThread { block() }

    private fun rounded(color: Int, r: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(r).toFloat()
        }

    private fun makeButton(label: String, fill: Int, textColor: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 15f
            setTextColor(textColor)
            background = rounded(fill, 14)
            stateListAnimator = null
            minHeight = dp(50)
            minimumHeight = dp(50)
            setOnClickListener { onClick() }
        }

    private fun makeChip(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener { onClick() }
        }

    private fun styleChip(tv: TextView, selected: Boolean) {
        tv.background = rounded(if (selected) ACCENT else FIELD, 20)
        tv.setTextColor(if (selected) Color.WHITE else MUTED)
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(MUTED)
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 20)
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun LinearLayout.addV(v: View, top: Int = 0) {
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(top)
        addView(v, lp)
    }

    private fun selectMode(audio: Boolean) {
        audioMode = audio
        styleChip(modeChips[0], !audio)
        styleChip(modeChips[1], audio)
    }

    private fun selectQuality(i: Int) {
        qualityIdx = i
        qualityChips.forEachIndexed { idx, c -> styleChip(c, idx == i) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(16), dp(28), dp(16), dp(28))
        }

        root.addV(TextView(this).apply {
            text = "Video Downloader"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        root.addV(TextView(this).apply {
            text = "YouTube, PH, dan ribuan situs lain"
            textSize = 14f
            setTextColor(MUTED)
        }, 2)

        // Kartu link
        val c1 = card()
        c1.addV(label("Link video"))
        urlInput = EditText(this).apply {
            hint = "Tempel link di sini"
            setHintTextColor(Color.parseColor("#5C6573"))
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 3
            background = rounded(FIELD, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        c1.addV(urlInput, 8)
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bPaste = makeButton("Tempel", FIELD, Color.WHITE) { pasteFromClipboard() }
        val bClear = makeButton("Hapus", FIELD, Color.WHITE) { urlInput.setText("") }
        row1.addView(bPaste, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row1.addView(bClear, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        c1.addV(row1, 10)
        root.addV(c1, 20)

        // Kartu format
        val c2 = card()
        c2.addV(label("Format"))
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chipVideo = makeChip("Video (MP4)") { selectMode(false) }
        val chipAudio = makeChip("Audio (MP3)") { selectMode(true) }
        modeChips.add(chipVideo); modeChips.add(chipAudio)
        modeRow.addView(chipVideo, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        modeRow.addView(chipAudio)
        c2.addV(modeRow, 8)

        c2.addV(label("Kualitas video maksimum"), 14)
        val qRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qualities.forEachIndexed { i, q ->
            val chip = makeChip(q) { selectQuality(i) }
            qualityChips.add(chip)
            qRow.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        }
        val hs = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(qRow)
        }
        c2.addV(hs, 8)
        root.addV(c2, 12)
        selectMode(false)
        selectQuality(0)

        // Tombol utama
        btnDownload = makeButton("Download", ACCENT, Color.WHITE) { startDownload() }
        root.addV(btnDownload, 16)
        btnCancel = makeButton("Batal", Color.parseColor("#3A1F22"), DANGER) { cancelDownload() }
        btnCancel.isEnabled = false
        btnCancel.alpha = 0.4f
        root.addV(btnCancel, 8)

        // Kartu status
        val c3 = card()
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(FIELD)
        }
        c3.addV(progress)
        statusText = TextView(this).apply {
            text = "Menyiapkan mesin download..."
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        c3.addV(statusText, 10)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnUpdate = makeButton("Update mesin", FIELD, Color.WHITE) { updateEngine() }
        val bCopy = makeButton("Salin log", FIELD, Color.WHITE) { copyLog() }
        row2.addView(btnUpdate, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        row2.addView(bCopy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
        c3.addV(row2, 14)

        logText = TextView(this).apply {
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setTextColor(MUTED)
        }
        c3.addV(logText, 12)
        root.addV(c3, 12)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(BG)
            addView(root)
        })

        if (intent?.action == Intent.ACTION_SEND) {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val m = Regex("https?://\\S+").find(shared)
            urlInput.setText(m?.value ?: shared)
        }

        Thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                ready = true
                ui { statusText.text = "Siap. Tempel link lalu tekan Download." }
            } catch (e: Exception) {
                ui { statusText.text = "Gagal menyiapkan mesin: ${e.message}" }
            }
        }.start()
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        if (text.isEmpty()) {
            Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show()
            return
        }
        val m = Regex("https?://\\S+").find(text)
        urlInput.setText(m?.value ?: text)
    }

    private fun copyLog() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("log", logText.text.toString()))
        Toast.makeText(this, "Log disalin", Toast.LENGTH_SHORT).show()
    }

    private fun setBusy(b: Boolean) {
        busy = b
        btnDownload.isEnabled = !b
        btnDownload.alpha = if (b) 0.4f else 1f
        btnUpdate.isEnabled = !b
        btnUpdate.alpha = if (b) 0.4f else 1f
        btnCancel.isEnabled = b
        btnCancel.alpha = if (b) 1f else 0.4f
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        val next = logText.text.toString() + line.trim() + "\n"
        logText.text = if (next.length > 6000) next.takeLast(6000) else next
    }

    private fun buildRequest(url: String, audioOnly: Boolean, h: Int, tmp: File, attempt: Int): YoutubeDLRequest {
        val req = YoutubeDLRequest(url)
        req.addOption("--no-playlist")
        req.addOption("--no-mtime")
        req.addOption("--restrict-filenames")
        req.addOption("--newline")
        req.addOption("--force-ipv4")
        req.addOption("--socket-timeout", "30")
        req.addOption("--retries", "10")
        req.addOption("--fragment-retries", "10")
        req.addOption("-v")
        req.addOption("-o", tmp.absolutePath + "/%(title).80s.%(ext)s")

        val cap = if (h > 0) "[height<=$h]" else ""
        if (audioOnly) {
            req.addOption("-x")
            req.addOption("--audio-format", "mp3")
            req.addOption("--audio-quality", "0")
        } else if (attempt == 1) {
            req.addOption("--concurrent-fragments", "4")
            req.addOption("-f", "bv*$cap[ext=mp4]+ba[ext=m4a]/b$cap[ext=mp4]/bv*$cap+ba/b$cap/b")
            req.addOption("--merge-output-format", "mp4")
        } else {
            req.addOption("-f", "b$cap/b")
        }
        if (attempt >= 3) {
            req.addOption("--downloader", "ffmpeg")
        }
        return req
    }

    private fun runWithRetries(url: String, audioOnly: Boolean, h: Int, tmp: File) {
        val total = 3
        var lastError: Exception? = null
        for (attempt in 1..total) {
            if (cancelled) break
            tmp.listFiles()?.forEach { it.delete() }
            val seen = AtomicBoolean(false)
            val timedOut = AtomicBoolean(false)
            val done = AtomicBoolean(false)
            ui {
                progress.progress = 0
                statusText.text = "Percobaan $attempt dari $total..."
                appendLog("--- percobaan $attempt ---")
            }
            val watchdog = Thread {
                try {
                    Thread.sleep(45000)
                } catch (e: InterruptedException) {
                    return@Thread
                }
                if (!seen.get() && !done.get()) {
                    timedOut.set(true)
                    try {
                        YoutubeDL.getInstance().destroyProcessById(processId)
                    } catch (_: Exception) {
                    }
                }
            }
            watchdog.start()
            try {
                val req = buildRequest(url, audioOnly, h, tmp, attempt)
                YoutubeDL.getInstance().execute(req, processId) { p, _, line ->
                    if (line.startsWith("[download]") || line.contains("time=")) seen.set(true)
                    ui {
                        if (p >= 0f) progress.progress = p.toInt().coerceIn(0, 100)
                        if (line.startsWith("[download]")) {
                            statusText.text = line.trim()
                        } else {
                            statusText.text = "Percobaan $attempt dari $total: memproses..."
                            appendLog(line)
                        }
                    }
                }
                done.set(true)
                watchdog.interrupt()
                return
            } catch (e: Exception) {
                done.set(true)
                watchdog.interrupt()
                if (cancelled) throw e
                lastError = e
                val msg = e.message.orEmpty()
                ui { appendLog("ERROR: " + msg.takeLast(700)) }
            }
        }
        throw lastError ?: RuntimeException("Dibatalkan")
    }

    private fun startDownload() {
        val url = urlInput.text.toString().trim()
        if (url.isEmpty()) {
            Toast.makeText(this, "Isi link dulu", Toast.LENGTH_SHORT).show()
            return
        }
        if (!ready) {
            Toast.makeText(this, "Mesin belum siap, tunggu sebentar", Toast.LENGTH_SHORT).show()
            return
        }
        if (busy) return

        val audioOnly = audioMode
        val h = heights[qualityIdx]

        cancelled = false
        setBusy(true)
        progress.progress = 0
        logText.text = ""
        statusText.text = "Memulai..."

        Thread {
            val tmp = File(cacheDir, "dl_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                runWithRetries(url, audioOnly, h, tmp)

                ui { statusText.text = "Menyimpan ke folder Download..." }
                val files = tmp.listFiles()?.filter {
                    it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl")
                } ?: emptyList()
                if (files.isEmpty()) throw RuntimeException("Tidak ada file hasil download")

                val saved = ArrayList<String>()
                for (f in files) {
                    if (saveToDownloads(f)) saved.add(f.name)
                }
                ui {
                    progress.progress = 100
                    statusText.text = "Selesai! Tersimpan di Download/Downloader:\n" + saved.joinToString("\n")
                    setBusy(false)
                }
            } catch (e: Exception) {
                ui {
                    statusText.text = if (cancelled) "Dibatalkan." else "Gagal. Tekan Salin log lalu kirim ke Claude."
                    setBusy(false)
                }
            } finally {
                tmp.deleteRecursively()
            }
        }.start()
    }

    private fun saveToDownloads(f: File): Boolean {
        val ext = f.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Downloader")
        }
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return false
        contentResolver.openOutputStream(uri)?.use { out ->
            f.inputStream().use { it.copyTo(out) }
        } ?: return false
        return true
    }

    private fun cancelDownload() {
        cancelled = true
        Thread {
            try {
                YoutubeDL.getInstance().destroyProcessById(processId)
            } catch (_: Exception) {
            }
        }.start()
        statusText.text = "Membatalkan..."
    }

    private fun updateEngine() {
        if (!ready || busy) return
        setBusy(true)
        btnCancel.isEnabled = false
        statusText.text = "Mengupdate yt-dlp..."
        Thread {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(application)
                ui {
                    statusText.text = "Update selesai."
                    setBusy(false)
                }
            } catch (e: Exception) {
                ui {
                    statusText.text = "Update gagal: ${e.message}"
                    setBusy(false)
                }
            }
        }.start()
    }
}

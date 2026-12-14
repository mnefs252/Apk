package com.dl.app

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {

    private val BLACK = Color.parseColor("#111111")
    private val CREAM = Color.parseColor("#FFF3D6")
    private val YELLOW = Color.parseColor("#FFD93D")
    private val PINK = Color.parseColor("#FF8FB8")
    private val BLUE = Color.parseColor("#74C0FC")
    private val SKY = Color.parseColor("#A5D8FF")
    private val ROSE = Color.parseColor("#FFC9DE")
    private val GREEN = Color.parseColor("#5DEB7A")
    private val RED = Color.parseColor("#FF5C5C")
    private val ORANGE = Color.parseColor("#FF9F43")
    private val WHITE = Color.WHITE
    private val HEAVY: Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)

    private class NeoBtn(val root: FrameLayout, val btn: Button)

    private lateinit var urlInput: EditText
    private lateinit var dlBtn: NeoBtn
    private lateinit var cancelBtn: NeoBtn
    private lateinit var updateBtn: NeoBtn
    private lateinit var statusText: TextView
    private lateinit var statusCard: LinearLayout
    private lateinit var statusBg: GradientDrawable
    private lateinit var logText: TextView
    private lateinit var barFill: View
    private lateinit var barLabel: TextView
    private lateinit var titleTag: View

    private val pulse by lazy {
        ObjectAnimator.ofFloat(barFill, "alpha", 1f, 0.55f).apply {
            duration = 500
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        }
    }

    private val modeChips = ArrayList<TextView>()
    private val qualityChips = ArrayList<TextView>()
    private val blocks = ArrayList<View>()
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

    // ---------- gaya neobrutalism ----------
    private fun box(fill: Int, r: Int, stroke: Boolean = true): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(r).toFloat()
            if (stroke) setStroke(dp(3), BLACK)
        }

    private fun shadowWrap(
        content: View,
        matchWidth: Boolean = true,
        off: Int = 5,
        shadowColor: Int = BLACK,
        radius: Int = 10
    ): FrameLayout {
        val c = FrameLayout(this)
        val sh = View(this).apply { background = box(shadowColor, radius, false) }
        c.addView(
            sh,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                leftMargin = dp(off)
                topMargin = dp(off)
            }
        )
        val w = if (matchWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
        c.addView(
            content,
            FrameLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(off)
                bottomMargin = dp(off)
            }
        )
        return c
    }

    private fun pressable(v: View, off: Int = 5) {
        v.setOnTouchListener { view, ev ->
            if (view.isEnabled) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN ->
                        view.animate().translationX(dp(off).toFloat()).translationY(dp(off).toFloat())
                            .setDuration(60).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.animate().translationX(0f).translationY(0f)
                            .setDuration(160).setInterpolator(OvershootInterpolator(2f)).start()
                }
            }
            false
        }
    }

    private fun neoButton(label: String, fill: Int, onClick: () -> Unit): NeoBtn {
        val b = Button(this).apply {
            text = label
            isAllCaps = true
            textSize = 15f
            typeface = HEAVY
            setTextColor(BLACK)
            background = box(fill, 10)
            stateListAnimator = null
            minHeight = dp(52)
            minimumHeight = dp(52)
            setOnClickListener { onClick() }
        }
        pressable(b)
        return NeoBtn(shadowWrap(b), b)
    }

    private fun makeChip(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 13f
            typeface = HEAVY
            gravity = Gravity.CENTER
            setTextColor(BLACK)
            setPadding(dp(14), dp(9), dp(14), dp(9))
            setOnClickListener { onClick() }
            pressable(this, 4)
        }

    private fun styleChip(tv: TextView, selected: Boolean) {
        tv.background = box(if (selected) YELLOW else WHITE, 8)
    }

    private fun popChip(tv: TextView) {
        tv.animate().scaleX(1.15f).scaleY(1.15f).setDuration(90).withEndAction {
            tv.animate().scaleX(1f).scaleY(1f).setDuration(160)
                .setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 12f
        typeface = HEAVY
        letterSpacing = 0.1f
        setTextColor(BLACK)
    }

    private fun card(fill: Int): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = box(fill, 12)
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

    private fun addBlock(root: LinearLayout, v: View, top: Int) {
        root.addV(v, top)
        blocks.add(v)
    }

    private fun selectMode(audio: Boolean, animate: Boolean = true) {
        audioMode = audio
        styleChip(modeChips[0], !audio)
        styleChip(modeChips[1], audio)
        if (animate) popChip(modeChips[if (audio) 1 else 0])
    }

    private fun selectQuality(i: Int, animate: Boolean = true) {
        qualityIdx = i
        qualityChips.forEachIndexed { idx, c -> styleChip(c, idx == i) }
        if (animate) popChip(qualityChips[i])
    }

    private fun updateProgress(p: Int) {
        val v = p.coerceIn(0, 100)
        barFill.animate().scaleX(v / 100f).setDuration(250).start()
        barLabel.text = "$v%"
    }

    private fun flashStatus(color: Int, shake: Boolean) {
        statusBg.setColor(color)
        statusCard.invalidate()
        if (shake) {
            ObjectAnimator.ofFloat(
                statusCard, "translationX",
                0f, -dp(10).toFloat(), dp(10).toFloat(), -dp(7).toFloat(), dp(7).toFloat(), 0f
            ).setDuration(400).start()
        } else {
            statusCard.animate().scaleX(1.04f).scaleY(1.04f).setDuration(120).withEndAction {
                statusCard.animate().scaleX(1f).scaleY(1f).setDuration(180)
                    .setInterpolator(OvershootInterpolator(3f)).start()
            }.start()
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = CREAM
        window.navigationBarColor = CREAM
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(CREAM)
            setPadding(dp(18), dp(30), dp(18), dp(32))
        }

        // Judul (stiker miring)
        val title = TextView(this).apply {
            text = "DOWNX"
            textSize = 36f
            typeface = HEAVY
            setTextColor(BLACK)
            background = box(YELLOW, 8)
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        val titleWrap = shadowWrap(title, false, 6, BLACK, 8)
        titleTag = titleWrap
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        titleRow.addView(titleWrap)
        addBlock(root, titleRow, 0)
        addBlock(root, TextView(this).apply {
            text = "YOUTUBE  •  PH  •  RIBUAN SITUS LAIN"
            textSize = 12f
            typeface = HEAVY
            letterSpacing = 0.08f
            setTextColor(BLACK)
        }, 14)

        // Kartu link
        val c1 = card(SKY)
        c1.addV(label("LINK VIDEO"))
        urlInput = EditText(this).apply {
            hint = "Tempel link di sini"
            setHintTextColor(Color.parseColor("#6B6B6B"))
            setTextColor(BLACK)
            typeface = Typeface.DEFAULT_BOLD
            textSize = 15f
            maxLines = 3
            background = box(WHITE, 8)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        c1.addV(urlInput, 8)
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bPaste = neoButton("Tempel", YELLOW) { pasteFromClipboard() }
        val bClear = neoButton("Hapus", WHITE) { urlInput.setText("") }
        row1.addView(bPaste.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        row1.addView(bClear.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        c1.addV(row1, 14)
        addBlock(root, shadowWrap(c1, true, 6, BLACK, 12), 22)

        // Kartu format
        val c2 = card(ROSE)
        c2.addV(label("FORMAT"))
        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val chipVideo = makeChip("VIDEO MP4") { selectMode(false) }
        val chipAudio = makeChip("AUDIO MP3") { selectMode(true) }
        modeChips.add(chipVideo)
        modeChips.add(chipAudio)
        modeRow.addView(
            shadowWrap(chipVideo, false, 4, BLACK, 8),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(10) }
        )
        modeRow.addView(shadowWrap(chipAudio, false, 4, BLACK, 8))
        c2.addV(modeRow, 10)

        c2.addV(label("KUALITAS MAKSIMUM"), 16)
        val qRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        qualities.forEachIndexed { i, q ->
            val chip = makeChip(q.uppercase()) { selectQuality(i) }
            qualityChips.add(chip)
            qRow.addView(
                shadowWrap(chip, false, 4, BLACK, 8),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(10) }
            )
        }
        c2.addV(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(qRow)
        }, 10)
        addBlock(root, shadowWrap(c2, true, 6, BLACK, 12), 18)
        selectMode(false, false)
        selectQuality(0, false)

        // Tombol utama
        dlBtn = neoButton("Download", GREEN) { startDownload() }
        dlBtn.btn.textSize = 18f
        addBlock(root, dlBtn.root, 22)
        cancelBtn = neoButton("Batal", RED) { cancelDownload() }
        cancelBtn.btn.isEnabled = false
        cancelBtn.root.alpha = 0.4f
        addBlock(root, cancelBtn.root, 6)

        // Kartu status
        statusCard = card(WHITE)
        statusBg = box(WHITE, 12)
        statusCard.background = statusBg

        val barBox = FrameLayout(this).apply {
            background = box(WHITE, 8)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        barFill = View(this).apply {
            background = box(ORANGE, 4, false)
            pivotX = 0f
            scaleX = 0f
        }
        barBox.addView(barFill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26)))
        barLabel = TextView(this).apply {
            text = "0%"
            textSize = 13f
            typeface = HEAVY
            gravity = Gravity.CENTER
            setTextColor(BLACK)
        }
        barBox.addView(barLabel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(26)))
        statusCard.addV(barBox)

        statusText = TextView(this).apply {
            text = "Menyiapkan mesin download..."
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BLACK)
        }
        statusCard.addV(statusText, 12)

        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        updateBtn = neoButton("Update mesin", ORANGE) { updateEngine() }
        val bCopy = neoButton("Salin log", BLUE) { copyLog() }
        row2.addView(updateBtn.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        row2.addView(bCopy.root, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusCard.addV(row2, 14)
        addBlock(root, shadowWrap(statusCard, true, 6, BLACK, 12), 22)

        // Log ala terminal
        logText = TextView(this).apply {
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setTextColor(Color.parseColor("#7CFF8A"))
            background = box(Color.parseColor("#1B1B1B"), 12)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            text = "> log akan muncul di sini"
        }
        addBlock(root, shadowWrap(logText, true, 6, PINK, 12), 22)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(CREAM)
            addView(root)
        })

        // Animasi masuk berurutan
        blocks.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = dp(50).toFloat()
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(i * 70L).setDuration(450)
                .setInterpolator(OvershootInterpolator(1.1f)).start()
        }
        // Stiker judul goyang pelan
        titleTag.rotation = -2f
        ObjectAnimator.ofFloat(titleTag, "rotation", -2.5f, 2.5f).apply {
            duration = 1600
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            startDelay = 600
        }.start()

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
        dlBtn.btn.isEnabled = !b
        dlBtn.root.alpha = if (b) 0.5f else 1f
        dlBtn.btn.text = if (b) "MENGUNDUH..." else "DOWNLOAD"
        updateBtn.btn.isEnabled = !b
        updateBtn.root.alpha = if (b) 0.5f else 1f
        cancelBtn.btn.isEnabled = b
        cancelBtn.root.alpha = if (b) 1f else 0.4f
        if (b) {
            pulse.start()
        } else {
            pulse.cancel()
            barFill.alpha = 1f
        }
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        var cur = logText.text.toString()
        if (cur.startsWith("> log akan")) cur = ""
        val next = cur + line.trim() + "\n"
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
        req.addOption("--retries", "2")
        req.addOption("--fragment-retries", "3")
        req.addOption("--extractor-retries", "1")
        if (url.contains("pornhub")) req.addOption("--add-header", "Referer:https://www.pornhub.com/")
        req.addOption("-o", tmp.absolutePath + "/%(title).80s.%(ext)s")

        val cap = if (h > 0) "[height<=$h]" else ""
        if (audioOnly) {
            req.addOption("-x")
            req.addOption("--audio-format", "mp3")
            req.addOption("--audio-quality", "0")
        } else if (attempt == 1) {
            req.addOption("-f", "bv*$cap[ext=mp4]+ba[ext=m4a]/b$cap[ext=mp4]/bv*$cap+ba/b$cap/b")
            req.addOption("--merge-output-format", "mp4")
        } else {
            req.addOption("-f", "b$cap/b")
        }
        if (attempt >= 3) {
            req.addOption("--downloader", "ffmpeg")
        } else {
            req.addOption("--concurrent-fragments", "16")
            req.addOption("--buffer-size", "256K")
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
                updateProgress(0)
                statusText.text = "Percobaan $attempt dari $total..."
                appendLog("--- percobaan $attempt ---")
            }
            val watchdog = Thread {
                try {
                    Thread.sleep(600000)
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
                        if (p >= 0f) updateProgress(p.toInt())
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
        updateProgress(0)
        logText.text = ""
        statusText.text = "Memulai..."
        flashStatus(WHITE, false)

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
                    updateProgress(100)
                    statusText.text = "SELESAI! Tersimpan di Download/Downloader:\n" + saved.joinToString("\n")
                    setBusy(false)
                    flashStatus(GREEN, false)
                }
            } catch (e: Exception) {
                ui {
                    statusText.text = if (cancelled) "Dibatalkan." else "Gagal: " + e.message.orEmpty().trim().lines().lastOrNull().orEmpty().take(200)
                    setBusy(false)
                    flashStatus(if (cancelled) YELLOW else PINK, !cancelled)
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
        cancelBtn.btn.isEnabled = false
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

package com.dl.app

import android.app.Activity
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

class MainActivity : Activity() {

    private lateinit var urlInput: EditText
    private lateinit var radioVideo: RadioButton
    private lateinit var radioAudio: RadioButton
    private lateinit var qualitySpinner: Spinner
    private lateinit var btnDownload: Button
    private lateinit var btnCancel: Button
    private lateinit var btnUpdate: Button
    private lateinit var progress: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var logText: TextView

    @Volatile private var ready = false
    @Volatile private var busy = false
    private val processId = "dl-process"
    private val qualities = arrayOf("Terbaik", "1080p", "720p", "480p", "360p")
    private val heights = intArrayOf(0, 1080, 720, 480, 360)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun ui(block: () -> Unit) = runOnUiThread { block() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        fun add(v: View, topMargin: Int = 8) {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = dp(topMargin)
            root.addView(v, lp)
        }

        add(TextView(this).apply {
            text = "Video Downloader"
            textSize = 24f
            setTextColor(Color.BLACK)
        }, 24)

        urlInput = EditText(this).apply {
            hint = "Tempel link video di sini"
            maxLines = 3
        }
        add(urlInput, 16)

        add(Button(this).apply {
            text = "Tempel dari clipboard"
            setOnClickListener { pasteFromClipboard() }
        })

        radioVideo = RadioButton(this).apply {
            text = "Video (MP4)"
            id = View.generateViewId()
        }
        radioAudio = RadioButton(this).apply {
            text = "Audio (MP3)"
            id = View.generateViewId()
        }
        val modeGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(radioVideo)
            addView(radioAudio)
        }
        add(modeGroup)
        radioVideo.isChecked = true

        qualitySpinner = Spinner(this).apply {
            adapter = object : ArrayAdapter<String>(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                qualities
            ) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val v = super.getView(position, convertView, parent)
                    (v as? TextView)?.setTextColor(Color.BLACK)
                    return v
                }
                override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val v = super.getDropDownView(position, convertView, parent)
                    (v as? TextView)?.setTextColor(Color.BLACK)
                    return v
                }
            }
        }
        add(TextView(this).apply { text = "Kualitas video maksimum:" }, 8)
        add(qualitySpinner, 0)

        btnDownload = Button(this).apply {
            text = "Download"
            setOnClickListener { startDownload() }
        }
        add(btnDownload, 16)

        btnCancel = Button(this).apply {
            text = "Batal"
            isEnabled = false
            setOnClickListener { cancelDownload() }
        }
        add(btnCancel)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
        }
        add(progress, 16)

        statusText = TextView(this).apply {
            text = "Menyiapkan mesin download..."
            setTextColor(Color.DKGRAY)
        }
        add(statusText)

        btnUpdate = Button(this).apply {
            text = "Update mesin (yt-dlp)"
            setOnClickListener { updateEngine() }
        }
        add(btnUpdate, 16)

        logText = TextView(this).apply {
            textSize = 11f
            setTextIsSelectable(true)
            setTextColor(Color.GRAY)
        }
        add(logText)

        setContentView(ScrollView(this).apply { addView(root) })

        // Link dari tombol Share di aplikasi lain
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

    private fun setBusy(b: Boolean) {
        busy = b
        btnDownload.isEnabled = !b
        btnUpdate.isEnabled = !b
        btnCancel.isEnabled = b
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        val cur = logText.text.toString()
        val next = (cur + line.trim() + "\n")
        logText.text = if (next.length > 4000) next.takeLast(4000) else next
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

        val audioOnly = radioAudio.isChecked
        val h = heights[qualitySpinner.selectedItemPosition]

        setBusy(true)
        progress.progress = 0
        logText.text = ""
        statusText.text = "Memulai..."

        Thread {
            val tmp = File(cacheDir, "dl_${System.currentTimeMillis()}").apply { mkdirs() }
            try {
                val req = YoutubeDLRequest(url)
                req.addOption("--no-playlist")
                req.addOption("--no-mtime")
                req.addOption("--restrict-filenames")
                req.addOption("--concurrent-fragments", "4")
                req.addOption("--socket-timeout", "30")
                req.addOption("--retries", "10")
                req.addOption("--fragment-retries", "10")
                req.addOption("--newline")
                req.addOption("-o", tmp.absolutePath + "/%(title).80s.%(ext)s")

                if (audioOnly) {
                    req.addOption("-x")
                    req.addOption("--audio-format", "mp3")
                    req.addOption("--audio-quality", "0")
                } else {
                    val cap = if (h > 0) "[height<=$h]" else ""
                    val fmt = "bv*$cap[ext=mp4]+ba[ext=m4a]/b$cap[ext=mp4]/bv*$cap+ba/b$cap/b"
                    req.addOption("-f", fmt)
                    req.addOption("--merge-output-format", "mp4")
                }

                YoutubeDL.getInstance().execute(req, processId) { p, eta, line ->
                    ui {
                        if (p >= 0f) progress.progress = p.toInt().coerceIn(0, 100)
                        if (line.startsWith("[download]")) {
                            statusText.text = line.trim()
                        } else {
                            statusText.text = "Memproses..."
                            appendLog(line)
                        }
                    }
                }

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
                    statusText.text = "Gagal: ${e.message?.take(300)}"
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

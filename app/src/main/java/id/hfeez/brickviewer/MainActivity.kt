package id.hfeez.brickviewer

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import net.lingala.zip4j.ZipFile
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.URL
import java.util.zip.ZipInputStream

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private val ldrawDir by lazy { File(filesDir, "ldraw") }

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openIo(uri)
    }

    private val pickZip = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importLib(uri)
    }

    @Volatile private var busy = false

    inner class Bridge {
        @JavascriptInterface
        fun openFile() {
            if (!libReady()) { toast("Parts library not installed"); return }
            runOnUiThread { pick.launch(arrayOf("*/*")) }
        }

        @JavascriptInterface
        fun downloadLib() { downloadLibrary() }

        @JavascriptInterface
        fun openRemote(url: String, name: String) { openRemoteIo(url, name) }

        @JavascriptInterface
        fun importLib() { runOnUiThread { pickZip.launch(arrayOf("*/*")) } }

        @JavascriptInterface
        fun rotate() {
            runOnUiThread {
                val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                requestedOrientation = if (land) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ldrawDir.mkdirs()
        WebView.setWebContentsDebuggingEnabled(true)
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/ldraw/", WebViewAssetLoader.InternalStoragePathHandler(this, ldrawDir))
            .build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)
                    ?: if (request.url.host == "appassets.androidplatform.net")
                        WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    else null

            override fun onPageFinished(view: WebView?, url: String?) { checkWebView(); js("setLib(${libReady()})") }
        }
        web.addJavascriptInterface(Bridge(), "Android")
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
        setContentView(web)
        applyMode()
    }

    // Landscape = fullscreen + screen stays on. Portrait = normal system bars.
    private fun applyMode() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (land) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyMode()
    }

    // Old system WebView (some Huawei devices) may be too old for the viewer
    private fun checkWebView() {
        if (Build.VERSION.SDK_INT < 26) return
        val major = WebView.getCurrentWebViewPackage()?.versionName?.substringBefore('.')?.toIntOrNull() ?: return
        if (major < 80) toast("WebView v$major is old. Please update Android System WebView / browser for best results.")
    }

    private fun js(code: String) = runOnUiThread { web.evaluateJavascript(code, null) }
    private fun status(msg: String, err: Boolean = false) =
        js("status(" + JSONObject.quote(msg) + (if (err) ",'err'" else "") + ")")
    private fun toast(msg: String) = js("toast(" + JSONObject.quote(msg) + ")")

    private fun processIo(tmp: File) {
        val zip = ZipFile(tmp, "soho0909".toCharArray())
        val h = zip.getFileHeader("model.ldr") ?: zip.getFileHeader("modelv2.ldr")
            ?: throw Exception("model.ldr not found in .io file")
        val bytes = zip.getInputStream(h).use { it.readBytes() }
        File(ldrawDir, "_model.ldr").writeBytes(bytes)
        js("loadModel()")
    }

    // Download a .io from the teacher's GitHub repo, then open it like a local file
    private fun openRemoteIo(url: String, name: String) {
        if (!url.startsWith("https://raw.githubusercontent.com/")) { status("Invalid model URL", true); return }
        if (!libReady()) { status("Parts library not installed", true); return }
        if (busy) return
        busy = true
        Thread {
            try {
                status("Downloading $name…")
                val conn = URL(url).openConnection()
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                val total = conn.contentLengthLong
                val tmp = File(cacheDir, "model.io")
                val buf = ByteArray(32 * 1024)
                var read = 0L
                var last = -1
                conn.getInputStream().use { i ->
                    tmp.outputStream().use { o ->
                        while (true) {
                            val n = i.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            read += n
                            if (total > 0) {
                                val p = (read * 100 / total).toInt()
                                if (p != last) { last = p; status("Downloading $name… $p%") }
                            }
                        }
                    }
                }
                status("Loading model…")
                processIo(tmp)
            } catch (e: Exception) {
                status("Error: ${e.message}", true)
            } finally { busy = false }
        }.start()
    }

    private fun openIo(uri: Uri) {
        Thread {
            try {
                status("Loading model…")
                val tmp = File(cacheDir, "model.io")
                contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                processIo(tmp)
            } catch (e: Exception) {
                status("Error: ${e.message}", true)
            }
        }.start()
    }

    private fun libReady() = File(ldrawDir, "LDConfig.ldr").exists() && File(ldrawDir, "parts").isDirectory
    private fun libMsg(m: String) = js("libMsg(" + JSONObject.quote(m) + ")")

    private fun downloadLibrary() {
        if (busy) return
        busy = true
        Thread {
            try {
                libMsg("Downloading…")
                val conn = URL("https://library.ldraw.org/library/updates/complete.zip").openConnection()
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                extractLibrary(conn.getInputStream(), conn.contentLengthLong, "Downloading")
                finishLibrary()
            } catch (e: Exception) {
                libMsg("Error: ${e.message}")
            } finally { busy = false }
        }.start()
    }

    private fun importLib(uri: Uri) {
        if (busy) return
        busy = true
        Thread {
            try {
                libMsg("Importing…")
                extractLibrary(contentResolver.openInputStream(uri)!!, 0L, "Importing")
                finishLibrary()
            } catch (e: Exception) {
                libMsg("Error: ${e.message}")
            } finally { busy = false }
        }.start()
    }

    private fun finishLibrary() {
        if (!libReady()) throw Exception("Not a valid LDraw complete.zip (parts / LDConfig.ldr missing)")
        libMsg("")
        toast("Library ready")
        js("setLib(true)")
    }

    // Extract only parts/, p/ and LDConfig.ldr from complete.zip (streams, no temp file)
    private fun extractLibrary(input: InputStream, total: Long, label: String) {
        var read = 0L
        var lastPct = -1
        var files = 0
        val counting = object : FilterInputStream(input) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n > 0 && total > 0) {
                    read += n
                    val p = (read * 100 / total).toInt()
                    if (p != lastPct) { lastPct = p; libMsg("$label… $p%") }
                }
                return n
            }
        }
        val root = ldrawDir.canonicalPath
        ZipInputStream(counting.buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val m = Regex("(?:^|/)(parts/.+|p/.+|LDConfig\\.ldr)$", RegexOption.IGNORE_CASE).find(e.name)
                val n = m?.groupValues?.get(1)?.let {
                    if (it.startsWith("LDConfig", true)) "LDConfig.ldr"
                    else it.substring(0, it.indexOf('/')).lowercase() + it.substring(it.indexOf('/'))
                } ?: ""
                if (!e.isDirectory && n.isNotEmpty()) {
                    val out = File(ldrawDir, n)
                    if (out.canonicalPath.startsWith(root)) {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zis.copyTo(it) }
                        files++
                        if (total == 0L && files % 500 == 0) libMsg("$label… $files files")
                    }
                }
                e = zis.nextEntry
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("handleBack()", null)
    }
}

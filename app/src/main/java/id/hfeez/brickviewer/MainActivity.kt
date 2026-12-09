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
import java.io.File
import java.net.URL
import java.util.zip.ZipInputStream

class MainActivity : AppCompatActivity() {
    private lateinit var web: WebView
    private val ldrawDir by lazy { File(filesDir, "ldraw") }

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) openIo(uri)
    }

    inner class Bridge {
        @JavascriptInterface
        fun openFile() { runOnUiThread { pick.launch(arrayOf("*/*")) } }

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

            override fun onPageFinished(view: WebView?, url: String?) { checkWebView() }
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
    private fun toast(msg: String) = js("toast(" + JSONObject.quote(msg) + ")")

    private fun openIo(uri: Uri) {
        Thread {
            try {
                ensureLibrary()
                toast("Loading model…")
                val tmp = File(cacheDir, "model.io")
                contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                val zip = ZipFile(tmp, "soho0909".toCharArray())
                val h = zip.getFileHeader("model.ldr") ?: zip.getFileHeader("modelv2.ldr")
                    ?: throw Exception("model.ldr not found in .io file")
                val bytes = zip.getInputStream(h).use { it.readBytes() }
                File(ldrawDir, "_model.ldr").writeBytes(bytes)
                js("loadModel()")
            } catch (e: Exception) {
                toast("Error: ${e.message}")
            }
        }.start()
    }

    // Download LDraw parts library once (needs internet on first use)
    private fun ensureLibrary() {
        if (File(ldrawDir, "LDConfig.ldr").exists()) return
        toast("Downloading LDraw parts library (first time only)…")
        val zipFile = File(cacheDir, "complete.zip")
        URL("https://library.ldraw.org/library/updates/complete.zip").openStream().use { i ->
            zipFile.outputStream().use { o -> i.copyTo(o) }
        }
        toast("Extracting parts library…")
        val root = ldrawDir.canonicalPath
        ZipInputStream(zipFile.inputStream().buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val n = e.name.removePrefix("ldraw/")
                if (!e.isDirectory && (n.startsWith("parts/") || n.startsWith("p/") || n == "LDConfig.ldr")) {
                    val out = File(ldrawDir, n)
                    if (out.canonicalPath.startsWith(root)) {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { zis.copyTo(it) }
                    }
                }
                e = zis.nextEntry
            }
        }
        zipFile.delete()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("document.getElementById('main').style.display='flex'", null)
    }
}

package com.eventcalendar.app

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import android.app.DownloadManager
import android.webkit.URLUtil
import java.io.File
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var offlineView: LinearLayout

    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val startUrl =
        "https://script.google.com/macros/s/AKfycbx10qxP0XUh3Yke0J2pU2mmDeHxSpeC4UbhluBQv6OJeOeeDXTZDrGEjOkrD_QzdhDq/exec"

    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->

        val data = result.data

        val results = if (result.resultCode == RESULT_OK && data != null) {
            WebChromeClient.FileChooserParams.parseResult(
                result.resultCode,
                data
            )
        } else {
            null
        }

        filePathCallback?.onReceiveValue(results)
        filePathCallback = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFFFFFFF.toInt())
        }

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        offlineView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(36, 36, 36, 36)
            visibility = View.GONE

            addView(TextView(this@MainActivity).apply {
                text = "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না"
                textSize = 20f
                setTextColor(0xFF173B63.toInt())
                gravity = android.view.Gravity.CENTER
            })

            addView(TextView(this@MainActivity).apply {
                text = "ইন্টারনেট সংযোগ চালু করে আবার চেষ্টা করুন।"
                textSize = 15f
                setPadding(0, 14, 0, 20)
                gravity = android.view.Gravity.CENTER
            })

            addView(Button(this@MainActivity).apply {
                text = "আবার চেষ্টা করুন"
                setOnClickListener {
                    checkConnectionAndLoad()
                }
            })
        }

        root.addView(webView)

        root.addView(
            offlineView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(root)

        configureWebView()
        checkConnectionAndLoad()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
            return
        }

        AlertDialog.Builder(this)
            .setMessage("আপনি কি EVENT CALENDAR অ্যাপটি বন্ধ করতে চান?")
            .setNegativeButton("না", null)
            .setPositiveButton("হ্যাঁ") { _, _ ->
                finish()
            }
            .show()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mixedContentMode =
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            mediaPlaybackRequiresUserGesture = false
            userAgentString =
                userAgentString + " EVENTCALENDAR-ANDROID"
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.addJavascriptInterface(AndroidBridge(), "AndroidShare")
        webView.addJavascriptInterface(AndroidPdfShareBridge(), "AndroidPdfShare")
        webView.addJavascriptInterface(AndroidDownloadBridge(), "AndroidDownload")

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val uri = request.url

                // HTTP/HTTPS লিংক WebView নিজেই খুলবে।
                if (uri.scheme.equals("http", true) ||
                    uri.scheme.equals("https", true)
                ) {
                    return false
                }

                return handleExternalUrl(uri)
            }

            @Deprecated("Deprecated in Android")
            override fun shouldOverrideUrlLoading(
                view: WebView,
                url: String
            ): Boolean {
                val uri = Uri.parse(url)

                if (uri.scheme.equals("http", true) ||
                    uri.scheme.equals("https", true)
                ) {
                    return false
                }

                return handleExternalUrl(uri)
            }

            override fun onPageFinished(view: WebView, url: String) {
                installNativeShareBridge()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame && !isOnline()) {
                    showOffline()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {

            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {

                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback

                return try {
                    filePicker.launch(params.createIntent())
                    true
                } catch (_: Exception) {
                    filePathCallback = null
                    false
                }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {

                val transport =
                    resultMsg?.obj as? WebView.WebViewTransport
                        ?: return false

                val popup = WebView(this@MainActivity)

                popup.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    javaScriptCanOpenWindowsAutomatically = true
                }

                popup.webViewClient = object : WebViewClient() {

                    override fun shouldOverrideUrlLoading(
                        v: WebView,
                        request: WebResourceRequest
                    ): Boolean {
                        val uri = request.url

                        if (uri.scheme.equals("http", true) ||
                            uri.scheme.equals("https", true)
                        ) {
                            webView.loadUrl(uri.toString())
                        } else {
                            handleExternalUrl(uri)
                        }

                        popup.post {
                            popup.stopLoading()
                            popup.destroy()
                        }

                        return true
                    }

                    @Deprecated("Deprecated in Android")
                    override fun shouldOverrideUrlLoading(
                        v: WebView,
                        url: String
                    ): Boolean {
                        val uri = Uri.parse(url)

                        if (uri.scheme.equals("http", true) ||
                            uri.scheme.equals("https", true)
                        ) {
                            webView.loadUrl(uri.toString())
                        } else {
                            handleExternalUrl(uri)
                        }

                        popup.post {
                            popup.stopLoading()
                            popup.destroy()
                        }

                        return true
                    }
                }

                transport.webView = popup
                resultMsg.sendToTarget()

                return true
            }
        }

        webView.setDownloadListener(
            DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->

                if (url.startsWith("blob:", true)) {
                    toast("এই ফাইলটি ওয়েবসাইটের ডাউনলোড অপশন দিয়ে সংরক্ষণ করুন।")
                } else {
                    downloadHttpFile(
                        url,
                        userAgent,
                        contentDisposition,
                        mimeType
                    )
                }
            }
        )
    }

    private fun downloadHttpFile(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))

            request.setMimeType(mimeType)
            request.addRequestHeader(
                "User-Agent",
                userAgent ?: webView.settings.userAgentString
            )

            CookieManager.getInstance().getCookie(url)?.let {
                request.addRequestHeader("Cookie", it)
            }

            val fileName = URLUtil.guessFileName(
                url,
                contentDisposition,
                mimeType
            )

            request.setTitle(fileName)
            request.setDescription("EVENT CALENDAR")
            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )

            request.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "EventCalendar_${System.currentTimeMillis()}_$fileName"
            )

            val manager = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)

            toast("ডাউনলোড শুরু হয়েছে। Downloads ফোল্ডারে পাবেন।")

        } catch (e: Exception) {
            toast("ডাউনলোড করা যায়নি: ${e.message}")
        }
    }

    private fun installNativeShareBridge() {
        webView.evaluateJavascript(
            """
            (function() {
              if (window.__eventCalendarSharePatched) return;
              window.__eventCalendarSharePatched = true;

              try {
                Object.defineProperty(navigator, 'share', {
                  configurable: true,
                  value: async function(data) {
                    data = data || {};

                    if (data.files && data.files.length) {
                      for (const f of data.files) {
                        const buf = await f.arrayBuffer();
                        const bytes = new Uint8Array(buf);
                        let binary = '';
                        const chunk = 0x8000;

                        for (let i = 0; i < bytes.length; i += chunk) {
                          binary += String.fromCharCode.apply(
                            null,
                            bytes.subarray(i, i + chunk)
                          );
                        }

                        AndroidShare.shareFile(
                          f.name || 'shared_file',
                          f.type || 'application/octet-stream',
                          btoa(binary)
                        );
                      }
                    } else {
                      AndroidShare.shareText(
                        data.title || '',
                        data.text || '',
                        data.url || location.href
                      );
                    }

                    return Promise.resolve();
                  }
                });
              } catch(e) {}
            })();
            """.trimIndent(),
            null
        )
    }

    private fun handleExternalUrl(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false

        return when (scheme) {
            "tel" -> {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL, uri))
                } catch (_: Exception) {
                    toast("ফোন অ্যাপ পাওয়া যায়নি")
                }
                true
            }

            "mailto", "sms", "smsto" -> {
                try {
                    startActivity(Intent(Intent.ACTION_SENDTO, uri))
                } catch (_: Exception) {
                    toast("উপযুক্ত অ্যাপ পাওয়া যায়নি")
                }
                true
            }

            "intent" -> {
                try {
                    val intent = Intent.parseUri(
                        uri.toString(),
                        Intent.URI_INTENT_SCHEME
                    )
                    startActivity(intent)
                } catch (_: Exception) {
                    toast("লিংকটি খোলা যাচ্ছে না")
                }
                true
            }

            else -> {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                } catch (_: Exception) {
                    toast("এই লিংকটি খোলা যাচ্ছে না")
                }
                true
            }
        }
    }

    private inner class AndroidBridge {

        @JavascriptInterface
        fun shareText(title: String, text: String, url: String) {
            runOnUiThread {
                try {
                    val content = listOf(text, url)
                        .filter { it.isNotBlank() }
                        .joinToString("\n")

                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, title)
                        putExtra(Intent.EXTRA_TEXT, content)
                    }

                    startActivity(
                        Intent.createChooser(intent, "শেয়ার করুন")
                    )
                } catch (_: Exception) {
                    toast("শেয়ার করা যায়নি")
                }
            }
        }

        @JavascriptInterface
        fun shareFile(name: String, mime: String, base64: String) {
            runOnUiThread {
                shareBase64File(name, mime, base64)
            }
        }
    }

    private inner class AndroidPdfShareBridge {

        @JavascriptInterface
        fun sharePdf(base64: String, fileName: String) {
            runOnUiThread {
                shareBase64File(
                    fileName,
                    "application/pdf",
                    base64
                )
            }
        }
    }

    private inner class AndroidDownloadBridge {

        @JavascriptInterface
        fun saveBase64File(
            fileName: String,
            mimeType: String,
            base64: String
        ) {
            runOnUiThread {
                try {
                    val bytes = Base64.decode(base64, Base64.DEFAULT)
                    saveToDownloads(fileName, mimeType, bytes)
                } catch (e: Exception) {
                    toast("ফাইল সংরক্ষণ করা যায়নি: ${e.message}")
                }
            }
        }
    }

    private fun shareBase64File(
        name: String,
        mime: String,
        base64: String
    ) {
        try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)

            val folder = File(cacheDir, "shared").apply {
                mkdirs()
            }

            val safeName = safeFileName(name)
            val file = File(folder, safeName)

            FileOutputStream(file).use {
                it.write(bytes)
            }

            val contentUri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file
            )

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime.ifBlank { "application/octet-stream" }
                putExtra(Intent.EXTRA_STREAM, contentUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(
                Intent.createChooser(intent, "ফাইল শেয়ার করুন")
            )

        } catch (e: Exception) {
            toast("ফাইল শেয়ার করা যায়নি: ${e.message}")
        }
    }

    private fun saveToDownloads(
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ) {
        val safeName = safeFileName(fileName)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(
                        MediaStore.MediaColumns.MIME_TYPE,
                        mimeType.ifBlank { "application/octet-stream" }
                    )
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val resolver = contentResolver
                val uri = resolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    values
                ) ?: throw Exception("ফাইল তৈরি করা যায়নি")

                resolver.openOutputStream(uri)?.use {
                    it.write(bytes)
                } ?: throw Exception("ফাইল লেখা যায়নি")

                val completed = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }

                resolver.update(uri, completed, null, null)

            } else {
                // Android 6–9: অ্যাপের নিজস্ব Downloads ফোল্ডারে সংরক্ষণ।
                val folder = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                    ?: throw Exception("স্টোরেজ পাওয়া যায়নি")

                if (!folder.exists()) folder.mkdirs()

                val file = File(folder, safeName)

                FileOutputStream(file).use {
                    it.write(bytes)
                }
            }

            toast("ফাইল Downloads-এ সংরক্ষণ হয়েছে")

        } catch (e: Exception) {
            toast("ফাইল সংরক্ষণ ব্যর্থ: ${e.message}")
        }
    }

    private fun safeFileName(name: String): String {
        return name
            .substringAfterLast("/")
            .substringAfterLast("\\")
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "EventCalendar_file" }
    }

    private fun checkConnectionAndLoad() {
        if (isOnline()) {
            offlineView.visibility = View.GONE
            webView.visibility = View.VISIBLE

            if (webView.url.isNullOrBlank()) {
                webView.loadUrl(startUrl)
            } else {
                webView.reload()
            }
        } else {
            showOffline()
        }
    }

    private fun showOffline() {
        runOnUiThread {
            webView.visibility = View.GONE
            offlineView.visibility = View.VISIBLE
        }
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false

        return caps.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && caps.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    private fun toast(message: String) {
        runOnUiThread {
            Toast.makeText(
                this,
                message,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null

            webView.removeJavascriptInterface("AndroidShare")
            webView.removeJavascriptInterface("AndroidPdfShare")
            webView.removeJavascriptInterface("AndroidDownload")
            webView.stopLoading()
            webView.destroy()
        }

        super.onDestroy()
    }
}

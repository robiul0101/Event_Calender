
package com.eventcalendar.app

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Environment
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
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var offlineView: LinearLayout

    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val startUrl =
        "https://script.google.com/macros/s/AKfycbx10qxP0XUh3Yke0J2pU2mmDeHxSpeC4UbhluBQv6OJeOeeDXTZDrGEjOkrD_QzdhDq/exec"

    // File chooser
    private val filePicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->

        val data = result.data

        val results = if (
            result.resultCode == RESULT_OK && data != null
        ) {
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

        webView.addJavascriptInterface(
    AndroidBridge(),
    "AndroidShare"
)

webView.addJavascriptInterface(
    AndroidPdfShareBridge(),
    "AndroidPdfShare"
)

        webView.webViewClient = object : WebViewClient() {

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                return handleUrl(request.url)
            }

            @Deprecated("Deprecated in Android")
            override fun shouldOverrideUrlLoading(
                view: WebView,
                url: String
            ): Boolean {
                return handleUrl(Uri.parse(url))
            }

            override fun onPageFinished(
                view: WebView,
                url: String
            ) {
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

                popup.settings.javaScriptEnabled = true
                popup.settings.domStorageEnabled = true

                popup.webViewClient = object : WebViewClient() {

                    override fun shouldOverrideUrlLoading(
                        v: WebView,
                        request: WebResourceRequest
                    ): Boolean {

                        handleUrl(request.url)
                        popup.destroy()
                        return true
                    }
                }

                transport.webView = popup
                resultMsg.sendToTarget()

                return true
            }
        }

        webView.setDownloadListener(
            DownloadListener {
                url,
                userAgent,
                contentDisposition,
                mimeType,
                _ ->

                if (url.startsWith("blob:")) {

                    Toast.makeText(
                        this,
                        "এই PDF-এর জন্য ওয়েবসাইটের Share অপশন ব্যবহার করুন।",
                        Toast.LENGTH_LONG
                    ).show()

                } else {

                    try {
                        val request =
                            android.app.DownloadManager.Request(
                                Uri.parse(url)
                            )

                        request.setMimeType(mimeType)
                        request.addRequestHeader(
                            "User-Agent",
                            userAgent
                        )

                        CookieManager.getInstance()
                            .getCookie(url)?.let {
                                request.addRequestHeader("Cookie", it)
                            }

                        request.setTitle(
                            URLDecoder.decode(
                                contentDisposition ?: "Download",
                                "UTF-8"
                            )
                        )

                        request.setDescription("EVENT CALENDAR")

                        request.setNotificationVisibility(
                            android.app.DownloadManager.Request
                                .VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                        )

                        request.setDestinationInExternalPublicDir(
                            Environment.DIRECTORY_DOWNLOADS,
                            "EventCalendar_${System.currentTimeMillis()}.${extensionFor(mimeType)}"
                        )

                        val manager = getSystemService(
                            DOWNLOAD_SERVICE
                        ) as android.app.DownloadManager

                        manager.enqueue(request)

                        Toast.makeText(
                            this,
                            "ডাউনলোড শুরু হয়েছে",
                            Toast.LENGTH_SHORT
                        ).show()

                    } catch (_: Exception) {
                        Toast.makeText(
                            this,
                            "ডাউনলোড করা যায়নি",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        )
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

                        for (
                          let i = 0;
                          i < bytes.length;
                          i += chunk
                        ) {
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

    private fun handleUrl(uri: Uri): Boolean {

        val scheme = uri.scheme?.lowercase() ?: return false

        return when (scheme) {

            "http", "https" -> {
                webView.loadUrl(uri.toString())
                true
            }

            "tel" -> {
                try {
                    startActivity(
                        Intent(Intent.ACTION_DIAL, uri)
                    )
                } catch (_: Exception) {
                    toast("ফোন অ্যাপ পাওয়া যায়নি")
                }
                true
            }

            "mailto", "sms", "smsto" -> {
                try {
                    startActivity(
                        Intent(Intent.ACTION_SENDTO, uri)
                    )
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
                    startActivity(
                        Intent(Intent.ACTION_VIEW, uri)
                    )
                } catch (_: Exception) {
                    toast("এই লিংকটি খোলা যাচ্ছে না")
                }
                true
            }
        }
    }

    private inner class AndroidBridge {

        @JavascriptInterface
        fun shareText(
            title: String,
            text: String,
            url: String
        ) {
            runOnUiThread {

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
            }
        }

        @JavascriptInterface
        fun shareFile(
            name: String,
            mime: String,
            base64: String
        ) {
            runOnUiThread {

                try {
                    val bytes = Base64.decode(
                        base64,
                        Base64.DEFAULT
                    )

                    val folder = File(
                        cacheDir,
                        "shared"
                    ).apply {
                        mkdirs()
                    }

                    val safeName = name.replace(
                        Regex("[^A-Za-z0-9._-]"),
                        "_"
                    ).ifBlank {
                        "document.pdf"
                    }

                    val file = File(folder, safeName)

                    FileOutputStream(file).use {
                        it.write(bytes)
                    }

                    val contentUri =
                        FileProvider.getUriForFile(
                            this@MainActivity,
                            "$packageName.fileprovider",
                            file
                        )

                    val intent = Intent(
                        Intent.ACTION_SEND
                    ).apply {
                        type = mime.ifBlank {
                            "application/pdf"
                        }

                        putExtra(
                            Intent.EXTRA_STREAM,
                            contentUri
                        )

                        addFlags(
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }

                    startActivity(
                        Intent.createChooser(
                            intent,
                            "PDF শেয়ার করুন"
                        )
                    )

                } catch (e: Exception) {
                    toast("ফাইল শেয়ার করা যায়নি: ${e.message}")
                }
            }
        }
    }

    private inner class AndroidPdfShareBridge {

    @JavascriptInterface
    fun sharePdf(base64: String, fileName: String) {
        runOnUiThread {
            try {
                val bytes = Base64.decode(
                    base64,
                    Base64.DEFAULT
                )

                val folder = File(cacheDir, "shared").apply {
                    mkdirs()
                }

                val safeName = fileName.replace(
                    Regex("[^A-Za-z0-9._-]"),
                    "_"
                ).ifBlank {
                    "Information_Report.pdf"
                }

                val file = File(folder, safeName)

                FileOutputStream(file).use {
                    it.write(bytes)
                }

                val contentUri = FileProvider.getUriForFile(
                    this@MainActivity,
                    "$packageName.fileprovider",
                    file
                )

                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                startActivity(
                    Intent.createChooser(intent, "PDF শেয়ার করুন")
                )

            } catch (e: Exception) {
                toast("PDF শেয়ার করা যায়নি: ${e.message}")
            }
        }
    }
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

        val cm = getSystemService(
            CONNECTIVITY_SERVICE
        ) as ConnectivityManager

        val network = cm.activeNetwork ?: return false

        val caps = cm.getNetworkCapabilities(network)
            ?: return false

        return caps.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        ) && caps.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_VALIDATED
        )
    }

    private fun extensionFor(mime: String?): String =
        when (mime?.lowercase()) {
            "application/pdf" -> "pdf"
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            else -> "bin"
        }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

  
override fun onDestroy() {

    if (::webView.isInitialized) {
        webView.removeJavascriptInterface("AndroidShare")
        webView.removeJavascriptInterface("AndroidPdfShare")
        webView.stopLoading()
        webView.destroy()
    }

    super.onDestroy()
}

}

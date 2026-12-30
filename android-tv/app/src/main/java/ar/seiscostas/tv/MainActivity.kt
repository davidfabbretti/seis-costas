package ar.seiscostas.tv

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** Contenedor de la página /tv del servidor. No contiene reglas ni pantallas del juego: ver docs/android-tv.md. */
class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }
    private var web: WebView? = null
    private var visit = 0 // descarta la respuesta de una consulta que ya no interesa

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs.getString(SERVER, null)?.let(::connect) ?: askAddress(BuildConfig.SERVER.ifEmpty { "http://" })
    }
    override fun onResume() { super.onResume(); web?.onResume() }
    override fun onPause() { web?.onPause(); super.onPause() }
    override fun onDestroy() { visit++; dropWeb(); super.onDestroy() }

    // --- Dirección del servidor

    private fun askAddress(text: String, error: String = "") {
        val field = EditText(this).apply {
            setText(text); setSelection(text.length); setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            textSize = 22f; setTextColor(INK); background = box(Color.WHITE, Color.WHITE, AMBER)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        val go = { connect(field.text.toString()) }
        field.setOnEditorActionListener { _, _, _ -> go(); true }
        val enter = button("Entrar", true) { go() }
        screen("Seis Costas", "Dirección del servidor, la misma que se abre en el navegador:", error, field, enter)
        if (text.length > "https://".length) enter.requestFocus() else field.requestFocus()
    }

    /** Comprueba que haya un servidor de Seis Costas en [text] y abre su página. */
    private fun connect(text: String) {
        val server = originOf(text) ?: return askAddress(text, "Esa dirección no es válida. Ejemplo: http://192.168.0.10:8090")
        val mine = ++visit
        screen("Seis Costas", "Conectando con $server…", "")
        thread {
            val found = try { isSeisCostas(server) } catch (e: Exception) { null }
            runOnUiThread {
                if (mine == visit && !isDestroyed) when (found) {
                    true -> { prefs.edit().putString(SERVER, server).apply(); open(server) }
                    false -> askAddress(server, "Ahí responde otro programa, no Seis Costas. Revisá la dirección y el puerto.")
                    null -> failed(server)
                }
            }
        }
    }

    /** Lanza una excepción si no contesta nadie. */
    private fun isSeisCostas(server: String): Boolean {
        val c = URL("$server/api/info").openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 5000; c.instanceFollowRedirects = false
        try {
            if (c.responseCode in 502..504) throw java.io.IOException("El servidor está apagado detrás de un proxy")
            if (c.responseCode != 200) return false
            val body = c.inputStream.use { s -> ByteArray(1024).let { b -> String(b, 0, s.read(b).coerceAtLeast(0)) } }
            return try { JSONObject(body).optString("app") == "seis-costas" } catch (e: JSONException) { false }
        } finally { c.disconnect() }
    }

    private fun failed(server: String) {
        screen("No se pudo conectar", "No contesta $server. Fijate que el servidor esté encendido y la TV en la misma red.", "",
            button("Reintentar", true) { connect(server) }, button("Cambiar dirección") { askAddress(server) })
    }

    // --- Página

    private fun open(server: String) {
        dropWeb(); awake(false)
        val mine = ++visit
        val w = WebView(this).also { web = it }
        w.setBackgroundColor(SEA)
        w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = false; textZoom = 100 }
        // Si falta el puente, la página mantiene la pantalla encendida con su video mudo.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
            WebViewCompat.addWebMessageListener(w, "SeisCostasApp", setOf(server)) { _, message, _, isMainFrame, _ -> if (isMainFrame) hear(message.data) }
        w.webViewClient = object : WebViewClient() {
            private fun lost() { w.post { if (mine == visit) { dropWeb(); failed(server) } } }
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest) = originOf(r.url.toString()) != server
            override fun onPageStarted(view: WebView, url: String, icon: android.graphics.Bitmap?) = awake(false)
            override fun onReceivedError(view: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) lost() }
            override fun onReceivedHttpError(view: WebView, r: WebResourceRequest, e: WebResourceResponse) { if (r.isForMainFrame) lost() }
            /** La TV se quedó sin memoria: se vuelve a abrir en vez de cerrarse la app. La partida sigue en el servidor. */
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (mine == visit) { dropWeb(); connect(server) }
                return true
            }
        }
        setContentView(w)
        w.requestFocus()
        w.loadUrl("$server/tv")
    }

    private fun hear(text: String?) {
        val m = try { JSONObject(text ?: return) } catch (e: JSONException) { return }
        if (m.optString("type") == "awake") awake(m.optBoolean("on"))
    }

    private fun awake(on: Boolean) =
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

    private fun dropWeb() {
        val w = web ?: return
        web = null; awake(false)
        (w.parent as? ViewGroup)?.removeView(w)
        w.destroy()
    }

    @Deprecated("Alcanza para Android 6 en adelante con este targetSdk")
    override fun onBackPressed() {
        val w = web ?: return finish()
        w.evaluateJavascript("window.seisCostas ? window.seisCostas.back() : false") { if (it != "true" && w === web) leave() }
    }

    /** En el menú, Atrás pregunta: es también el único lugar para cambiar de servidor si el actual funciona. */
    private fun leave() {
        if (isFinishing || isDestroyed) return
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(16), dp(24), dp(24)); setBackgroundColor(SEA) }
        val dialog = AlertDialog.Builder(this).setView(column).create()
        fun option(text: String, main: Boolean = false, f: () -> Unit) = button(text, main) { dialog.dismiss(); f() }
        column.addView(TextView(this).apply { text = "¿Salir de Seis Costas?"; textSize = 24f; setTextColor(CREAM); typeface = Typeface.DEFAULT_BOLD })
        val exit = option("Salir", true) { finish() }
        for (b in listOf(exit, option("Volver") {}, option("Cambiar servidor") { visit++; dropWeb(); askAddress(prefs.getString(SERVER, null).orEmpty()) }))
            column.addView(b, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        dialog.show()
        exit.requestFocus()
    }

    // --- Pantallas propias

    private fun screen(title: String, text: String, error: String, vararg controls: View) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(SEA); setPadding(dp(64), dp(32), dp(64), dp(32))
        }
        fun label(s: String, size: Float, color: Int) = TextView(this).apply { this.text = s; textSize = size; setTextColor(color) }
        column.addView(label(title, 44f, CREAM).apply { typeface = Typeface.DEFAULT_BOLD })
        column.addView(label(text, 20f, CREAM), LinearLayout.LayoutParams(dp(640), WRAP_CONTENT).apply { topMargin = dp(12) })
        if (error.isNotEmpty()) column.addView(label(error, 18f, Color.rgb(255, 179, 163)), LinearLayout.LayoutParams(dp(640), WRAP_CONTENT).apply { topMargin = dp(8) })
        for (c in controls) column.addView(c, LinearLayout.LayoutParams(if (c is EditText) dp(560) else dp(280), WRAP_CONTENT).apply { topMargin = dp(16) })
        setContentView(column, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        controls.firstOrNull()?.requestFocus()
    }

    private fun button(text: String, main: Boolean = false, onClick: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 20f; typeface = Typeface.DEFAULT_BOLD; stateListAnimator = null
        isFocusableInTouchMode = false
        setTextColor(ColorStateList.valueOf(if (main) INK else CREAM))
        background = if (main) box(AMBER, AMBER, Color.WHITE) else box(DEEP, LINE, Color.WHITE)
        setPadding(dp(20), dp(12), dp(20), dp(12))
        setOnClickListener { onClick() }
    }

    /** Fondo redondeado cuyo borde marca el foco del control remoto. */
    private fun box(fill: Int, border: Int, focused: Int) = StateListDrawable().apply {
        fun shape(line: Int, width: Int) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(14).toFloat(); setStroke(dp(width), line) }
        addState(intArrayOf(android.R.attr.state_focused), shape(focused, 4)); addState(intArrayOf(), shape(border, 2))
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private companion object {
        const val SERVER = "server"
        val SEA = Color.rgb(7, 26, 37); val DEEP = Color.rgb(17, 55, 71); val LINE = Color.rgb(60, 114, 133)
        val AMBER = Color.rgb(255, 182, 46); val CREAM = Color.rgb(255, 246, 224); val INK = Color.rgb(18, 48, 61)

        /** Origen de una dirección escrita a mano (`192.168.0.10:8090/tv` → `http://192.168.0.10:8090`), o nulo si no sirve. */
        fun originOf(text: String): String? {
            val t = text.trim().let { if ("://" in it) it else "http://$it" }
            val u = Uri.parse(t); val scheme = u.scheme?.lowercase(); val host = u.host?.lowercase()
            if (scheme != "http" && scheme != "https" || host.isNullOrEmpty() || ' ' in host || u.userInfo != null) return null
            val usual = if (scheme == "https") 443 else 80
            return if (u.port == -1 || u.port == usual) "$scheme://$host" else "$scheme://$host:${u.port}"
        }
    }
}

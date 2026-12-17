package djfaraon.pocoyitube.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.session.YouTubeSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Misma URL que la 0.1.0: ltmpl=music + passive + continue por
// youtube.com/signin hacia youtube.com (no Music).
private const val LOGIN_URL =
    "https://accounts.google.com/ServiceLogin?ltmpl=music" +
        "&service=youtube&passive=true" +
        "&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin" +
        "%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A" +
        "%252F%252Fwww.youtube.com%252F"

/**
 * Login dentro de la app: WebView propio con UA Firefox de
 * escritorio (con UA de Chrome Google bloquea el WebView).
 * La contraseña la escribe el usuario en la página de Google;
 * la app solo captura las cookies con YouTubeSession.
 * Nada de Chrome externo.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen() {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf("Inicia sesión con tu cuenta de Google y toca «Listo».")
    }
    var showPaste by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }

    fun finish(account: YouTubeSession.Account) {
        busy = false
        if (account.connected) {
            nav.account = account
            AppLog.log(context, "Login YouTube conectado")
            toast(context, "Sesión iniciada${account.name?.let { ": $it" } ?: ""}")
            nav.back()
        } else {
            status = when (account.error) {
                "waiting" ->
                    "Todavía no quedó la sesión: termina de iniciar sesión " +
                        "en la página y toca «Listo» otra vez."
                "expired" ->
                    "YouTube no reconoció la sesión. Vuelve a iniciar sesión " +
                        "y toca «Listo»."
                else ->
                    "No se pudo validar la sesión (${account.error ?: "sin detalle"}). " +
                        "Revisa tu conexión e inténtalo otra vez."
            }
        }
    }

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(YtIcons.Back, "Atrás", onClick = { nav.back() })
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Iniciar sesión", color = pal.text, fontSize = 19.sp,
                        fontWeight = FontWeight.Bold)
                    Text("YouTube, dentro de PocoyiTUBE", color = pal.subtext,
                        fontSize = 12.5.sp)
                }
                PocoyiLogo()
            }

            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.White),
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            // UA Firefox escritorio: la ruta de
                            // InnerTune/Metrolist; Chrome delata el
                            // WebView y Google bloquea el acceso.
                            settings.userAgentString =
                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) " +
                                    "Gecko/20100101 Firefox/140.0"
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            val cookies = CookieManager.getInstance()
                            cookies.setAcceptCookie(true)
                            cookies.setAcceptThirdPartyCookies(this, true)
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    CookieManager.getInstance().flush()
                                }
                            }
                            loadUrl(LOGIN_URL)
                            webView = this
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Barra inferior de vidrio: estado + Listo.
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(status, color = pal.subtext, fontSize = 13.sp, lineHeight = 18.sp)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).height(50.dp)
                            .clip(RoundedCornerShape(25.dp))
                            .background(pal.subscribeBg)
                            .pressable(enabled = !busy) {
                                busy = true
                                status = "Validando tu sesión con YouTube…"
                                scope.launch {
                                    val account = withContext(Dispatchers.IO) {
                                        runCatching {
                                            YouTubeSession.captureFromWebView(context)
                                        }.getOrElse {
                                            YouTubeSession.Account(
                                                connected = false, error = it.message,
                                            )
                                        }
                                    }
                                    finish(account)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                color = pal.subscribeText,
                                modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp,
                            )
                        } else {
                            Text("Listo", color = pal.subscribeText, fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.height(50.dp)
                            .glass(RoundedCornerShape(25.dp), strong = true)
                            .pressable { showPaste = !showPaste }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Pegar cookie", color = pal.text, fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium)
                    }
                }
                if (showPaste) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "Respaldo si Google bloquea el acceso: pega el header " +
                            "Cookie de tu navegador ya con sesión. Se valida y se " +
                            "guarda cifrado en el teléfono.",
                        color = pal.subtext, fontSize = 12.5.sp, lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 110.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(pal.chip)
                            .padding(14.dp),
                    ) {
                        if (pasted.isEmpty()) {
                            Text("Cookie: SAPISID=…; SID=…", color = pal.subtext,
                                fontSize = 13.sp)
                        }
                        BasicTextField(
                            value = pasted,
                            onValueChange = { pasted = it },
                            textStyle = TextStyle(color = pal.text, fontSize = 13.sp),
                            cursorBrush = SolidColor(YtRed),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier.fillMaxWidth().height(46.dp)
                            .glass(RoundedCornerShape(23.dp), strong = true)
                            .pressable(enabled = !busy && pasted.isNotBlank()) {
                                busy = true
                                status = "Validando la cookie con YouTube…"
                                scope.launch {
                                    val account = withContext(Dispatchers.IO) {
                                        runCatching {
                                            YouTubeSession.savePastedCookie(context, pasted)
                                        }.getOrElse {
                                            YouTubeSession.Account(
                                                connected = false, error = it.message,
                                            )
                                        }
                                    }
                                    pasted = ""
                                    finish(account)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Guardar cookie", color = pal.text,
                            fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

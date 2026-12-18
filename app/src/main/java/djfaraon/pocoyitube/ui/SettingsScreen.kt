package djfaraon.pocoyitube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.session.YouTubeSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ajustes como el YouTube oficial: lista plana con secciones,
 * filas icono+título+subtítulo y switches Material. Sin vidrio.
 * Solo ajustes reales que la app sí aplica.
 */
@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = nav.account
    var qualitySheet by remember { mutableStateOf(false) }
    var themeSheet by remember { mutableStateOf(false) }
    var logoutSheet by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YtIconButton(YtIcons.Back, "Atrás", onClick = { nav.back() })
                Spacer(Modifier.width(8.dp))
                Text("Ajustes", color = pal.text, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold)
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 40.dp),
            ) {
                SectionHeader("Cuenta")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .ytClickable {
                            if (account.connected) logoutSheet = true
                            else nav.openLogin()
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (account.connected && !account.photoUrl.isNullOrBlank()) {
                        Avatar(account.photoUrl, account.name ?: "YouTube", 40.dp)
                    } else {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(YtRed),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(YtIcons.Play, null, tint = Color.White,
                                modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (account.connected) {
                                account.name ?: "YouTube conectado"
                            } else "Iniciar sesión",
                            color = pal.text, fontSize = 16.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (account.connected) {
                                listOfNotNull(account.handle, "Toca para cerrar sesión")
                                    .joinToString(" • ")
                            } else {
                                "Con tu cuenta de YouTube, dentro de la app"
                            },
                            color = pal.subtext, fontSize = 13.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(YtIcons.ChevronRight, null, tint = pal.subtext,
                        modifier = Modifier.size(20.dp))
                }

                SectionHeader("General")
                NavRow(
                    icon = YtIcons.Moon,
                    title = "Apariencia",
                    subtitle = if (Prefs.darkTheme) "Tema oscuro" else "Tema claro",
                    onClick = { themeSheet = true },
                )

                SectionHeader("Reproducción")
                SwitchRow(
                    icon = YtIcons.Play,
                    title = "Reproducción en segundo plano",
                    subtitle = "El video sigue sonando al salir de la app",
                    checked = Prefs.backgroundPlayback,
                    onChange = { Prefs.setBackground(context, it) },
                )
                SwitchRow(
                    icon = YtIcons.Pip,
                    title = "Imagen en imagen",
                    subtitle = "Ventana flotante al salir con un video sonando",
                    checked = Prefs.pipAuto,
                    onChange = { Prefs.setPip(context, it) },
                )
                SwitchRow(
                    icon = YtIcons.Next,
                    title = "Reproducir siguiente",
                    subtitle = "Al terminar, sigue con el video sugerido",
                    checked = Prefs.autoplayNext,
                    onChange = { Prefs.setAutoplay(context, it) },
                )
                NavRow(
                    icon = YtIcons.Sliders,
                    title = "Calidad preferida",
                    subtitle = "Tope para reproducir y descargar",
                    value = if (Prefs.qualityCap == 0) "La mejor (1080p)"
                    else "${Prefs.qualityCap}p",
                    onClick = { qualitySheet = true },
                )

                SectionHeader("Descargas")
                NavRow(
                    icon = YtIcons.Download,
                    title = "Carpeta de descargas",
                    subtitle = "Películas/PocoyiTUBE",
                    onClick = null,
                )

                SectionHeader("Acerca de")
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PocoyiLogo()
                    Spacer(Modifier.weight(1f))
                    Text("0.5.0", color = pal.subtext, fontSize = 14.sp)
                }
                Text(
                    "Cliente propio de YouTube con la interfaz oficial. " +
                        "La sesión se abre dentro de la app y nunca sale del teléfono.",
                    color = pal.subtext, fontSize = 13.sp, lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        YtSheet(visible = themeSheet, onDismiss = { themeSheet = false }) {
            SheetHeader("Apariencia") { themeSheet = false }
            listOf(true to "Tema oscuro", false to "Tema claro").forEach { (dark, label) ->
                MenuRow(
                    icon = YtIcons.Moon,
                    label = label,
                    onClick = {
                        Prefs.setDark(context, dark)
                        themeSheet = false
                    },
                    trailing = {
                        if (Prefs.darkTheme == dark) {
                            Icon(YtIcons.Check, null, tint = pal.text,
                                modifier = Modifier.size(20.dp))
                        }
                    },
                )
            }
        }

        YtSheet(visible = qualitySheet, onDismiss = { qualitySheet = false }) {
            SheetHeader("Calidad preferida") { qualitySheet = false }
            listOf(0 to "La mejor (1080p)", 1080 to "1080p", 720 to "720p",
                480 to "480p", 360 to "360p").forEach { (value, label) ->
                MenuRow(
                    icon = YtIcons.Sliders,
                    label = label,
                    subtitle = when (value) {
                        0 -> "Máximo disponible, gasta más datos"
                        720 -> "Recomendada en gama baja"
                        360 -> "Ahorra datos"
                        else -> null
                    },
                    onClick = {
                        Prefs.setQualityCap(context, value)
                        qualitySheet = false
                    },
                    trailing = {
                        if (Prefs.qualityCap == value) {
                            Icon(YtIcons.Check, null, tint = pal.text,
                                modifier = Modifier.size(20.dp))
                        }
                    },
                )
            }
        }

        YtSheet(visible = logoutSheet, onDismiss = { logoutSheet = false }) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(
                    "¿Cerrar sesión de YouTube?",
                    color = pal.text, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Se borra la sesión guardada en este teléfono. " +
                        "Tu historial y suscripciones dejan de verse hasta que vuelvas a entrar.",
                    color = pal.subtext, fontSize = 13.5.sp, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(20.dp))
                Box(
                    Modifier
                        .fillMaxWidth().height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(YtRed)
                        .ytClickable {
                            logoutSheet = false
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { YouTubeSession.disconnect(context) }
                                }
                                nav.account = YouTubeSession.Account(connected = false)
                                toast(context, "Sesión cerrada")
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cerrar sesión", color = Color.White,
                        fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth().height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(pal.chip)
                        .ytClickable { logoutSheet = false },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Cancelar", color = pal.text, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    val pal = palette
    Spacer(Modifier.height(16.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(pal.divider))
    Text(
        title,
        color = pal.subtext, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    value: String? = null,
    onClick: (() -> Unit)?,
) {
    val pal = palette
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.ytClickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = pal.text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.text, fontSize = 16.sp)
            Text(subtitle, color = pal.subtext, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (value != null) {
            Text(value, color = pal.subtext, fontSize = 14.sp)
            Spacer(Modifier.width(6.dp))
        }
        if (onClick != null) {
            Icon(YtIcons.ChevronRight, null, tint = pal.subtext,
                modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val pal = palette
    Row(
        Modifier
            .fillMaxWidth()
            .ytClickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = pal.text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.text, fontSize = 16.sp)
            Text(subtitle, color = pal.subtext, fontSize = 13.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(12.dp))
        YtSwitch(checked, onChange)
    }
}

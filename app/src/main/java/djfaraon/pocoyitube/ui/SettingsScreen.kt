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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import djfaraon.pocoyitube.AppLog
import djfaraon.pocoyitube.core.Device
import djfaraon.pocoyitube.core.GlassMode
import djfaraon.pocoyitube.core.Prefs
import djfaraon.pocoyitube.session.YouTubeSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ajustes como BitChord: pantalla completa, grupos de vidrio con
 * filas, switches estilo iOS. Sin barra inferior ni reproductor.
 */
@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val pal = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = nav.account
    var qualitySheet by remember { mutableStateOf(false) }
    var logoutSheet by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(pal.bg)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(YtIcons.Back, "Atrás", onClick = { nav.back() })
                Spacer(Modifier.width(14.dp))
                Text("Ajustes", color = pal.text, fontSize = 21.sp,
                    fontWeight = FontWeight.Bold)
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 40.dp),
            ) {
                SettingsGroup("Cuenta y integraciones") {
                    Row(
                        Modifier.fillMaxWidth()
                            .pressable(scaleDown = 0.99f) {
                                if (account.connected) logoutSheet = true
                                else nav.openLogin()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (account.connected && !account.photoUrl.isNullOrBlank()) {
                            Avatar(account.photoUrl, account.name ?: "YouTube", 44.dp)
                        } else {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(22.dp))
                                    .background(YtRed),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(YtIcons.Play, null, tint = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.size(20.dp))
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (account.connected) {
                                    account.name ?: "YouTube conectado"
                                } else "YouTube",
                                color = pal.text, fontSize = 15.5.sp,
                                fontWeight = FontWeight.Medium, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (account.connected) {
                                    listOfNotNull(account.handle, "Toca para cerrar sesión")
                                        .joinToString(" • ")
                                } else {
                                    "Inicia sesión dentro de la app"
                                },
                                color = pal.subtext, fontSize = 12.5.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(YtIcons.ChevronRight, null, tint = pal.subtext,
                            modifier = Modifier.size(20.dp))
                    }
                }

                SettingsGroup("Apariencia") {
                    SwitchRow(
                        icon = YtIcons.Moon,
                        title = "Tema oscuro",
                        subtitle = if (Prefs.darkTheme) "Fondo #0F0F0F como YouTube"
                        else "Fondo blanco como YouTube",
                        checked = Prefs.darkTheme,
                        onChange = { Prefs.setDark(context, it) },
                    )
                    Divider()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(YtIcons.Eye, null, tint = pal.text,
                                modifier = Modifier.size(23.dp))
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text("Vidrio liquid glass", color = pal.text,
                                    fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    when {
                                        // En MediaTek/Mali el backdrop
                                        // cerró la app al primer frame
                                        // (0.2.0/0.2.1) y también
                                        // diferido a los 3 s (0.2.4,
                                        // log real). Por defecto va el
                                        // vidrio seguro translúcido;
                                        // tocar Completo/Escarchado
                                        // es opt-in con riesgo.
                                        Device.isMediaTekMali &&
                                            !Prefs.glassExplicit ->
                                            "Seguro en tu equipo: vidrio translúcido " +
                                                "sin blur. Tocar Completo o Escarchado " +
                                                "activa el blur real, pero en este " +
                                                "procesador puede cerrar la app"
                                        Device.isMediaTekMali &&
                                            Prefs.glassMode != GlassMode.OFF ->
                                            "Blur real activado por ti (sin refracción " +
                                                "en este procesador). Si la app se " +
                                                "cierra, pon Apagado"
                                        Prefs.glassMode == GlassMode.FULL ->
                                            "Completo: blur y refracción"
                                        Prefs.glassMode == GlassMode.FROST ->
                                            "Escarchado: solo blur, más ligero"
                                        else -> "Apagado: superficies sólidas"
                                    },
                                    color = pal.subtext, fontSize = 12.5.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth().height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(pal.chip)
                                .padding(3.dp),
                        ) {
                            listOf(
                                GlassMode.FULL to "Completo",
                                GlassMode.FROST to "Escarchado",
                                GlassMode.OFF to "Apagado",
                            ).forEach { (mode, label) ->
                                // En MediaTek sin elección explícita
                                // ninguna va marcada: el vidrio
                                // activo es el seguro, no FULL.
                                val selected = Prefs.glassMode == mode &&
                                    !(Device.isMediaTekMali &&
                                        !Prefs.glassExplicit)
                                Box(
                                    Modifier.weight(1f).fillMaxSize()
                                        .clip(RoundedCornerShape(17.dp))
                                        .background(
                                            if (selected) pal.chipSelectedBg
                                            else androidx.compose.ui.graphics.Color.Transparent
                                        )
                                        .pressable(scaleDown = 0.96f) {
                                            if (Device.isMediaTekMali &&
                                                mode != GlassMode.OFF
                                            ) {
                                                // Breadcrumb ANTES: si el
                                                // backdrop mata el proceso
                                                // al activarse, el log lo
                                                // dice exacto.
                                                AppLog.breadcrumb(
                                                    context,
                                                    "usuario activó backdrop " +
                                                        "explícito ($mode) en " +
                                                        "MediaTek/Mali",
                                                )
                                            }
                                            Prefs.setGlass(context, mode)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        label,
                                        color = if (selected) pal.chipSelectedText
                                        else pal.text,
                                        fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsGroup("Reproducción") {
                    SwitchRow(
                        icon = YtIcons.Play,
                        title = "Reproducción en segundo plano",
                        subtitle = "El video sigue sonando al salir de la app",
                        checked = Prefs.backgroundPlayback,
                        onChange = { Prefs.setBackground(context, it) },
                    )
                    Divider()
                    SwitchRow(
                        icon = YtIcons.Pip,
                        title = "Imagen en imagen automática",
                        subtitle = "Ventana flotante al salir con un video sonando",
                        checked = Prefs.pipAuto,
                        onChange = { Prefs.setPip(context, it) },
                    )
                    Divider()
                    SwitchRow(
                        icon = YtIcons.Next,
                        title = "Reproducir siguiente",
                        subtitle = "Al terminar, sigue con el video sugerido",
                        checked = Prefs.autoplayNext,
                        onChange = { Prefs.setAutoplay(context, it) },
                    )
                    Divider()
                    Row(
                        Modifier.fillMaxWidth()
                            .pressable(scaleDown = 0.99f) { qualitySheet = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(YtIcons.Sliders, null, tint = pal.text,
                            modifier = Modifier.size(23.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Calidad preferida", color = pal.text,
                                fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "Tope para reproducir y descargar",
                                color = pal.subtext, fontSize = 12.5.sp,
                            )
                        }
                        Text(
                            if (Prefs.qualityCap == 0) "La mejor"
                            else "${Prefs.qualityCap}p",
                            color = pal.subtext, fontSize = 14.sp,
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(YtIcons.ChevronRight, null, tint = pal.subtext,
                            modifier = Modifier.size(20.dp))
                    }
                }

                SettingsGroup("Descargas") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(YtIcons.Download, null, tint = pal.text,
                            modifier = Modifier.size(23.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Carpeta de descargas", color = pal.text,
                                fontSize = 15.5.sp, fontWeight = FontWeight.Medium)
                            Text("Películas/PocoyiTUBE", color = pal.subtext,
                                fontSize = 12.5.sp)
                        }
                    }
                }

                SettingsGroup("Acerca de") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PocoyiLogo()
                        Spacer(Modifier.weight(1f))
                        Text("0.2.4", color = pal.subtext, fontSize = 14.sp)
                    }
                    Divider()
                    Text(
                        "Cliente propio de YouTube con liquid glass. " +
                            "La sesión se abre dentro de la app y nunca sale del teléfono.",
                        color = pal.subtext, fontSize = 12.5.sp, lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }

        GlassSheet(visible = qualitySheet, onDismiss = { qualitySheet = false }) {
            Text(
                "Calidad preferida", color = pal.text, fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            listOf(0 to "La mejor", 1080 to "1080p", 720 to "720p",
                480 to "480p", 360 to "360p").forEach { (value, label) ->
                MenuRow(
                    icon = YtIcons.Sliders,
                    label = label,
                    subtitle = when (value) {
                        0 -> "Sin tope, gasta más datos"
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

        GlassSheet(visible = logoutSheet, onDismiss = { logoutSheet = false }) {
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
                    Modifier.fillMaxWidth().height(46.dp)
                        .clip(RoundedCornerShape(23.dp))
                        .background(YtRed)
                        .pressable {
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
                    Text("Cerrar sesión", color = androidx.compose.ui.graphics.Color.White,
                        fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier.fillMaxWidth().height(46.dp)
                        .glass(RoundedCornerShape(23.dp), strong = true)
                        .pressable { logoutSheet = false },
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
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    val pal = palette
    Spacer(Modifier.height(22.dp))
    Text(
        title.uppercase(), color = pal.subtext, fontSize = 12.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
    )
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        strong = true,
    ) {
        Column { content() }
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier.fillMaxWidth().padding(start = 53.dp).height(0.7.dp)
            .background(palette.divider),
    )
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
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = pal.text, modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.text, fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium)
            Text(subtitle, color = pal.subtext, fontSize = 12.5.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(12.dp))
        IosSwitch(checked, onChange)
    }
}

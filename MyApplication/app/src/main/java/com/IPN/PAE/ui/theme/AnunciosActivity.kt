package com.IPN.PAE.ui.theme

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.IPN.PAE.Anuncio
import com.IPN.PAE.ArchivoDeAnuncio
import com.IPN.PAE.DarkBg
import com.IPN.PAE.DarkBorder
import com.IPN.PAE.DarkSurface
import com.IPN.PAE.DarkSurfaceAlt
import com.IPN.PAE.GuindaAccent
import com.IPN.PAE.GuindaBright
import com.IPN.PAE.MainDrawerLayout
import com.IPN.PAE.TextMuted
import com.IPN.PAE.TextWhite
import com.IPN.PAE.TopHeader
import com.IPN.PAE.api.Anuncios
import com.IPN.PAE.api.RetrofitClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

// Los colores vienen de com.IPN.PAE (DarkBg, TextWhite, ...), que siguen el tema elegido en
// Apariencia. Antes este archivo definía sus propios colores fijos y la pantalla ignoraba el tema.

/** Anuncio con la materia a la que pertenece. */
private data class AnuncioDeMateria(val materia: String, val anuncio: Anuncio)

class AnunciosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                AnunciosScreen()
            }
        }
    }
}

@Composable
fun AnunciosScreen() {
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Alertas y Tráfico", "Anuncios de clases", "Facebook CECyT 5", "Anuncios IPN")

    MainDrawerLayout(currentScreenTitle = "Anuncios y Alertas") { openDrawer ->
        Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
            ) {
                TopHeader(title = "Portal de Anuncios", onOpenDrawer = openDrawer)

                TabRow(
                    selectedTabIndex = selectedTabIndex,
                    containerColor = Color.Transparent,
                    contentColor = TextWhite,
                    indicator = { tabPositions ->
                        if (selectedTabIndex < tabPositions.size) {
                            TabRowDefaults.SecondaryIndicator(
                                Modifier.tabIndicatorOffset(tabPositions[selectedTabIndex]),
                                color = GuindaAccent,
                                height = 3.dp
                            )
                        }
                    }
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            text = {
                                Text(
                                    text = title,
                                    fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedTabIndex == index) TextWhite else TextMuted,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (selectedTabIndex) {
                        0 -> PestanaAlertasViales()
                        1 -> PestanaAnunciosEscolares()
                        2 -> FacebookFeedScreen()
                        3 -> PestanaAnunciosIpn()
                    }
                }
            }
        }
    }
}

// ==========================================
// PESTAÑA "FACEBOOK CECyT 5": página oficial del plantel dentro de la app
// ==========================================
private const val URL_FACEBOOK_CECYT5 = "https://www.facebook.com/CECyT5Oficial/?locale=es_LA"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun FacebookFeedScreen(
    modifier: Modifier = Modifier,
    pageUrl: String = URL_FACEBOOK_CECYT5
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var puedeRegresar by remember { mutableStateOf(false) }

    // El botón "atrás" regresa dentro de Facebook antes de salir de la pantalla.
    BackHandler(enabled = puedeRegresar) { webView?.goBack() }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.userAgentString =
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url?.toString() ?: return true
                        // http(s) se queda en el WebView; fb:// y otros esquemas se ignoran
                        // para que no intente abrir la app de Facebook.
                        return !(url.startsWith("http://") || url.startsWith("https://"))
                    }

                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        puedeRegresar = view?.canGoBack() == true
                    }
                }
                loadUrl(pageUrl)
                webView = this
            }
        },
        onRelease = { it.destroy() }
    )
}

/** Anuncios reales de todas las materias del usuario, del más reciente al más antiguo. */
@Composable
fun PestanaAnunciosEscolares() {
    var lista by remember { mutableStateOf<List<AnuncioDeMateria>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var recargar by remember { mutableIntStateOf(0) }

    LaunchedEffect(recargar) {
        cargando = true
        error = null
        val materias = try {
            RetrofitClient.authApi.getMaterias("").body()?.data
        } catch (_: Exception) {
            null
        }
        if (materias == null) {
            error = "No se pudieron cargar los anuncios."
            cargando = false
            return@LaunchedEffect
        }
        var fallos = 0
        val todos = coroutineScope {
            materias.mapNotNull { m -> m.id.toIntOrNull()?.let { id -> m.nombre to id } }
                .map { (nombre, id) ->
                    async {
                        Anuncios.listar(id).getOrElse { fallos++; emptyList() }
                            .map { AnuncioDeMateria(nombre, it) }
                    }
                }
                .awaitAll()
                .flatten()
        }
        // Las fechas llegan como "AAAA-MM-DD HH:MM:SS", así que el orden de texto es el cronológico.
        lista = todos.sortedByDescending { it.anuncio.fecha }
        if (todos.isEmpty() && fallos > 0) error = "No se pudieron cargar los anuncios."
        cargando = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            cargando -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = GuindaBright)
            error != null -> Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(error.orEmpty(), color = TextMuted, textAlign = TextAlign.Center)
                TextButton(onClick = { recargar++ }) {
                    Text("Reintentar", color = GuindaAccent, fontWeight = FontWeight.SemiBold)
                }
            }
            lista.isEmpty() -> Text(
                "Aún no hay anuncios en tus clases.",
                color = TextMuted,
                modifier = Modifier.align(Alignment.Center)
            )
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                lista.forEach { CardAnuncioDeMateria(it) }
            }
        }
    }
}

@Composable
private fun CardAnuncioDeMateria(item: AnuncioDeMateria) {
    val a = item.anuncio
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(item.materia, color = GuindaAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(GuindaBright),
                    contentAlignment = Alignment.Center
                ) {
                    Text(a.autor.take(1), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(a.autor, color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(a.fecha, color = TextMuted, fontSize = 12.sp)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(a.mensaje, color = TextWhite, fontSize = 14.sp, lineHeight = 20.sp)
            if (a.idArchivo != null) {
                Spacer(modifier = Modifier.height(12.dp))
                ArchivoDeAnuncio(idArchivo = a.idArchivo, nombre = a.nombreArchivo, textColor = TextWhite)
            }
        }
    }
}


// ==========================================
// PESTAÑA "ALERTAS Y TRÁFICO"
// ==========================================

data class AlertaVial(
    val id: String,
    val titulo: String,
    val calle: String,
    val descripcion: String,
    val estado: String,
    val zona: String,
    val tiempoRetraso: String,
    val reportadaPorUsuario: Boolean = false,
)

// Alertas de referencia de la zona del plantel. Todavía no hay un servidor que publique
// alertas viales; cuando exista, esta lista debe venir de la API.
private val alertasBase = listOf(
    AlertaVial(
        id = "1",
        titulo = "Cierre por Manifestación en Bucareli",
        calle = "Eje 1 Sur Bucareli y Av. Juárez",
        descripcion = "Cierre total de carriles en dirección a la Ciudadela. Se recomienda desviación por Balderas.",
        estado = "CIERRE_TOTAL",
        zona = "Zona Centro - CECyT 5",
        tiempoRetraso = "+20 min de retraso"
    ),
    AlertaVial(
        id = "2",
        titulo = "Obras de Mantenimiento Metro Balderas",
        calle = "Av. Balderas y Tolsá",
        descripcion = "Reducción a un solo carril por trabajos de mantenimiento en la estación del Metro.",
        estado = "TRAFICO_DENSO",
        zona = "Acceso Metro Balderas",
        tiempoRetraso = "+12 min de retraso"
    ),
    AlertaVial(
        id = "3",
        titulo = "Acceso Principal Despejado",
        calle = "Calle Emilio Dondé y Plaza de la Ciudadela",
        descripcion = "Flujo vehicular constante sin contratiempos hacia la entrada principal de CECyT 5.",
        estado = "VIA_DESPEJADA",
        zona = "Entrada Principal CECyT 5",
        tiempoRetraso = "Sin retrasos"
    )
)

private fun abrirEnlace(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        Toast.makeText(context, "No se encontró una app de mapas o navegador.", Toast.LENGTH_SHORT).show()
    }
}

// Capa de tráfico de Google Maps centrada en el CECyT 5 (Ciudadela)
private const val URL_TRAFICO_CECYT5 = "https://www.google.com/maps/@19.4284,-99.1489,16z/data=!5m1!1e1"
// Ruta al plantel: Google Maps calcula la mejor ruta evitando el tráfico actual
private const val URL_RUTA_CECYT5 =
    "https://www.google.com/maps/dir/?api=1&destination=CECyT+5+Benito+Juarez+Ciudadela+CDMX&travelmode=driving"

@Composable
fun PestanaAlertasViales() {
    val context = LocalContext.current
    var reportes by remember { mutableStateOf<List<AlertaVial>>(emptyList()) }
    var mostrarReporteDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Tarjeta de estado general + tráfico en vivo
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = DarkSurface,
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Traffic, contentDescription = null, tint = Color(0xFF34A853), modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Tráfico Escolar CECyT 5",
                        color = TextWhite,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    EtiquetaColor(texto = "● Monitoreo Activo", color = Color(0xFF34A853))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Estado del tráfico y cierres viales alrededor del plantel CECyT 5 \"Benito Juárez\" (Ciudadela / Balderas). Consulta las rutas recomendadas.",
                    color = TextMuted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { abrirEnlace(context, URL_TRAFICO_CECYT5) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = GuindaBright)
                ) {
                    Icon(Icons.Default.Map, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ver tráfico en vivo", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Alertas y Cierres Registrados",
                color = TextWhite,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { mostrarReporteDialog = true },
                modifier = Modifier.size(40.dp).clip(CircleShape).background(DarkSurface)
            ) {
                Icon(Icons.Default.AddAlert, contentDescription = "Reportar alerta", tint = GuindaAccent)
            }
        }

        (reportes + alertasBase).forEach { alerta ->
            CardAlertaVial(
                alerta = alerta,
                onRutaAlternativa = { abrirEnlace(context, URL_RUTA_CECYT5) }
            )
        }
    }

    if (mostrarReporteDialog) {
        DialogoReporteVial(
            onCerrar = { mostrarReporteDialog = false },
            onEnviar = { calle, descripcion, estado ->
                reportes = listOf(
                    AlertaVial(
                        id = "r${System.currentTimeMillis()}",
                        titulo = when (estado) {
                            "CIERRE_TOTAL" -> "Cierre reportado"
                            "TRAFICO_DENSO" -> "Tráfico denso reportado"
                            else -> "Vía despejada"
                        },
                        calle = calle,
                        descripcion = descripcion.ifBlank { "Reporte enviado desde la app." },
                        estado = estado,
                        zona = "Reporte de la comunidad",
                        tiempoRetraso = "Reportado por ti",
                        reportadaPorUsuario = true
                    )
                ) + reportes
                mostrarReporteDialog = false
                Toast.makeText(context, "Reporte agregado a tus alertas", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun EtiquetaColor(texto: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, color)
    ) {
        Text(
            text = texto,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun CardAlertaVial(alerta: AlertaVial, onRutaAlternativa: () -> Unit) {
    val (estadoColor, estadoTexto) = when (alerta.estado) {
        "CIERRE_TOTAL" -> Color(0xFFEA4335) to "Cierre Total"
        "TRAFICO_DENSO" -> Color(0xFFFBBC04) to "Tráfico Denso"
        else -> Color(0xFF34A853) to "Vía Despejada"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            // El estado va arriba, en su propia línea, para que no se parta junto a títulos largos
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                EtiquetaColor(texto = "● $estadoTexto", color = estadoColor)
                Text(alerta.zona, color = TextMuted, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = alerta.titulo, color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = GuindaAccent, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = alerta.calle, color = TextWhite, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = alerta.descripcion, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = DarkBorder)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = alerta.tiempoRetraso, color = GuindaAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = onRutaAlternativa,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, GuindaBright),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextWhite),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.AltRoute, contentDescription = null, tint = GuindaAccent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ruta Alternativa", color = TextWhite, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun DialogoReporteVial(onCerrar: () -> Unit, onEnviar: (calle: String, descripcion: String, estado: String) -> Unit) {
    var calle by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf("TRAFICO_DENSO") }
    val camposColores = OutlinedTextFieldDefaults.colors(
        focusedTextColor = TextWhite,
        unfocusedTextColor = TextWhite,
        focusedBorderColor = GuindaBright,
        unfocusedBorderColor = DarkBorder,
        focusedContainerColor = DarkSurfaceAlt,
        unfocusedContainerColor = DarkSurfaceAlt
    )

    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = DarkSurface,
        title = { Text("Reportar alerta vial", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Avisa sobre cierres o tráfico denso cerca del plantel.",
                    color = TextMuted,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "CIERRE_TOTAL" to "Cierre",
                        "TRAFICO_DENSO" to "Tráfico",
                        "VIA_DESPEJADA" to "Despejado"
                    ).forEach { (clave, etiqueta) ->
                        val activo = estado == clave
                        Surface(
                            onClick = { estado = clave },
                            shape = CircleShape,
                            color = if (activo) GuindaAccent else DarkSurfaceAlt
                        ) {
                            Text(
                                etiqueta,
                                color = if (activo) Color.White else TextMuted,
                                fontSize = 12.sp,
                                fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = calle,
                    onValueChange = { calle = it },
                    label = { Text("Calle / Avenida", color = TextMuted) },
                    singleLine = true,
                    colors = camposColores,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = descripcion,
                    onValueChange = { descripcion = it },
                    label = { Text("¿Qué está pasando? (opcional)", color = TextMuted) },
                    colors = camposColores,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onEnviar(calle.trim(), descripcion.trim(), estado) },
                enabled = calle.isNotBlank(),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = GuindaBright)
            ) {
                Text("Enviar reporte", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar", color = TextWhite) }
        }
    )
}

// ==========================================
// PESTAÑA "ANUNCIOS IPN": enlaces a los avisos oficiales
// ==========================================
// El servidor de la app no publica avisos institucionales, así que en lugar de textos fijos
// (que se quedaban desactualizados) se enlaza a las páginas oficiales, que siempre están al día.

private data class EnlaceOficial(
    val titulo: String,
    val descripcion: String,
    val etiqueta: String,
    val url: String,
    val icono: androidx.compose.ui.graphics.vector.ImageVector,
)

private val enlacesOficiales = listOf(
    EnlaceOficial(
        titulo = "Avisos del CECyT 5 \"Benito Juárez\"",
        descripcion = "Convocatorias de reinscripción, ETS, titulación, certificación y avisos de Gestión Escolar del plantel.",
        etiqueta = "cecyt5.ipn.mx",
        url = "https://www.cecyt5.ipn.mx/",
        icono = Icons.Default.Campaign
    ),
    EnlaceOficial(
        titulo = "Becas IPN",
        descripcion = "Convocatorias vigentes de becas institucionales y externas (Bécalos, transporte, excelencia) de la DAES.",
        etiqueta = "ipn.mx/daes/becas",
        url = "https://www.ipn.mx/daes/becas",
        icono = Icons.Default.School
    ),
    EnlaceOficial(
        titulo = "SAES CECyT 5",
        descripcion = "Citas de reinscripción, inscripción a ETS, calificaciones y kárdex oficial. Entras con tu boleta.",
        etiqueta = "saes.cecyt5.ipn.mx",
        url = "https://www.saes.cecyt5.ipn.mx/",
        icono = Icons.Default.Language
    ),
    EnlaceOficial(
        titulo = "Noticias del IPN",
        descripcion = "Portal oficial del Instituto Politécnico Nacional: comunicados, calendario académico y Gaceta Politécnica.",
        etiqueta = "ipn.mx",
        url = "https://www.ipn.mx/",
        icono = Icons.Default.Language
    ),
)

@Composable
fun PestanaAnunciosIpn() {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Avisos oficiales",
            color = TextWhite,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Se abren en el navegador directo de las páginas oficiales, así siempre ves la información vigente.",
            color = TextMuted,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )

        enlacesOficiales.forEach { enlace ->
            Surface(
                onClick = { abrirEnlace(context, enlace.url) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = DarkSurface,
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Row(modifier = Modifier.padding(20.dp), verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier.size(42.dp).clip(CircleShape).background(DarkSurfaceAlt),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(enlace.icono, contentDescription = null, tint = GuindaAccent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(enlace.titulo, color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(enlace.descripcion, color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(10.dp))
                        Text(enlace.etiqueta, color = GuindaAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Icon(Icons.Default.OpenInNew, contentDescription = "Abrir", tint = TextMuted, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Contacto de Gestión Escolar del plantel
        Surface(
            onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:gececyt5@ipn.mx")))
                } catch (_: Exception) {
                    Toast.makeText(context, "No se encontró una app de correo.", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            color = DarkSurface,
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Email, contentDescription = null, tint = GuindaAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Gestión Escolar CECyT 5", color = TextWhite, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("gececyt5@ipn.mx", color = TextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

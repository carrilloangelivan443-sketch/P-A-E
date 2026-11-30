package com.IPN.PAE

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.IPN.PAE.data.SessionManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.IPN.PAE.ui.theme.MyApplicationTheme
import com.IPN.PAE.api.Anuncios
import com.IPN.PAE.api.RetrofitClient
import com.IPN.PAE.api.Tareas
import android.content.Intent
import com.IPN.PAE.api.Videollamadas
import com.IPN.PAE.api.horaCorta
import com.IPN.PAE.api.models.CredencialesAgora
import com.IPN.PAE.api.models.PaeAsistenciaAlumno
import com.IPN.PAE.api.models.PaeSesionVideollamada
import com.IPN.PAE.api.models.PaeTarea
import com.IPN.PAE.api.models.MateriaDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Estructura de datos
data class Anuncio(
    val id: String,
    val autor: String,
    val fecha: String,
    var mensaje: String,
    val idArchivo: Int? = null,
    val nombreArchivo: String? = null,
)

class PortalProfesoresActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val sharedPreferences = getSharedPreferences("SesionIPN", MODE_PRIVATE)
        val intentNombre = intent.getStringExtra("NOMBRE_PROFESOR")

        val nombreProfesor = if (!intentNombre.isNullOrBlank()) {
            sharedPreferences.edit {
                putString("nombre_profesor", intentNombre)
                putBoolean("es_profesor", true)
            }
            intentNombre
        } else {
            sharedPreferences.getString("nombre_profesor", "")?.takeIf { it.isNotBlank() }
                ?: SessionManager(this).getNombre()?.takeIf { it.isNotBlank() }
                ?: "Docente"
        }

        setContent {
            MyApplicationTheme {
                PortalProfesoresApp(
                    nombreProfesor = nombreProfesor,
                ) {
                    // Cerrar sesión: borra el token real y vuelve al login sin dejar pantallas atrás.
                    // No se limpia todo "SesionIPN" porque ahí también vive la configuración (tema).
                    sharedPreferences.edit {
                        remove("nombre_profesor")
                        remove("es_profesor")
                    }
                    RetrofitClient.cerrarSesion()
                    startActivity(Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    })
                    finish()
                }
                AvisoActualizacion()
            }
        }
    }
}

@Composable
fun PortalProfesoresApp(nombreProfesor: String, onBack: () -> Unit) {
    // rememberSaveable: al girar el teléfono el profesor sigue en la misma clase.
    var currentScreen by rememberSaveable { mutableIntStateOf(1) }
    var materiaSeleccionada by rememberSaveable { mutableStateOf("") }
    var aulaSeleccionada by rememberSaveable { mutableStateOf("") }
    var horarioSeleccionado by rememberSaveable { mutableStateOf("") }
    var idCursoSeleccionado by rememberSaveable { mutableStateOf<Int?>(null) }

    // "Atrás" en la gestión de una materia regresa a la lista de clases
    BackHandler(enabled = currentScreen == 2) { currentScreen = 1 }

    // Misma paleta que la vista del alumno (getThemeColors). Se ajusta el colorScheme para que
    // los textos secundarios/acentos de las tarjetas compartidas (tareas, entregas) coincidan.
    val base = MaterialTheme.colorScheme
    val esquemaPortal = base.copy(
        primary = GuindaBright,
        secondary = TextMuted,
        tertiary = GuindaAccent,
        background = DarkBg,
        surface = DarkSurface,
        onBackground = TextWhite,
        onSurface = TextWhite
    )

    MaterialTheme(colorScheme = esquemaPortal, typography = MaterialTheme.typography) {
        PortalDrawerLayout(
            currentScreenTitle = if (currentScreen == 1) "Mis Clases" else materiaSeleccionada,
            nombreProfesor = nombreProfesor,
            onLogoutOverride = onBack
        ) { openDrawer ->
            Box(modifier = Modifier.fillMaxSize().background(DarkBg)) {
                when (currentScreen) {
                    1 -> ListaClasesProfesorScreen(
                        nombreProfesor = nombreProfesor,
                        onOpenDrawer = openDrawer,
                        onMateriaSeleccionada = { curso ->
                            materiaSeleccionada = curso.nombre
                            aulaSeleccionada = curso.aula
                            horarioSeleccionado = curso.horario
                            idCursoSeleccionado = curso.id.toIntOrNull()
                            currentScreen = 2
                        }
                    )
                    2 -> GestionMateriaProfesorScreen(
                        materia = materiaSeleccionada,
                        aula = aulaSeleccionada,
                        horario = horarioSeleccionado,
                        idCurso = idCursoSeleccionado,
                        nombreProfesor = nombreProfesor,
                        onOpenDrawer = openDrawer
                    ) { currentScreen = 1 }
                }
            }
        }
    }
}

// ==========================================
// COMPONENTES COMUNES (mismo estilo que la vista del alumno)
// ==========================================

@Composable
private fun BotonCircular(
    icono: androidx.compose.ui.graphics.vector.ImageVector,
    descripcion: String,
    tamano: Int = 40,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(tamano.dp)
            .clip(CircleShape)
            .background(DarkSurface)
    ) {
        Icon(icono, contentDescription = descripcion, tint = TextWhite, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BarraSuperiorPortal(titulo: String?, onBack: () -> Unit, onOpenDrawer: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BotonCircular(Icons.AutoMirrored.Filled.ArrowBack, "Regresar", onClick = onBack)
        if (titulo != null) {
            Text(
                titulo,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TextWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                textAlign = TextAlign.Center
            )
        }
        BotonCircular(Icons.Default.Person, "Menú", onClick = onOpenDrawer)
    }
}

@Composable
private fun TarjetaPortal(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(20.dp), content = content)
    }
}

private fun inicialesDe(nombre: String): String =
    nombre.split(" ")
        .filter { it.length > 2 || it.firstOrNull()?.isUpperCase() == true }
        .mapNotNull { it.firstOrNull()?.uppercase() }
        .take(2)
        .joinToString("")
        .ifBlank { "IPN" }

// ==========================================
// PANTALLA 1: MIS CLASES (docente)
// ==========================================

@Composable
fun ListaClasesProfesorScreen(
    nombreProfesor: String,
    onOpenDrawer: () -> Unit,
    onMateriaSeleccionada: (MateriaDto) -> Unit
) {
    // Clases del docente, desde la API del servidor
    var materiasAsignadas by remember { mutableStateOf<List<MateriaDto>>(emptyList()) }
    var cargandoClases by remember { mutableStateOf(true) }
    var errorClases by remember { mutableStateOf(false) }
    var recargar by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(recargar) {
        cargandoClases = true
        errorClases = false
        val lista = withContext(Dispatchers.IO) {
            try {
                val r = RetrofitClient.authApi.getMaterias("")
                if (r.isSuccessful) r.body()?.data ?: emptyList() else null
            } catch (_: Exception) {
                null
            }
        }
        materiasAsignadas = lista?.sortedBy { it.nombre } ?: emptyList()
        errorClases = lista == null
        cargandoClases = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Header: menú lateral + saludo + actualizar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BotonCircular(Icons.Default.Person, "Menú", tamano = 44, onClick = onOpenDrawer)
                Column {
                    Text("Bienvenido de vuelta", fontSize = 12.sp, color = TextMuted)
                    Text("Portal Docente", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextWhite)
                }
            }
            BotonCircular(Icons.Default.Refresh, "Actualizar", tamano = 42, enabled = !cargandoClases) { recargar++ }
        }

        // Tarjeta hero con degradado guinda
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(GuindaGradient)
                .padding(24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "DOCENTE",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.8f),
                    letterSpacing = 1.sp
                )
                Text(
                    text = nombreProfesor,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Surface(color = Color.White.copy(alpha = 0.18f), shape = CircleShape) {
                    Text(
                        text = when {
                            cargandoClases -> "Cargando clases…"
                            materiasAsignadas.size == 1 -> "1 clase asignada"
                            else -> "${materiasAsignadas.size} clases asignadas"
                        },
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        fontSize = 12.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Text("Mis clases", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextWhite)

        // Buscador
        if (materiasAsignadas.size > 3) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Buscar materia o aula...", color = TextMuted, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, tint = TextMuted) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Limpiar búsqueda", tint = TextMuted)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = DarkSurface,
                    focusedContainerColor = DarkSurface,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = GuindaBright,
                    focusedTextColor = TextWhite,
                    unfocusedTextColor = TextWhite
                )
            )
        }

        when {
            cargandoClases -> Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = GuindaBright)
            }
            errorClases -> Column(
                modifier = Modifier.fillMaxWidth().height(150.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("No se pudieron cargar tus clases.", color = TextMuted)
                TextButton(onClick = { recargar++ }) {
                    Text("Reintentar", color = GuindaAccent, fontWeight = FontWeight.SemiBold)
                }
            }
            materiasAsignadas.isEmpty() -> Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
                Text("No tienes clases asignadas.", color = TextMuted)
            }
            else -> {
                val filtradas = materiasAsignadas.filter {
                    it.nombre.contains(query, ignoreCase = true) || it.aula.contains(query, ignoreCase = true)
                }
                if (filtradas.isEmpty()) {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        Text("Ninguna clase coincide con \"$query\".", color = TextMuted, textAlign = TextAlign.Center)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    filtradas.forEach { curso -> FilaClaseProfesor(curso) { onMateriaSeleccionada(curso) } }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun FilaClaseProfesor(curso: MateriaDto, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = CircleShape,
        color = DarkSurface,
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(46.dp).clip(CircleShape).background(DarkSurfaceAlt),
                contentAlignment = Alignment.Center
            ) {
                Text(inicialesDe(curso.nombre), color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    curso.nombre,
                    color = TextWhite,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${curso.aula.ifBlank { "Aula por definir" }} • ${curso.horario.ifBlank { "Horario por definir" }}",
                    color = TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "Entrar",
                color = GuindaAccent,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 8.dp, end = 12.dp)
            )
        }
    }
}

// ==========================================
// PANTALLA 2: GESTIÓN DE UNA MATERIA
// ==========================================

@Composable
fun GestionMateriaProfesorScreen(
    materia: String,
    aula: String,
    horario: String,
    idCurso: Int?,
    nombreProfesor: String,
    onOpenDrawer: () -> Unit,
    onBack: () -> Unit
) {
    var listaAnuncios by remember { mutableStateOf<List<Anuncio>>(emptyList()) }
    var cargandoAnuncios by remember { mutableStateOf(true) }
    var mostrarDialogo by remember { mutableStateOf(value = false) }
    var anuncioEnEdicion by remember { mutableStateOf<Anuncio?>(null) }
    var anuncioAEliminar by remember { mutableStateOf<Anuncio?>(null) }
    var textoNuevoAnuncio by remember { mutableStateOf("") }
    // Adjunto del diálogo: un archivo nuevo elegido, o el que ya traía el anuncio que se edita.
    var archivoElegido by remember { mutableStateOf<ArchivoLocal?>(null) }
    var archivoExistente by remember { mutableStateOf<Pair<Int, String?>?>(null) }
    var publicando by remember { mutableStateOf(false) }
    var errorDialogo by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    // Colores compartidos con TareasProfesor.kt
    val cardBg = DarkSurface
    val cardBorder = BorderStroke(1.dp, DarkBorder)
    val institutionalColor = GuindaBright

    val selectorArchivo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val archivo = try { ArchivosAdjuntos.describir(context, uri) } catch (_: Exception) { null }
            when {
                archivo == null -> errorDialogo = "No se pudo leer el archivo elegido"
                ArchivosAdjuntos.validarTamano(archivo) != null -> errorDialogo = ArchivosAdjuntos.validarTamano(archivo)
                else -> { archivoElegido = archivo; archivoExistente = null; errorDialogo = null }
            }
        }
    }

    val abrirDialogo = { anuncio: Anuncio? ->
        anuncioEnEdicion = anuncio
        textoNuevoAnuncio = anuncio?.mensaje.orEmpty()
        archivoElegido = null
        archivoExistente = anuncio?.idArchivo?.let { it to anuncio.nombreArchivo }
        errorDialogo = null
        publicando = false
        mostrarDialogo = true
    }

    val loadAnuncios = {
        coroutineScope.launch {
            val id = idCurso ?: run { cargandoAnuncios = false; return@launch }
            Anuncios.listar(id).onSuccess { listaAnuncios = it }
            cargandoAnuncios = false
        }
    }

    LaunchedEffect(idCurso) {
        loadAnuncios()
    }

    // ---------- Clase en vivo ----------
    var sesionVideo by remember { mutableStateOf<PaeSesionVideollamada?>(null) }
    var cargandoVideo by remember { mutableStateOf(true) }
    var ocupadoVideo by remember { mutableStateOf(false) }
    var errorVideo by remember { mutableStateOf<String?>(null) }
    var canalEnLlamada by remember { mutableStateOf<CredencialesAgora?>(null) }
    // Asistencia de la última sesión finalizada
    var idSesionAsistencia by remember { mutableStateOf<Int?>(null) }
    var listaAsistencia by remember { mutableStateOf<List<PaeAsistenciaAlumno>?>(null) }
    var cargandoAsistencia by remember { mutableStateOf(false) }
    var errorAsistencia by remember { mutableStateOf<String?>(null) }
    // Tarea cuyas entregas se están revisando (null = vista normal de la clase)
    var tareaEntregas by remember { mutableStateOf<PaeTarea?>(null) }

    /** [silencioso]: refresco periódico, sin poner la tarjeta en "Consultando...". */
    suspend fun refrescarVideo(silencioso: Boolean) {
        if (idCurso == null) {
            cargandoVideo = false
            errorVideo = "No se pudo identificar la clase"
            return
        }
        if (!silencioso) cargandoVideo = true
        Videollamadas.consultar(idCurso)
            .onSuccess { sesionVideo = it; errorVideo = null }
            .onFailure { sesionVideo = null; errorVideo = it.message }
        cargandoVideo = false
    }
    val consultarVideo: () -> Unit = { coroutineScope.launch { refrescarVideo(silencioso = false) } }
    // Estado real al abrir y cada SEGUNDOS_REVISION s mientras no está en la llamada, para no mostrar
    // "En vivo" de una sesión que el servidor ya finalizó (por límite de horas o falta de latido).
    LaunchedEffect(idCurso, canalEnLlamada == null) {
        if (canalEnLlamada != null) return@LaunchedEffect
        refrescarVideo(silencioso = false)
        while (true) {
            delay(Videollamadas.SEGUNDOS_REVISION * 1000)
            if (!ocupadoVideo) refrescarVideo(silencioso = true)
        }
    }

    val cargarAsistencia: (Int) -> Unit = { idSesion ->
        idSesionAsistencia = idSesion
        cargandoAsistencia = true
        errorAsistencia = null
        coroutineScope.launch {
            Videollamadas.asistencia(idSesion)
                .onSuccess { listaAsistencia = it }
                .onFailure { errorAsistencia = it.message }
            cargandoAsistencia = false
        }
    }

    val iniciarClase: () -> Unit = {
        if (idCurso != null && !ocupadoVideo) {
            ocupadoVideo = true
            errorVideo = null
            coroutineScope.launch {
                Videollamadas.iniciar(idCurso)
                    .onSuccess { r ->
                        sesionVideo = r.sesion
                        canalEnLlamada = r.credenciales
                    }
                    .onFailure { errorVideo = it.message }
                ocupadoVideo = false
            }
        }
    }

    val finalizarClase: () -> Unit = {
        if (idCurso != null && !ocupadoVideo) {
            ocupadoVideo = true
            errorVideo = null
            val idSesionActual = sesionVideo?.id
            coroutineScope.launch {
                Videollamadas.finalizar(idCurso)
                    .onSuccess { r ->
                        sesionVideo = null
                        Toast.makeText(context, r.mensaje ?: "Clase finalizada", Toast.LENGTH_SHORT).show()
                        (r.idSesion ?: idSesionActual)?.let(cargarAsistencia)
                    }
                    .onFailure { e ->
                        errorVideo = e.message
                        consultarVideo()
                    }
                ocupadoVideo = false
            }
        }
    }

    val canal = canalEnLlamada
    if (canal != null && idCurso != null) {
        // Si el profesor sale de la llamada (colgar o "atrás"), la clase se finaliza.
        val salirDeLlamada = {
            canalEnLlamada = null
            finalizarClase()
        }
        // Latido: mientras el profesor esté en la llamada el servidor mantiene la clase en vivo. Si la
        // app se cierra o se queda sin red, los latidos dejan de llegar y el servidor la finaliza solo.
        LaunchedEffect(canal) {
            while (true) {
                Videollamadas.latido(idCurso).onFailure { e ->
                    if (e is Videollamadas.ClaseNoIniciada) {
                        Toast.makeText(context, "La clase se finalizó automáticamente.", Toast.LENGTH_LONG).show()
                        canalEnLlamada = null
                        sesionVideo = null
                        return@LaunchedEffect
                    }
                }
                delay(Videollamadas.SEGUNDOS_LATIDO * 1000)
            }
        }
        // Si la pantalla se cierra estando en la llamada (la app se cierra), se finaliza la clase.
        DisposableEffect(canal) {
            onDispose {
                if ((context as? android.app.Activity)?.isFinishing == true) Videollamadas.finalizarEnFondo(idCurso)
            }
        }
        BackHandler(onBack = salirDeLlamada)
        Box(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            AgoraVideoCallContainer(
                idCurso = idCurso,
                credenciales = canal,
                channelName = materia,
                isHost = true,
                displayName = nombreProfesor,
                onEndCall = salirDeLlamada
            )
        }
        return
    }

    // ---------- Entregas de una tarea (pantalla aparte) ----------
    val tareaAbierta = tareaEntregas
    if (tareaAbierta != null) {
        BackHandler { tareaEntregas = null }
        Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
            Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp)) {
                BarraSuperiorPortal(titulo = "Entregas", onBack = { tareaEntregas = null }, onOpenDrawer = onOpenDrawer)
            }
            PantallaEntregasProfesor(
                tarea = tareaAbierta,
                cardBg = cardBg,
                cardBorder = cardBorder,
                institutionalColor = institutionalColor,
                onBack = { tareaEntregas = null }
            )
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            BarraSuperiorPortal(titulo = null, onBack = onBack, onOpenDrawer = onOpenDrawer)

            // Tarjeta destacada con degradado guinda
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 170.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(GuindaGradient)
                    .padding(22.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(color = Color.White.copy(alpha = 0.2f), shape = CircleShape) {
                        Text(
                            text = aula.ifBlank { "Aula por definir" },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            fontSize = 11.sp,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = materia,
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = horario.ifBlank { "Horario por definir" },
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            TarjetaClaseEnVivo(
                sesion = sesionVideo,
                cargando = cargandoVideo,
                ocupado = ocupadoVideo,
                error = errorVideo,
                onIniciar = iniciarClase,
                onFinalizar = finalizarClase,
                onActualizar = consultarVideo
            )

            if (idSesionAsistencia != null) {
                TarjetaAsistencia(
                    lista = listaAsistencia,
                    cargando = cargandoAsistencia,
                    error = errorAsistencia,
                    onCerrar = { idSesionAsistencia = null; listaAsistencia = null },
                    onReintentar = { idSesionAsistencia?.let(cargarAsistencia) }
                )
            }

            TarjetaTareasProfesor(
                idCurso = idCurso,
                cardBg = cardBg,
                cardBorder = cardBorder,
                institutionalColor = institutionalColor,
                onVerEntregas = { tareaEntregas = it }
            )

            // ---------- Anuncios ----------
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Anuncios", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = TextWhite)
                Text(
                    text = "Nuevo anuncio",
                    fontSize = 13.sp,
                    color = GuindaAccent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { abrirDialogo(null) }
                )
            }

            if (cargandoAnuncios) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = GuindaBright, modifier = Modifier.size(28.dp))
                }
            } else if (listaAnuncios.isEmpty()) {
                Text("Aún no has publicado anuncios en esta clase.", color = TextMuted, fontSize = 14.sp)
            }

            listaAnuncios.forEach { anuncio ->
                CardAnuncioProfesor(
                    anuncio = anuncio,
                    onEdit = { abrirDialogo(it) },
                    onDelete = { anuncioAEliminar = anuncio },
                )
            }
            Spacer(modifier = Modifier.height(72.dp))
        }

        FloatingActionButton(
            onClick = { abrirDialogo(null) },
            shape = CircleShape,
            containerColor = GuindaAccent,
            contentColor = Color.White,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(24.dp),
        ) { Icon(Icons.Default.Add, contentDescription = "Nuevo Anuncio") }
    }

    anuncioAEliminar?.let { anuncio ->
        var eliminando by remember(anuncio) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!eliminando) anuncioAEliminar = null },
            containerColor = DarkSurface,
            title = { Text("Eliminar anuncio", color = TextWhite) },
            text = {
                Text(
                    "Los alumnos dejarán de verlo. Esta acción no se puede deshacer.",
                    color = TextMuted
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idAnuncio = anuncio.id.toIntOrNull() ?: return@Button
                        eliminando = true
                        coroutineScope.launch {
                            val r = Anuncios.eliminar(idAnuncio)
                            eliminando = false
                            anuncioAEliminar = null
                            Toast.makeText(
                                context,
                                r.exceptionOrNull()?.message ?: "Anuncio eliminado",
                                Toast.LENGTH_SHORT
                            ).show()
                            loadAnuncios()
                        }
                    },
                    enabled = !eliminando,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E))
                ) { Text("Eliminar", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { anuncioAEliminar = null }, enabled = !eliminando) {
                    Text("Cancelar", color = TextWhite)
                }
            }
        )
    }

    if (mostrarDialogo) {
        AlertDialog(
            onDismissRequest = { if (!publicando) mostrarDialogo = false },
            containerColor = DarkSurface,
            title = { Text(if (anuncioEnEdicion == null) "Crear Anuncio" else "Editar Anuncio", color = TextWhite) },
            text = {
                val colorTexto = TextWhite
                Column {
                    OutlinedTextField(
                        value = textoNuevoAnuncio, onValueChange = { textoNuevoAnuncio = it },
                        enabled = !publicando,
                        placeholder = { Text("Escribe un aviso para tus alumnos…", color = TextMuted) },
                        modifier = Modifier.fillMaxWidth().height(150.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colorTexto,
                            unfocusedTextColor = colorTexto,
                            focusedBorderColor = GuindaBright,
                            unfocusedBorderColor = DarkBorder,
                            focusedContainerColor = DarkSurfaceAlt,
                            unfocusedContainerColor = DarkSurfaceAlt
                        ),
                    )
                    Spacer(Modifier.height(12.dp))
                    val elegido = archivoElegido
                    val existente = archivoExistente
                    when {
                        elegido != null -> FilaArchivoAdjunto(
                            nombre = elegido.nombre,
                            detalle = ArchivosAdjuntos.tamanoLegible(elegido.tamano),
                            textColor = colorTexto,
                            onQuitar = if (publicando) null else ({ archivoElegido = null })
                        )
                        existente != null -> FilaArchivoAdjunto(
                            nombre = existente.second ?: "Archivo adjunto",
                            detalle = "Ya adjunto",
                            textColor = colorTexto,
                            onQuitar = if (publicando) null else ({ archivoExistente = null })
                        )
                        else -> OutlinedButton(
                            onClick = { selectorArchivo.launch(arrayOf("*/*")) },
                            enabled = !publicando,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, DarkBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, tint = GuindaAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Adjuntar archivo", color = colorTexto)
                        }
                    }
                    errorDialogo?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (textoNuevoAnuncio.isBlank() || publicando) return@Button
                    publicando = true
                    errorDialogo = null
                    val archivo = archivoElegido
                    val idExistente = archivoExistente?.first
                    val texto = textoNuevoAnuncio
                    val enEdicion = anuncioEnEdicion
                    coroutineScope.launch(Dispatchers.IO) {
                        val error: String? = try {
                            val id = idCurso ?: throw IllegalStateException("No se encontró el curso")
                            // 1) Si hay archivo nuevo, se sube primero para obtener su id_archivo.
                            val idArchivo: Int? = if (archivo != null) {
                                Tareas.subirArchivo(id, Tareas.Categoria.ANUNCIO, archivo.nombre, archivo.mime) {
                                    ArchivosAdjuntos.leerBytes(context, archivo)
                                }.getOrThrow()
                            } else idExistente
                            // 2) Se publica (o se edita) el anuncio con el id del archivo (si hay).
                            val idAnuncio = enEdicion?.id?.toIntOrNull()
                            val r = if (idAnuncio != null) {
                                Anuncios.editar(idAnuncio, texto, idArchivo)
                            } else {
                                Anuncios.publicar(id, texto, idArchivo)
                            }
                            r.exceptionOrNull()?.message
                        } catch (e: Exception) {
                            e.message ?: "Error de conexión"
                        }
                        withContext(Dispatchers.Main) {
                            publicando = false
                            if (error == null) {
                                mostrarDialogo = false
                                Toast.makeText(context, if (enEdicion != null) "Anuncio actualizado" else "Anuncio publicado", Toast.LENGTH_SHORT).show()
                                loadAnuncios()
                            } else {
                                errorDialogo = error
                            }
                        }
                    }
                }, enabled = !publicando, shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = GuindaBright)) {
                    if (publicando) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text("Publicar", color = Color.White)
                    }
                }
            },
            dismissButton = { TextButton(onClick = { mostrarDialogo = false }, enabled = !publicando) { Text("Cancelar", color = TextWhite) } },
        )
    }
}

@Composable
fun CardAnuncioProfesor(
    anuncio: Anuncio,
    onEdit: (Anuncio) -> Unit,
    onDelete: () -> Unit
) {
    TarjetaPortal {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(GuindaBright),
                contentAlignment = Alignment.Center
            ) {
                Text(anuncio.autor.take(1), color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(anuncio.autor, color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(anuncio.fecha, color = TextMuted, fontSize = 12.sp)
            }
            IconButton(onClick = { onEdit(anuncio) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = TextMuted, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = Color(0xFFFF8A8A), modifier = Modifier.size(20.dp))
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(anuncio.mensaje, color = TextWhite.copy(alpha = 0.9f), fontSize = 14.sp, lineHeight = 20.sp)
        anuncio.idArchivo?.let { id ->
            Spacer(modifier = Modifier.height(12.dp))
            ArchivoDeAnuncio(idArchivo = id, nombre = anuncio.nombreArchivo, textColor = TextWhite)
        }
    }
}

// ==========================================
// CLASE EN VIVO (videollamada + asistencia)
// ==========================================

@Composable
fun TarjetaClaseEnVivo(
    sesion: PaeSesionVideollamada?,
    cargando: Boolean,
    ocupado: Boolean,
    error: String?,
    onIniciar: () -> Unit,
    onFinalizar: () -> Unit,
    onActualizar: () -> Unit
) {
    val enVivo = sesion?.enVivo == true
    TarjetaPortal {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(DarkSurfaceAlt),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.VideoCall, contentDescription = null, tint = GuindaAccent, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Clase en vivo", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                val estado = when {
                    cargando -> "Consultando..."
                    enVivo -> horaCorta(sesion?.inicio)?.let { "En vivo desde las $it" } ?: "En vivo"
                    sesion != null -> horaCorta(sesion.inicio)?.let { "Programada para las $it" } ?: "Programada"
                    else -> "Sin clase en curso"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (enVivo) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFE53935)))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(estado, color = TextMuted, fontSize = 12.sp)
                }
            }
            IconButton(onClick = onActualizar, enabled = !cargando && !ocupado, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Actualizar", tint = TextMuted, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onIniciar,
            enabled = !cargando && !ocupado,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = GuindaBright)
        ) {
            if (ocupado) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            } else {
                Text(if (enVivo) "Volver a la clase en vivo" else "Iniciar clase en vivo", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
        if (enVivo) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onFinalizar,
                enabled = !ocupado,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color(0xFFE53935))
            ) {
                Text("Finalizar clase", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
            }
        }
        error?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
        }
    }
}

fun colorEstadoAsistencia(estado: String?): Color = when (estado?.uppercase()) {
    "PRESENTE" -> Color(0xFF43A047)
    "RETARDO" -> Color(0xFFFFA000)
    "AUSENTE" -> Color(0xFFE53935)
    else -> Color.Gray
}

@Composable
fun TarjetaAsistencia(
    lista: List<PaeAsistenciaAlumno>?,
    cargando: Boolean,
    error: String?,
    onCerrar: () -> Unit,
    onReintentar: () -> Unit
) {
    TarjetaPortal {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Asistencia de la sesión", color = TextWhite, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = onCerrar, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = TextMuted, modifier = Modifier.size(20.dp))
            }
        }
        when {
            cargando -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = GuindaBright)
            }
            error != null -> {
                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                TextButton(onClick = onReintentar) { Text("Reintentar", color = GuindaAccent, fontWeight = FontWeight.SemiBold) }
            }
            lista.isNullOrEmpty() -> Text("No hay alumnos registrados en esta sesión.", color = TextMuted, fontSize = 13.sp)
            else -> {
                // Resumen por estado
                val conteo = lista.groupingBy { it.estado?.uppercase() }.eachCount()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    listOf("PRESENTE" to "presentes", "RETARDO" to "retardos", "AUSENTE" to "ausentes").forEach { (clave, etiqueta) ->
                        val color = colorEstadoAsistencia(clave)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(color.copy(alpha = 0.18f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("${conteo[clave] ?: 0} $etiqueta", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                lista.forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(color = DarkBorder)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(colorEstadoAsistencia(a.estado)))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(a.alumno ?: "Alumno", color = TextWhite, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val horas = listOfNotNull(
                                horaCorta(a.entrada)?.let { "Entrada $it" },
                                horaCorta(a.salida)?.let { "Salida $it" }
                            ).joinToString(" · ")
                            Text(
                                listOfNotNull(a.boleta, horas.ifBlank { null }).joinToString(" · "),
                                color = TextMuted,
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            a.estado?.uppercase() ?: "-",
                            color = colorEstadoAsistencia(a.estado),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

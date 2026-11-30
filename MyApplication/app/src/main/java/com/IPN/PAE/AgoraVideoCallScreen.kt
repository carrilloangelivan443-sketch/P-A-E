@file:Suppress("PackageName")

package com.IPN.PAE

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.IPN.PAE.api.Videollamadas
import com.IPN.PAE.api.models.CredencialesAgora
import com.IPN.PAE.data.SessionManager
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.DataStreamConfig
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.ScreenCaptureParameters
import io.agora.rtc2.video.VideoCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Respaldo por si el servidor no manda app_id (se configura en local.properties, no en el código).
 * El canal, el token y el uid SIEMPRE los asigna el servidor (ver api/Videollamadas.kt): sin token
 * válido nadie puede entrar a una clase ni hacerse pasar por el profesor.
 */
val AGORA_APP_ID: String = BuildConfig.AGORA_APP_ID

// Modelo de datos para participantes
data class MeetParticipant(
    val id: String,
    val name: String,
    val uid: Int? = null,
    val isLocal: Boolean = false,
    val isProfessor: Boolean = false,
    val isCameraOn: Boolean = true,
    val isMicOn: Boolean = true,
    val isSpeaking: Boolean = false,
    val isHandRaised: Boolean = false,
    val isSharingScreen: Boolean = false,
    val avatarBgColor: Color = Color(0xFF673AB7)
)

// Modelo para emojis flotantes en pantalla con posición horizontal aleatoria
data class FloatingEmoji(
    val id: Long = System.currentTimeMillis() + Random.nextLong(1, 100000),
    val emoji: String,
    val participantName: String,
    val startXRatio: Float = Random.nextFloat() * 0.7f + 0.15f
)

private val avatarPalette = listOf(
    Color(0xFF0F9D58), Color(0xFF4285F4), Color(0xFFDB4437), Color(0xFFF4B400),
    Color(0xFF673AB7), Color(0xFF00897B), Color(0xFFE91E63), Color(0xFF5C6BC0)
)

private fun avatarColorFor(uid: Int): Color = avatarPalette[Math.floorMod(uid, avatarPalette.size)]

// ==========================================
// FOTO DE PERFIL (se guarda en el teléfono y se comparte en miniatura con la clase)
// ==========================================
object ProfilePhotoStore {
    private const val SIZE_PX = 96
    private const val MAX_BYTES = 3000

    private fun file(context: Context, key: String): File {
        val safe = key.filter { it.isLetterOrDigit() }.ifBlank { "local" }
        return File(File(context.filesDir, "fotos_perfil"), "foto_$safe.jpg")
    }

    fun load(context: Context, key: String): ByteArray? = try {
        file(context, key).takeIf { it.exists() }?.readBytes()
    } catch (_: Exception) {
        null
    }

    /** Recorta al centro, reduce a 96x96 y comprime para que quepa en pocos mensajes de Agora. */
    suspend fun saveFromUri(context: Context, key: String, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(SIZE_PX * 4)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult ?: return@withContext null
            val src = (result.drawable as? BitmapDrawable)?.bitmap ?: return@withContext null
            val side = minOf(src.width, src.height)
            val cropped = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            val scaled = Bitmap.createScaledBitmap(cropped, SIZE_PX, SIZE_PX, true)

            var quality = 85
            var bytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                bytes = out.toByteArray()
                quality -= 10
            } while (bytes.size > MAX_BYTES && quality >= 25)

            val f = file(context, key)
            f.parentFile?.mkdirs()
            f.writeBytes(bytes)
            bytes
        } catch (_: Exception) {
            null
        }
    }

    fun decode(bytes: ByteArray?): ImageBitmap? = try {
        bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    } catch (_: Exception) {
        null
    }
}

// ==========================================
// CICLO DE VIDA DEL MOTOR DE AGORA
// Crear y destruir el motor es lento; se hace en un hilo aparte para no congelar la pantalla
// (antes RtcEngine.destroy() corría en el hilo principal y el botón de salir parecía no responder).
// Un solo hilo garantiza que una nueva llamada no se cree antes de terminar de cerrar la anterior.
// ==========================================
private val agoraExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "agora-engine").apply { isDaemon = true } }

/** Recibe los mensajes de datos de una parte de foto de perfil hasta tenerla completa. */
private class PhotoAssembly(val version: String, val total: Int) {
    val parts = arrayOfNulls<String>(total)
    fun isComplete() = parts.all { it != null }
}

@Composable
fun AgoraVideoCallContainer(
    idCurso: Int,
    credenciales: CredencialesAgora,
    channelName: String,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier,
    isHost: Boolean = false,
    displayName: String? = null,
    /** Alumno: el servidor indica que el profesor finalizó la clase. */
    onClassEnded: () -> Unit = {}
) {
    val context = LocalContext.current
    var hasPermissions by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val audioGranted = permissions[Manifest.permission.RECORD_AUDIO] ?: false
        val cameraGranted = permissions[Manifest.permission.CAMERA] ?: false
        hasPermissions = audioGranted && cameraGranted
        if (!hasPermissions) {
            Toast.makeText(context, "Se requieren permisos de cámara y micrófono para la videollamada.", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermissions) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.CAMERA
                )
            )
        }
    }

    // El botón "atrás" del teléfono también sale de la llamada (en lugar de cerrar la pantalla)
    BackHandler(onBack = onEndCall)

    if (hasPermissions) {
        AgoraVideoCallContent(
            idCurso = idCurso,
            credenciales = credenciales,
            channelName = channelName,
            isHost = isHost,
            displayName = displayName,
            onEndCall = onEndCall,
            onClassEnded = onClassEnded,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF202124))
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.VideocamOff,
                    contentDescription = null,
                    tint = Color(0xFFEA4335),
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Permisos necesarios no concedidos",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "El aula virtual requiere acceso a tu cámara y micrófono para ingresar a la videollamada.",
                    color = Color(0xFFBDC1C6),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.RECORD_AUDIO,
                                Manifest.permission.CAMERA
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8AB4F8)),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Text("Conceder Permisos", color = Color(0xFF202124), fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = onEndCall) {
                    Text("Salir", color = Color(0xFFF28B82), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Alumno: sala de espera + clase en vivo.
 * Pregunta al servidor cada 5 s si el profesor ya inició; en cuanto inicia, se une (lo que registra
 * la asistencia) y entra a la llamada con el canal, token y uid que da el servidor. Si el profesor
 * finaliza la clase, regresa a la sala de espera.
 */
@Composable
fun SalaClaseAlumno(
    idCurso: Int,
    channelName: String,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session = remember { SessionManager(context.applicationContext) }
    val myName = remember { session.getNombre()?.takeIf { it.isNotBlank() } ?: "Estudiante" }
    val photoKey = remember { session.getBoleta()?.takeIf { it.isNotBlank() } ?: myName }
    var myPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    val myPhoto = remember(myPhotoBytes) { ProfilePhotoStore.decode(myPhotoBytes) }
    LaunchedEffect(photoKey) {
        myPhotoBytes = withContext(Dispatchers.IO) { ProfilePhotoStore.load(context, photoKey) }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = ProfilePhotoStore.saveFromUri(context, photoKey, uri)
                if (bytes == null) Toast.makeText(context, "No se pudo cargar la imagen.", Toast.LENGTH_SHORT).show()
                else myPhotoBytes = bytes
            }
        }
    }

    var credenciales by remember { mutableStateOf<CredencialesAgora?>(null) }
    var classEnded by remember { mutableStateOf(false) }
    var sinConexion by remember { mutableStateOf(false) }
    var revisando by remember { mutableStateOf(true) }

    // Sala de espera: se consulta al servidor hasta que la clase esté en vivo.
    LaunchedEffect(credenciales) {
        if (credenciales != null) return@LaunchedEffect
        while (true) {
            Videollamadas.consultar(idCurso)
                .onSuccess { sesion ->
                    sinConexion = false
                    if (sesion?.enVivo == true) {
                        Videollamadas.unirse(idCurso)
                            .onSuccess { r ->
                                val estado = r.asistencia?.uppercase() ?: "PRESENTE"
                                Toast.makeText(context, "Asistencia registrada: $estado", Toast.LENGTH_LONG).show()
                                classEnded = false
                                credenciales = r.credenciales
                            }
                            .onFailure { e -> if (e !is Videollamadas.ClaseNoIniciada) sinConexion = true }
                    }
                }
                .onFailure { sinConexion = true }
            revisando = false
            if (credenciales != null) return@LaunchedEffect
            delay(5_000)
        }
    }

    val actuales = credenciales
    if (actuales != null) {
        // Al salir de la llamada (colgar, finalizar o cerrar la pantalla) se registra la salida.
        DisposableEffect(actuales) {
            onDispose { Videollamadas.salir(idCurso) }
        }
        AgoraVideoCallContainer(
            idCurso = idCurso,
            credenciales = actuales,
            channelName = channelName,
            isHost = false,
            onEndCall = onLeave,
            onClassEnded = {
                credenciales = null
                classEnded = true
            },
            modifier = modifier
        )
    } else {
        BackHandler(onBack = onLeave)
        WaitingForProfessorScreen(
            channelTitle = channelName.trim().ifBlank { "Aula Virtual" },
            myName = myName,
            myPhoto = myPhoto,
            isConnecting = revisando,
            connectionFailed = sinConexion,
            classEnded = classEnded,
            onChangePhoto = {
                try {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                } catch (_: Exception) {
                    Toast.makeText(context, "No se encontró una galería de fotos.", Toast.LENGTH_SHORT).show()
                }
            },
            onLeave = onLeave,
            modifier = modifier
        )
    }
}

@SuppressLint("NewApi", "ContextCastToActivity")
@Composable
private fun AgoraVideoCallContent(
    idCurso: Int,
    credenciales: CredencialesAgora,
    channelName: String,
    isHost: Boolean,
    displayName: String?,
    onEndCall: () -> Unit,
    onClassEnded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val scope = rememberCoroutineScope()

    // Datos de la sesión del usuario (nombre y clave para su foto de perfil)
    val session = remember { SessionManager(context.applicationContext) }
    val myName = remember(displayName) {
        displayName?.takeIf { it.isNotBlank() }
            ?: session.getNombre()?.takeIf { it.isNotBlank() }
            ?: if (isHost) "Profesor" else "Estudiante"
    }
    val photoKey = remember { session.getBoleta()?.takeIf { it.isNotBlank() } ?: myName }

    var rtcEngine by remember { mutableStateOf<RtcEngine?>(null) }
    var isJoined by remember { mutableStateOf(false) }
    var connectionFailed by remember { mutableStateOf(false) }

    // Alumno: cada cambio pide revisar en el servidor si la clase sigue en vivo
    var revisarClase by remember { mutableIntStateOf(0) }

    // Estados del usuario local
    var isMutedAudio by remember { mutableStateOf(false) }
    var isMutedVideo by remember { mutableStateOf(false) }
    var isSharingScreen by remember { mutableStateOf(false) }
    var isHandRaised by remember { mutableStateOf(false) }
    var pinnedParticipantId by remember { mutableStateOf<String?>(null) }

    // Emojis flotantes y menús
    var floatingEmojis by remember { mutableStateOf<List<FloatingEmoji>>(emptyList()) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showParticipantsList by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    // Fotos de perfil
    var localPhotoBytes by remember { mutableStateOf<ByteArray?>(null) }
    val localPhoto = remember(localPhotoBytes) { ProfilePhotoStore.decode(localPhotoBytes) }
    val remotePhotos: SnapshotStateMap<Int, ImageBitmap> = remember { mutableStateMapOf() }
    val remotePhotoVersions = remember { HashMap<Int, String>() }
    val photoAssemblies = remember { HashMap<Int, PhotoAssembly>() }

    LaunchedEffect(photoKey) {
        localPhotoBytes = withContext(Dispatchers.IO) { ProfilePhotoStore.load(context, photoKey) }
    }

    // Nombre formateado de la clase
    val formattedChannel = remember(channelName) {
        channelName.trim().ifBlank { "Aula Virtual" }
    }

    // Lista dinámica de participantes reales (inicia con el usuario local)
    var participants by remember {
        mutableStateOf(
            listOf(
                MeetParticipant(
                    id = "local",
                    name = "$myName (Tú)",
                    uid = 0,
                    isLocal = true,
                    isProfessor = isHost,
                    avatarBgColor = Color(0xFF3F51B5)
                )
            )
        )
    }

    // ---------- Mensajes de datos entre participantes (nombre, rol, cámara, foto) ----------
    val signal = remember { object { var streamId = -1; var infoJob: Job? = null; var photoJob: Job? = null } }

    fun sendMessage(text: String): Boolean {
        val engine = rtcEngine ?: return false
        if (!isJoined) return false
        return try {
            if (signal.streamId < 0) {
                signal.streamId = engine.createDataStream(DataStreamConfig().apply {
                    syncWithAudio = false
                    ordered = true
                })
            }
            signal.streamId >= 0 && engine.sendStreamMessage(signal.streamId, text.toByteArray(Charsets.UTF_8)) == 0
        } catch (_: Exception) {
            false
        }
    }

    fun photoVersion(bytes: ByteArray?): String =
        bytes?.contentHashCode()?.let { Integer.toHexString(it) } ?: "-"

    fun broadcastInfo(delayMs: Long = 150) {
        signal.infoJob?.cancel()
        signal.infoJob = scope.launch {
            delay(delayMs)
            val flags = listOf(
                if (isHost) "p" else "a",
                if (!isMutedVideo) "1" else "0",
                if (!isMutedAudio) "1" else "0",
                if (isHandRaised) "1" else "0",
                if (isSharingScreen) "1" else "0",
                photoVersion(localPhotoBytes)
            ).joinToString("|")
            sendMessage("I|$flags|${myName.replace('\n', ' ').take(60)}")
        }
    }

    fun broadcastPhoto(delayMs: Long = 1200) {
        signal.photoJob?.cancel()
        val bytes = localPhotoBytes ?: return
        signal.photoJob = scope.launch {
            delay(delayMs)
            val version = photoVersion(bytes)
            val chunks = Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(700)
            chunks.forEachIndexed { index, chunk ->
                sendMessage("P|$version|$index|${chunks.size}|$chunk")
                delay(220) // respetar el límite de envío de Agora (~6 KB/s)
            }
        }
    }

    fun handleStreamMessage(uid: Int, text: String) {
        when {
            text.startsWith("I|") -> {
                val parts = text.split("|", limit = 8)
                if (parts.size < 8) return
                val isProf = parts[1] == "p"
                val cam = parts[2] == "1"
                val mic = parts[3] == "1"
                val hand = parts[4] == "1"
                val share = parts[5] == "1"
                val version = parts[6]
                val name = parts[7].ifBlank { if (isProf) "Profesor" else "Participante" }
                val existing = participants.firstOrNull { it.uid == uid && !it.isLocal }
                val updated = (existing ?: MeetParticipant(id = "agora_$uid", name = name, uid = uid, avatarBgColor = avatarColorFor(uid)))
                    .copy(name = name, isProfessor = isProf, isCameraOn = cam, isMicOn = mic, isHandRaised = hand, isSharingScreen = share)
                participants = if (existing != null) participants.map { if (it === existing) updated else it } else participants + updated
                if (version == "-") {
                    remotePhotos.remove(uid)
                    remotePhotoVersions.remove(uid)
                }
            }
            text.startsWith("P|") -> {
                val parts = text.split("|", limit = 5)
                if (parts.size < 5) return
                val version = parts[1]
                val index = parts[2].toIntOrNull() ?: return
                val total = parts[3].toIntOrNull() ?: return
                if (total !in 1..40 || index !in 0 until total) return
                if (remotePhotoVersions[uid] == version) return // ya la tenemos
                val assembly = photoAssemblies[uid]?.takeIf { it.version == version && it.total == total }
                    ?: PhotoAssembly(version, total).also { photoAssemblies[uid] = it }
                assembly.parts[index] = parts[4]
                if (assembly.isComplete()) {
                    photoAssemblies.remove(uid)
                    val bytes = try {
                        Base64.decode(assembly.parts.joinToString(""), Base64.NO_WRAP)
                    } catch (_: Exception) {
                        null
                    }
                    ProfilePhotoStore.decode(bytes)?.let {
                        remotePhotos[uid] = it
                        remotePhotoVersions[uid] = version
                    }
                }
            }
        }
    }

    // Actualizar participante local en la lista dinámica y avisar a los demás
    LaunchedEffect(isMutedAudio, isMutedVideo, isSharingScreen, isHandRaised) {
        participants = participants.map { p ->
            if (p.isLocal) {
                p.copy(
                    isMicOn = !isMutedAudio,
                    isCameraOn = !isMutedVideo,
                    isSharingScreen = isSharingScreen,
                    isHandRaised = isHandRaised
                )
            } else p
        }
        broadcastInfo()
    }

    // Selector de foto de perfil
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = ProfilePhotoStore.saveFromUri(context, photoKey, uri)
                if (bytes == null) {
                    Toast.makeText(context, "No se pudo cargar la imagen.", Toast.LENGTH_SHORT).show()
                } else {
                    localPhotoBytes = bytes
                    broadcastInfo(0)
                    broadcastPhoto(300)
                }
            }
        }
    }
    val pickProfilePhoto = {
        try {
            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: Exception) {
            Toast.makeText(context, "No se encontró una galería de fotos.", Toast.LENGTH_SHORT).show()
        }
    }

    // Launcher para MediaProjection (Transmitir Pantalla)
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            try {
                val screenParams = ScreenCaptureParameters().apply {
                    captureAudio = true
                    captureVideo = true
                    videoCaptureParameters.width = 1280
                    videoCaptureParameters.height = 720
                    videoCaptureParameters.framerate = 15
                }
                rtcEngine?.startScreenCapture(screenParams)
                val options = ChannelMediaOptions().apply {
                    publishCameraTrack = false
                    publishScreenCaptureVideo = true
                    publishScreenCaptureAudio = true
                    publishMicrophoneTrack = !isMutedAudio
                }
                rtcEngine?.updateChannelMediaOptions(options)
                isSharingScreen = true
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Función para activar / desactivar transmisión de pantalla
    val toggleScreenShare = {
        if (!isSharingScreen) {
            try {
                val mediaProjectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                val intent = mediaProjectionManager.createScreenCaptureIntent()
                mediaProjectionLauncher.launch(intent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        } else {
            try {
                rtcEngine?.stopScreenCapture()
                val options = ChannelMediaOptions().apply {
                    publishCameraTrack = !isMutedVideo
                    publishScreenCaptureVideo = false
                    publishScreenCaptureAudio = false
                    publishMicrophoneTrack = !isMutedAudio
                }
                rtcEngine?.updateChannelMediaOptions(options)
                isSharingScreen = false
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Alumno: revisa en el servidor si la clase sigue en vivo (cada 15 s, y de inmediato si el
    // profesor salió). Si el profesor la finalizó, se regresa a la sala de espera.
    LaunchedEffect(revisarClase) {
        if (isHost) return@LaunchedEffect
        if (revisarClase > 0) delay(1500) // dar tiempo a que el servidor registre el cierre
        while (true) {
            Videollamadas.consultar(idCurso).onSuccess { sesion ->
                if (sesion?.enVivo != true) {
                    onClassEnded()
                    return@LaunchedEffect
                }
            }
            delay(15_000)
        }
    }

    // Inicializar Motor RTC de Agora (en segundo plano)
    DisposableEffect(credenciales) {
        val disposedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        var createdEngine: RtcEngine? = null // solo se usa dentro de agoraExecutor

        // Pide un token nuevo al servidor y se lo pasa a Agora sin salir del canal.
        val renovando = java.util.concurrent.atomic.AtomicBoolean(false)
        fun renovarToken() {
            if (disposedFlag.get() || !renovando.compareAndSet(false, true)) return
            scope.launch {
                Videollamadas.renovarToken(idCurso)
                    .onSuccess { nuevas -> if (!disposedFlag.get()) rtcEngine?.renewToken(nuevas.token) }
                    .onFailure { e ->
                        if (e is Videollamadas.ClaseNoIniciada) {
                            if (!isHost) onClassEnded()
                        } else if (!disposedFlag.get()) {
                            Toast.makeText(context, "No se pudo renovar la conexión: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                renovando.set(false)
            }
        }

        val eventHandler = object : IRtcEngineEventHandler() {
            // Agora avisa ~30 s antes de que venza el token.
            override fun onTokenPrivilegeWillExpire(token: String?) {
                mainHandler.post { renovarToken() }
            }

            // El token ya venció (por ejemplo, si el aviso anterior no alcanzó a renovarlo).
            override fun onRequestToken() {
                mainHandler.post { renovarToken() }
            }

            override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    isJoined = true
                    connectionFailed = false
                    broadcastInfo(300)
                    broadcastPhoto(800)
                }
            }

            override fun onConnectionStateChanged(state: Int, reason: Int) {
                mainHandler.post {
                    if (!disposedFlag.get() && state == Constants.CONNECTION_STATE_FAILED) connectionFailed = true
                }
            }

            override fun onUserJoined(uid: Int, elapsed: Int) {
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    // Agregar nuevo participante sin perder su nombre si ya lo conocíamos
                    if (participants.none { it.uid == uid && !it.isLocal }) {
                        participants = participants + MeetParticipant(
                            id = "agora_$uid",
                            name = "Participante",
                            uid = uid,
                            avatarBgColor = avatarColorFor(uid)
                        )
                    }
                    // Presentarnos ante quien acaba de llegar
                    broadcastInfo(400)
                    broadcastPhoto(1500)
                }
            }

            override fun onUserOffline(uid: Int, reason: Int) {
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    val eraProfesor = participants.any { it.uid == uid && !it.isLocal && it.isProfessor }
                    participants = participants.filterNot { it.uid == uid && !it.isLocal }
                    remotePhotos.remove(uid)
                    remotePhotoVersions.remove(uid)
                    photoAssemblies.remove(uid)
                    // Si el profesor salió (y no fue solo una caída de internet), se pregunta al
                    // servidor si finalizó la clase; si es así, los alumnos vuelven a la sala de espera.
                    if (eraProfesor && !isHost && reason != Constants.USER_OFFLINE_DROPPED) {
                        revisarClase++
                    }
                }
            }

            override fun onRemoteVideoStateChanged(uid: Int, state: Int, reason: Int, elapsed: Int) {
                val cameraOn = when {
                    reason == Constants.REMOTE_VIDEO_STATE_REASON_REMOTE_MUTED -> false
                    reason == Constants.REMOTE_VIDEO_STATE_REASON_REMOTE_UNMUTED -> true
                    state == Constants.REMOTE_VIDEO_STATE_DECODING -> true
                    else -> null
                } ?: return
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    participants = participants.map { p ->
                        if (!p.isLocal && p.uid == uid && p.isCameraOn != cameraOn) p.copy(isCameraOn = cameraOn) else p
                    }
                }
            }

            override fun onRemoteAudioStateChanged(uid: Int, state: Int, reason: Int, elapsed: Int) {
                val micOn = when (reason) {
                    Constants.REMOTE_AUDIO_REASON_REMOTE_MUTED -> false
                    Constants.REMOTE_AUDIO_REASON_REMOTE_UNMUTED -> true
                    else -> null
                } ?: return
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    participants = participants.map { p ->
                        if (!p.isLocal && p.uid == uid && p.isMicOn != micOn) p.copy(isMicOn = micOn) else p
                    }
                }
            }

            override fun onStreamMessage(uid: Int, streamId: Int, data: ByteArray?) {
                val text = data?.toString(Charsets.UTF_8) ?: return
                mainHandler.post {
                    if (!disposedFlag.get()) handleStreamMessage(uid, text)
                }
            }

            override fun onAudioVolumeIndication(speakers: Array<out AudioVolumeInfo>?, totalVolume: Int) {
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    val speakingUids = speakers?.filter { it.volume > 8 }?.map { if (it.uid == 0) "local" else "agora_${it.uid}" }?.toSet() ?: emptySet()
                    val updated = participants.map { p ->
                        val isSpeakingNow = speakingUids.contains(p.id) || (p.isLocal && !isMutedAudio && totalVolume > 12)
                        if (p.isSpeaking != isSpeakingNow) p.copy(isSpeaking = isSpeakingNow) else p
                    }
                    if (updated != participants) participants = updated
                }
            }

            override fun onError(errorCode: Int) {
                // Silencioso o log interno sin alerta emergente
            }
        }

        val appContext = context.applicationContext
        agoraExecutor.execute {
            if (disposedFlag.get()) return@execute
            try {
                val config = RtcEngineConfig().apply {
                    mContext = appContext
                    mAppId = credenciales.appId.ifBlank { AGORA_APP_ID }
                    mEventHandler = eventHandler
                }
                val engine = RtcEngine.create(config)
                createdEngine = engine
                engine.enableVideo()
                engine.enableAudio()
                engine.enableAudioVolumeIndication(200, 3, true)
                engine.setChannelProfile(Constants.CHANNEL_PROFILE_LIVE_BROADCASTING)
                // Profesor y alumnos entran transmitiendo: el servidor solo entrega token cuando la
                // clase ya está en vivo (la sala de espera del alumno vive fuera de la llamada).
                engine.startPreview()
                val options = ChannelMediaOptions().apply {
                    channelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
                    clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                    publishCameraTrack = true
                    publishMicrophoneTrack = true
                    autoSubscribeAudio = true
                    autoSubscribeVideo = true
                }
                // Canal, token y uid exactamente como los dio el servidor (si no coinciden, Agora rechaza el token).
                val result = engine.joinChannel(credenciales.token, credenciales.canal, credenciales.uid, options)
                mainHandler.post {
                    if (disposedFlag.get()) return@post
                    rtcEngine = engine
                    if (result < 0) connectionFailed = true
                }
            } catch (e: Exception) {
                e.printStackTrace()
                mainHandler.post { if (!disposedFlag.get()) connectionFailed = true }
            }
        }

        onDispose {
            disposedFlag.set(true)
            signal.infoJob?.cancel()
            signal.photoJob?.cancel()
            rtcEngine = null
            agoraExecutor.execute {
                try {
                    createdEngine?.apply {
                        stopScreenCapture()
                        stopPreview()
                        leaveChannel()
                    }
                    if (createdEngine != null) RtcEngine.destroy()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                createdEngine = null
            }
        }
    }

    if (connectionFailed) {
        WaitingForProfessorScreen(
            channelTitle = formattedChannel,
            myName = myName,
            myPhoto = localPhoto,
            isConnecting = false,
            connectionFailed = true,
            classEnded = false,
            onChangePhoto = pickProfilePhoto,
            onLeave = onEndCall,
            modifier = modifier
        )
        return
    }

    // Identificar si alguien está transmitiendo pantalla (local o remoto)
    val presenter = remember(participants, isSharingScreen) {
        participants.firstOrNull { it.isSharingScreen } ?: if (isSharingScreen) participants.firstOrNull { it.isLocal } else null
    }

    val isScreenSharingActive = presenter != null || isSharingScreen
    val photoFor: (MeetParticipant) -> ImageBitmap? = { p -> if (p.isLocal) localPhoto else p.uid?.let { remotePhotos[it] } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF18191B))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. BARRA SUPERIOR (GOOGLE MEET HEADER)
            GoogleMeetTopBar(
                channelTitle = formattedChannel,
                participantCount = participants.size,
                onOpenParticipants = { showParticipantsList = true }
            )

            // CONTENIDO PRINCIPAL: TRANSMISIÓN O PARRILLA 2 x 3 DE PARTICIPANTES
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                if (isScreenSharingActive) {
                    // ==========================================
                    // MODO TRANSMISIÓN: SOLO MOSTRAR LO QUE SE TRANSMITE
                    // ==========================================
                    val activePresenter = presenter ?: participants.first { it.isLocal }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF202124))
                    ) {
                        if (activePresenter.isLocal && isSharingScreen) {
                            // VISTA DE LA PANTALLA TRANSMITIDA POR EL USUARIO LOCAL
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF282A2D)),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PresentToAll,
                                        contentDescription = null,
                                        tint = Color(0xFF8AB4F8),
                                        modifier = Modifier.size(72.dp)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Estás presentando tu pantalla a la clase",
                                        color = Color.White,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "Los demás participantes están viendo lo que compartes.",
                                        color = Color(0xFFBDC1C6),
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else if (activePresenter.uid != null && rtcEngine != null) {
                            // VISTA DE VIDEO/PANTALLA DEL PARTICIPANTE EN ESCENARIO
                            val engine = rtcEngine
                            key(activePresenter.uid) {
                                AndroidView(
                                    factory = { ctx ->
                                        TextureView(ctx).apply {
                                            engine?.setupRemoteVideo(VideoCanvas(this, VideoCanvas.RENDER_MODE_FIT, activePresenter.uid))
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        // TÍTULO DE TRANSMISIÓN
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PresentToAll,
                                contentDescription = null,
                                tint = Color(0xFF8AB4F8),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Transmisión en vivo • ${activePresenter.name}",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // BANNER ESTILO GOOGLE MEET (SOLO SI SE TRANSMITE PANTALLA)
                        if (isSharingScreen) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp),
                                shape = RoundedCornerShape(24.dp),
                                color = Color(0xFF202124).copy(alpha = 0.95f),
                                tonalElevation = 6.dp,
                                shadowElevation = 4.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PausePresentation,
                                        contentDescription = null,
                                        tint = Color(0xFFBDC1C6),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "pae.edu.mx está compartiendo tu pantalla.",
                                        color = Color(0xFFE8EAED),
                                        fontSize = 12.sp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Button(
                                        onClick = { toggleScreenShare() },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1A73E8)),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text("Dejar de compartir", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // ==========================================
                    // MODO NORMAL: PARRILLA 2 x 3 DE PARTICIPANTES VISIBLES
                    // (el profesor siempre aparece primero, después tú)
                    // ==========================================
                    val ordered = participants.sortedWith(
                        compareByDescending<MeetParticipant> { it.isProfessor }.thenByDescending { it.isLocal }
                    )
                    val hasMore = ordered.size > 6
                    val displayList = if (hasMore) ordered.take(5) else ordered.take(6)
                    val remainingCount = (ordered.size - displayList.size).coerceAtLeast(0)

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(displayList, key = { it.id }) { participant ->
                            ParticipantTile(
                                participant = participant,
                                photo = photoFor(participant),
                                rtcEngine = rtcEngine,
                                isPinned = pinnedParticipantId == participant.id,
                                onTogglePin = {
                                    pinnedParticipantId = if (pinnedParticipantId == participant.id) null else participant.id
                                },
                                modifier = Modifier.height(170.dp)
                            )
                        }

                        // TARJETA "+N MÁS" SI HAY MÁS DE 6 PARTICIPANTES
                        if (remainingCount > 0) {
                            item {
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(170.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { showParticipantsList = true },
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFF282A2D)),
                                    border = BorderStroke(1.dp, Color(0x22FFFFFF))
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                ordered.drop(displayList.size).take(3).forEach { p ->
                                                    ParticipantAvatar(
                                                        name = p.name,
                                                        photo = photoFor(p),
                                                        bgColor = p.avatarBgColor,
                                                        size = 36.dp,
                                                        fontSize = 14.sp,
                                                        modifier = Modifier.border(2.dp, Color(0xFF282A2D), CircleShape)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Text(
                                                text = "+$remainingCount más",
                                                color = Color.White,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "Ver lista completa",
                                                color = Color(0xFF8AB4F8),
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // BARRA DE CONTROLES INFERIOR (CONTROLES FLOTANTES MEET)
            GoogleMeetBottomToolbar(
                isMutedAudio = isMutedAudio,
                isMutedVideo = isMutedVideo,
                isSharingScreen = isSharingScreen,
                isHandRaised = isHandRaised,
                onToggleAudio = {
                    isMutedAudio = !isMutedAudio
                    rtcEngine?.muteLocalAudioStream(isMutedAudio)
                },
                onToggleVideo = {
                    isMutedVideo = !isMutedVideo
                    rtcEngine?.muteLocalVideoStream(isMutedVideo)
                },
                onToggleScreenShare = { toggleScreenShare() },
                onToggleHandRaised = {
                    isHandRaised = !isHandRaised
                },
                onOpenEmojiPicker = { showEmojiPicker = !showEmojiPicker },
                onMoreOptions = { showMoreMenu = true },
                // La limpieza del motor (salir del canal y liberarlo) se hace en segundo plano al cerrar la pantalla
                onEndCall = onEndCall
            )
        }

        // OVERLAY DE EMOJIS FLOTANTES ANIMADOS
        floatingEmojis.forEach { emoji ->
            key(emoji.id) {
                AnimatedFloatingEmoji(
                    emoji = emoji,
                    onFinished = {
                        floatingEmojis = floatingEmojis.filterNot { it.id == emoji.id }
                    }
                )
            }
        }

        // SELECTOR DE REACCIONES EMOJI FLOTANTE
        if (showEmojiPicker) {
            EmojiReactionPicker(
                onEmojiSelected = { emojiStr ->
                    floatingEmojis = floatingEmojis + FloatingEmoji(emoji = emojiStr, participantName = "Tú")
                    showEmojiPicker = false
                },
                onDismiss = { showEmojiPicker = false },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 88.dp)
            )
        }

        // DIÁLOGO DE LISTA DE PARTICIPANTES
        if (showParticipantsList) {
            ParticipantsListModal(
                participants = participants.sortedWith(
                    compareByDescending<MeetParticipant> { it.isProfessor }.thenByDescending { it.isLocal }
                ),
                photoFor = photoFor,
                onDismiss = { showParticipantsList = false }
            )
        }

        // MENÚ DE MÁS OPCIONES
        if (showMoreMenu) {
            MoreOptionsMenuModal(
                onDismiss = { showMoreMenu = false },
                onSwitchCamera = { rtcEngine?.switchCamera() },
                onToggleScreenShare = {
                    showMoreMenu = false
                    toggleScreenShare()
                },
                onChangePhoto = {
                    showMoreMenu = false
                    pickProfilePhoto()
                }
            )
        }
    }
}

// ==========================================
// COMPONENTE: SALA DE ESPERA (EL PROFESOR AÚN NO INICIA LA CLASE)
// ==========================================
@Composable
private fun WaitingForProfessorScreen(
    channelTitle: String,
    myName: String,
    myPhoto: ImageBitmap?,
    isConnecting: Boolean,
    connectionFailed: Boolean,
    classEnded: Boolean,
    onChangePhoto: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waiting")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val title: String
    val message: String
    when {
        connectionFailed -> {
            title = "No pudimos conectar con el aula"
            message = "Revisa tu conexión a internet y vuelve a intentarlo."
        }
        classEnded -> {
            title = "El profesor finalizó la clase"
            message = "Puedes salir o quedarte aquí; si el profesor la reanuda, entrarás automáticamente."
        }
        else -> {
            title = "¡Oh! Parece que el profesor no ha iniciado la clase"
            message = "Espera a que lo haga. Entrarás automáticamente en cuanto inicie la sesión."
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF18191B))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = channelTitle,
                color = Color(0xFFBDC1C6),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(28.dp))

            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(130.dp)) {
                if (!connectionFailed) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .graphicsLayer {
                                scaleX = pulse
                                scaleY = pulse
                            }
                            .clip(CircleShape)
                            .background(Color(0xFF8AB4F8).copy(alpha = 0.15f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF282A2D)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            connectionFailed -> Icons.Default.WifiOff
                            classEnded -> Icons.Default.EventBusy
                            else -> Icons.Default.HourglassTop
                        },
                        contentDescription = null,
                        tint = if (connectionFailed) Color(0xFFF28B82) else Color(0xFF8AB4F8),
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                color = Color(0xFFBDC1C6),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            if (!connectionFailed) {
                Spacer(modifier = Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        color = Color(0xFF8AB4F8),
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isConnecting) "Conectando al aula…" else "Esperando al profesor…",
                        color = Color(0xFFE8EAED),
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Tarjeta con tu perfil: así te verán cuando apagues la cámara
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF202124),
                border = BorderStroke(1.dp, Color(0x22FFFFFF))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ParticipantAvatar(
                        name = myName,
                        photo = myPhoto,
                        bgColor = Color(0xFF3F51B5),
                        size = 40.dp,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f, fill = false)) {
                        Text(myName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Así te verán con la cámara apagada", color = Color(0xFFBDC1C6), fontSize = 11.sp)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onChangePhoto) {
                        Text(if (myPhoto == null) "Poner foto" else "Cambiar", color = Color(0xFF8AB4F8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onLeave,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEA4335)),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Icon(Icons.Default.CallEnd, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Salir", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// ==========================================
// COMPONENTE: AVATAR (FOTO DE PERFIL O INICIAL)
// ==========================================
@Composable
private fun ParticipantAvatar(
    name: String,
    photo: ImageBitmap?,
    bgColor: Color,
    size: Dp,
    fontSize: TextUnit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            Image(
                bitmap = photo,
                contentDescription = "Foto de perfil de $name",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.trim().take(1).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize
            )
        }
    }
}

// ==========================================
// COMPONENTE: BARRA SUPERIOR EN LA LLAMADA
// ==========================================
@Composable
private fun GoogleMeetTopBar(
    channelTitle: String,
    participantCount: Int,
    onOpenParticipants: () -> Unit
) {
    val currentTime = remember {
        val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
        sdf.format(Date())
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = channelTitle,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34A853))
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Clase en vivo • pae-aula-meet",
                    color = Color(0xFFBDC1C6),
                    fontSize = 11.sp
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = onOpenParticipants,
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF282A2D)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.People,
                        contentDescription = "Participantes",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "$participantCount",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = currentTime,
                color = Color(0xFFE8EAED),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// ==========================================
// COMPONENTE: ONDAS/ESPECTRO ANIMADO DE AUDIO
// ==========================================
@Composable
private fun SpeakingAudioBars(modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "audioBars")

    val h1 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(280, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "h1"
    )
    val h2 by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(210, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "h2"
    )
    val h3 by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(320, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "h3"
    )

    Row(
        modifier = modifier.padding(horizontal = 3.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h1)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF34A853))
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h2)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF34A853))
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight(h3)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF34A853))
        )
    }
}

// ==========================================
// COMPONENTE: TARJETA DE PARTICIPANTE
// ==========================================
@Composable
private fun ParticipantTile(
    participant: MeetParticipant,
    photo: ImageBitmap?,
    rtcEngine: RtcEngine?,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        isPinned -> Color(0xFF8AB4F8)
        participant.isSpeaking -> Color(0xFF34A853)
        else -> Color.Transparent
    }
    val strokeWidth = if (isPinned || participant.isSpeaking) 3.dp else 0.dp

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(strokeWidth, borderColor, RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF202124)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // VIDEO STREAM O FOTO DE PERFIL
            // (TextureView en lugar de SurfaceView: respeta las esquinas redondeadas y no se dibuja
            //  encima de la barra de controles)
            val showVideo = rtcEngine != null && (participant.isCameraOn || participant.isSharingScreen)
            if (showVideo && participant.isLocal) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            rtcEngine?.setupLocalVideo(VideoCanvas(this, VideoCanvas.RENDER_MODE_HIDDEN, 0))
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (showVideo && participant.uid != null) {
                key(participant.uid) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                rtcEngine?.setupRemoteVideo(VideoCanvas(this, VideoCanvas.RENDER_MODE_HIDDEN, participant.uid))
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                // VISTA CON FOTO DE PERFIL (O INICIAL) SI LA CÁMARA ESTÁ APAGADA
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(participant.avatarBgColor.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    ParticipantAvatar(
                        name = participant.name,
                        photo = photo,
                        bgColor = participant.avatarBgColor,
                        size = if (photo != null) 76.dp else 52.dp,
                        fontSize = 22.sp,
                        modifier = if (photo != null) Modifier.border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape) else Modifier
                    )
                }
            }

            // ICONO O ESPECTRO ANIMADO DE MICRÓFONO EN ESQUINA SUPERIOR DERECHA
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            !participant.isMicOn -> Color(0xFF302345).copy(alpha = 0.95f)
                            participant.isSpeaking -> Color(0xFF1E3A2B).copy(alpha = 0.95f)
                            else -> Color.Black.copy(alpha = 0.6f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (!participant.isMicOn) {
                    Icon(
                        imageVector = Icons.Default.MicOff,
                        contentDescription = null,
                        tint = Color(0xFFF28B82),
                        modifier = Modifier.size(15.dp)
                    )
                } else if (participant.isSpeaking) {
                    SpeakingAudioBars(modifier = Modifier.height(14.dp))
                } else {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = null,
                        tint = Color(0xFF8AB4F8),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // INDICADOR DE MANO LEVANTADA
            if (participant.isHandRaised) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF9AB00)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✋", fontSize = 13.sp)
                }
            }

            // NOMBRE DEL PARTICIPANTE EN ESQUINA INFERIOR IZQUIERDA
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (participant.isProfessor) {
                    Icon(
                        imageVector = Icons.Default.School,
                        contentDescription = "Profesor",
                        tint = Color(0xFFF9AB00),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    text = participant.name,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // BOTÓN DE PIN AL HACER CLICK EN LA TARJETA
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { onTogglePin() }
            )
        }
    }
}

// ==========================================
// COMPONENTE: BARRA DE CONTROLES FLOTANTE MEET
// ==========================================
@Composable
private fun GoogleMeetBottomToolbar(
    isMutedAudio: Boolean,
    isMutedVideo: Boolean,
    isSharingScreen: Boolean,
    isHandRaised: Boolean,
    onToggleAudio: () -> Unit,
    onToggleVideo: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onToggleHandRaised: () -> Unit,
    onOpenEmojiPicker: () -> Unit,
    onMoreOptions: () -> Unit,
    onEndCall: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        shape = RoundedCornerShape(32.dp),
        color = Color(0xFF202124),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Cada botón ocupa una parte igual del ancho: en pantallas angostas se encogen
            // en lugar de empujar fuera de la pantalla el botón de salir.
            val slot = Modifier.weight(1f)

            // 1. Micrófono
            MeetControlButton(
                icon = if (isMutedAudio) Icons.Default.MicOff else Icons.Default.Mic,
                isActive = !isMutedAudio,
                isDanger = isMutedAudio,
                onClick = onToggleAudio,
                contentDescription = "Micrófono",
                modifier = slot
            )

            // 2. Cámara
            MeetControlButton(
                icon = if (isMutedVideo) Icons.Default.VideocamOff else Icons.Default.Videocam,
                isActive = !isMutedVideo,
                isDanger = isMutedVideo,
                onClick = onToggleVideo,
                contentDescription = "Cámara",
                modifier = slot
            )

            // 3. Transmitir Pantalla (Screen Share)
            MeetControlButton(
                icon = Icons.Default.PresentToAll,
                isActive = isSharingScreen,
                activeColor = Color(0xFF8AB4F8),
                onClick = onToggleScreenShare,
                contentDescription = "Transmitir pantalla",
                modifier = slot
            )

            // 4. Reacciones Emoji
            MeetControlButton(
                icon = Icons.Default.SentimentSatisfiedAlt,
                isActive = false,
                onClick = onOpenEmojiPicker,
                contentDescription = "Reacciones",
                modifier = slot
            )

            // 5. Levantar la mano
            MeetControlButton(
                icon = Icons.Default.PanTool,
                isActive = isHandRaised,
                activeColor = Color(0xFFF9AB00),
                onClick = onToggleHandRaised,
                contentDescription = "Levantar la mano",
                modifier = slot
            )

            // 6. Más opciones (3 Puntos)
            MeetControlButton(
                icon = Icons.Default.MoreVert,
                isActive = false,
                onClick = onMoreOptions,
                contentDescription = "Más opciones",
                modifier = slot
            )

            // 7. Colgar / Salir de la Clase
            Box(modifier = slot, contentAlignment = Alignment.Center) {
                IconButton(
                    onClick = onEndCall,
                    modifier = Modifier
                        .size(48.dp)
                        .background(Color(0xFFEA4335), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.CallEnd,
                        contentDescription = "Salir de la clase",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MeetControlButton(
    icon: ImageVector,
    isActive: Boolean,
    isDanger: Boolean = false,
    activeColor: Color = Color(0xFF3C4043),
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isDanger -> Color(0xFFEA4335)
        isActive -> activeColor
        else -> Color(0xFF3C4043)
    }

    val iconColor = when {
        isDanger -> Color.White
        isActive && activeColor == Color(0xFF8AB4F8) -> Color(0xFF202124)
        isActive && activeColor == Color(0xFFF9AB00) -> Color(0xFF202124)
        else -> Color.White
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(44.dp)
                .background(bgColor, CircleShape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ==========================================
// COMPONENTE: PANEL DE REACCIONES EMOJI
// ==========================================
@Composable
private fun EmojiReactionPicker(
    onEmojiSelected: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable { onDismiss() }
    ) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF3C4043),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val emojis = listOf("👍", "👏", "💖", "😂", "😮", "🎉")
                emojis.forEach { emoji ->
                    Text(
                        text = emoji,
                        fontSize = 26.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onEmojiSelected(emoji) }
                            .padding(6.dp)
                    )
                }
            }
        }
    }
}

// ==========================================
// COMPONENTE: ANIMACIÓN DE EMOJIS FLOTANTES
// ==========================================
@Composable
private fun AnimatedFloatingEmoji(
    emoji: FloatingEmoji,
    onFinished: () -> Unit
) {
    val animY = remember { Animatable(0f) }
    val animAlpha = remember { Animatable(1f) }
    val animScale = remember { Animatable(0.4f) }

    LaunchedEffect(emoji.id) {
        launch {
            animScale.animateTo(
                targetValue = 1.3f,
                animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
            )
            animScale.animateTo(
                targetValue = 1.0f,
                animationSpec = tween(durationMillis = 300)
            )
        }
        launch {
            animY.animateTo(
                targetValue = -550f,
                animationSpec = tween(durationMillis = 2400, easing = LinearOutSlowInEasing)
            )
        }
        launch {
            delay(1400)
            animAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 1000, easing = LinearEasing)
            )
            onFinished()
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize()
    ) {
        val xPos = maxWidth * emoji.startXRatio

        Box(
            modifier = Modifier
                .offset(x = xPos, y = maxHeight - 120.dp + animY.value.dp)
                .graphicsLayer {
                    alpha = animAlpha.value
                    scaleX = animScale.value
                    scaleY = animScale.value
                }
        ) {
            Text(
                text = emoji.emoji,
                fontSize = 42.sp
            )
        }
    }
}

// ==========================================
// COMPONENTE: MODAL LISTA DE PARTICIPANTES
// ==========================================
@Composable
private fun ParticipantsListModal(
    participants: List<MeetParticipant>,
    photoFor: (MeetParticipant) -> ImageBitmap?,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF282A2D),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Participantes (${participants.size})",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White)
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 350.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(participants, key = { it.id }) { p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ParticipantAvatar(
                            name = p.name,
                            photo = photoFor(p),
                            bgColor = p.avatarBgColor,
                            size = 36.dp,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            if (p.isProfessor) {
                                Text("Profesor", color = Color(0xFFF9AB00), fontSize = 11.sp)
                            }
                            if (p.isSharingScreen) {
                                Text("Presentando pantalla", color = Color(0xFF8AB4F8), fontSize = 11.sp)
                            }
                        }
                        if (p.isHandRaised) {
                            Text("✋", fontSize = 14.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Icon(
                            imageVector = if (p.isMicOn) Icons.Default.Mic else Icons.Default.MicOff,
                            contentDescription = null,
                            tint = if (p.isMicOn) Color(0xFF8AB4F8) else Color(0xFFEA4335),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CERRAR", color = Color(0xFF8AB4F8))
            }
        }
    )
}

// ==========================================
// COMPONENTE: MODAL MÁS OPCIONES
// ==========================================
@Composable
private fun MoreOptionsMenuModal(
    onDismiss: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onChangePhoto: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF282A2D),
        title = {
            Text("Opciones de la llamada", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            onSwitchCamera()
                            onDismiss()
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.SwitchCamera, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text("Cambiar cámara", color = Color.White, fontSize = 14.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onToggleScreenShare() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PresentToAll, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text("Compartir pantalla", color = Color.White, fontSize = 14.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onChangePhoto() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AccountCircle, contentDescription = null, tint = Color.White)
                    Spacer(modifier = Modifier.width(16.dp))
                    Text("Cambiar foto de perfil", color = Color.White, fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCELAR", color = Color(0xFF8AB4F8))
            }
        }
    )
}

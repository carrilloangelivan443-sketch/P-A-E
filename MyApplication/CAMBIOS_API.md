# Cambios: conexión de la app con el servidor PAE

La app ahora usa la API del servidor: https://pae.tail98eed5.ts.net/api/

## Archivos nuevos
- `app/src/main/java/com/IPN/PAE/PaeApplication.kt` — inicializa el cliente de red al abrir la app.
- `app/src/main/java/com/IPN/PAE/api/PaeApi.kt` — rutas reales de la API (login, yo, cursos, anuncios).
- `app/src/main/java/com/IPN/PAE/api/PaeApiAdapter.kt` — traduce entre las pantallas y la API.
- `app/src/main/java/com/IPN/PAE/api/models/PaeModels.kt` — modelos de datos de la API.

## Archivos modificados
- `app/build.gradle.kts` — BASE_URL apunta al servidor (antes: túnel temporal de Cloudflare).
- `app/src/main/AndroidManifest.xml` — se registró `PaeApplication`.
- `app/src/main/java/com/IPN/PAE/api/RetrofitClient.kt` — agrega el token (Authorization: Bearer) en cada petición.
- `app/src/main/java/com/IPN/PAE/PortalProfesoresActivity.kt` — las clases del profesor vienen de la API (antes era una lista fija).

## Qué funciona con la base real
- Inicio de sesión de alumnos (boleta) y profesores (usuario).
- Mis Clases (materias, profesor, aula y horario).
- Calificaciones (parciales y final).
- Novedades de cada materia, y publicar anuncios desde el portal de profesores.

## Pendiente
- Kárdex y Reinscripción siguen con datos de ejemplo (la API ya tiene /kardex).
- Tareas y asistencia automática (la API ya las tiene, falta la pantalla).
- La carpeta `backend/` es el backend anterior y ya no se usa; el nuevo vive en el servidor.

## Fusión con PAE_conectado_actualizado.zip (27-11-2026)
Se trajo del zip: tareas (alumno y profesor), kárdex real, editar/eliminar anuncios con adjuntos,
videollamadas con token del servidor, asistencia, autoactualización y cierre de sesión al recibir 401.
Se conservó de la rama `videollamada-sala-espera`: la sala de espera y la interfaz tipo Meet,
favoritos, filtros de Mis Clases y la pantalla de Anuncios.

Otros arreglos:
- Girar el teléfono ya no corta la clase en vivo ni reabre el Portal Docente.
- La videollamada del alumno ocupa toda la pantalla (cambiar de pestaña ya no la corta).
- Agora: ya no se entra sin token ni con el UID fijo del profesor; el App ID de respaldo va en
  `local.properties` (`AGORA_APP_ID=...`).
- Anuncios: datos reales de todas las materias y respeta el tema; la pestaña de tráfico abre
  Google Maps en lugar de mostrar alertas inventadas.
- Reinscripción muestra el estatus real (`/yo`); se quitaron datos de ejemplo de Tareas y del detalle de materia.
- Se quitó el SDK de Facebook (no se usaba), los permisos de ubicación y `google-services.json` del repo.

package com.IPN.PAE.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Gestor de sesiones para persistencia local de token y datos de usuario de forma segura.
 * Utiliza EncryptedSharedPreferences respaldado por Android Keystore para cifrar el token de sesión.
 * NUNCA almacena contraseñas.
 */
class SessionManager(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPreferences(context)

    companion object {
        private const val PREF_NAME = "SesionIPN_Secure"
        private const val KEY_TOKEN = "token"
        private const val KEY_ROL = "rol"
        private const val KEY_BOLETA = "boleta"
        private const val KEY_NOMBRE = "nombre"
        private const val KEY_GRUPO = "grupo"
        private const val KEY_HORARIO = "horario"
        private const val KEY_HORARIO_URL = "horarioUrl"

        private fun openEncrypted(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREF_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }

        private fun createEncryptedPreferences(context: Context): SharedPreferences {
            return try {
                openEncrypted(context)
            } catch (primerError: Exception) {
                // Lo más común es un archivo cifrado con una llave que ya no existe (p. ej. datos
                // restaurados de otro teléfono): se borra la sesión guardada y se vuelve a intentar.
                // El usuario solo tendrá que iniciar sesión de nuevo.
                try {
                    context.deleteSharedPreferences(PREF_NAME)
                    openEncrypted(context)
                } catch (_: Exception) {
                    // Último recurso (emuladores sin Keystore): preferencias privadas sin cifrar.
                    android.util.Log.w("SessionManager", "Keystore no disponible; la sesión se guarda sin cifrar", primerError)
                    context.getSharedPreferences(PREF_NAME + "_plano", Context.MODE_PRIVATE)
                }
            }
        }
    }

    fun saveSession(
        token: String,
        rol: String,
        boleta: String,
        nombre: String,
        grupo: String? = null,
        horario: String? = null,
        horarioUrl: String? = null
    ) {
        prefs.edit {
            putString(KEY_TOKEN, token)
            putString(KEY_ROL, rol)
            putString(KEY_BOLETA, boleta)
            putString(KEY_NOMBRE, nombre)
            putString(KEY_GRUPO, grupo ?: "")
            putString(KEY_HORARIO, horario ?: "")
            putString(KEY_HORARIO_URL, horarioUrl ?: "")
        }
    }

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)
    fun getRol(): String? = prefs.getString(KEY_ROL, null)
    fun getBoleta(): String? = prefs.getString(KEY_BOLETA, null)
    fun getNombre(): String? = prefs.getString(KEY_NOMBRE, null)
    fun getGrupo(): String? = prefs.getString(KEY_GRUPO, null)
    fun getHorario(): String? = prefs.getString(KEY_HORARIO, null)
    fun getHorarioUrl(): String? = prefs.getString(KEY_HORARIO_URL, null)

    fun clearSession() {
        prefs.edit { clear() }
    }
}

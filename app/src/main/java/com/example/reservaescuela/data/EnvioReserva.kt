package com.example.reservaescuela.data

import android.content.Context
import androidx.annotation.Keep
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.work.*
import com.google.gson.Gson
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit

const val SERVICIO = "https://reservas-escuela.onrender.com"

@Keep
data class EnCola(val solicitud: SolicitudNube, val error: String = "")

class ColaReservas(private val context: Context) {
    val sesion by lazy { EncryptedSharedPreferences.create(context, "sesion_reservas",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM) }
    private val gson = Gson()
    fun datos(usuario: String) = context.getSharedPreferences("envios_$usuario", Context.MODE_PRIVATE)
    fun listar(usuario: String) = datos(usuario).all.values.filterIsInstance<String>()
        .map { gson.fromJson(it, EnCola::class.java) }
    fun guardar(usuario: String, fila: EnCola): Boolean =
        datos(usuario).edit().putString(fila.solicitud.id, gson.toJson(fila)).commit()

    fun programar(usuario: String, id: String) {
        val trabajo = OneTimeWorkRequestBuilder<EnvioReserva>()
            .setInputData(workDataOf("usuario" to usuario, "id" to id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("enviar-$id", ExistingWorkPolicy.KEEP, trabajo)
    }
}

fun reintentable(codigo: Int) = codigo == 408 || codigo == 429 || codigo in 500..599

class EnvioReserva(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val usuario = inputData.getString("usuario") ?: return Result.failure()
        val id = inputData.getString("id") ?: return Result.failure()
        val cola = ColaReservas(applicationContext)
        val clave = cola.sesion.getString("clave", null)
        if (cola.sesion.getString("usuario", "") != usuario || clave == null) return Result.success()
        val servicio = agendaApi(SERVICIO, usuario, clave)
        return if (sincronizar(cola, usuario, id, servicio::crear)) Result.success() else Result.retry()
    }
}

internal suspend fun sincronizar(cola: ColaReservas, usuario: String, id: String,
    enviar: suspend (SolicitudNube) -> Unit): Boolean {
    val fila = cola.listar(usuario).firstOrNull { it.solicitud.id == id } ?: return true
    return try {
        enviar(fila.solicitud)
        cola.datos(usuario).edit().remove(id).commit()
    } catch (e: IOException) {
        false
    } catch (e: HttpException) {
        if (reintentable(e.code())) return false
        val motivo = when (e.code()) {
            401, 403 -> "Vuelve a iniciar sesión."
            else -> runCatching { JSONObject(e.response()?.errorBody()?.string().orEmpty()).getString("mensaje") }
                .getOrDefault("Solicitud rechazada (${e.code()}).")
        }
        cola.guardar(usuario, fila.copy(error = motivo))
    }
}

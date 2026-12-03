package com.example.reservaescuela.ui

import androidx.compose.runtime.*
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.google.gson.Gson
import androidx.lifecycle.viewModelScope
import com.example.reservaescuela.data.*
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import org.json.JSONObject

class AgendaViewModel(app: Application) : AndroidViewModel(app) {
    private val cola = ColaReservas(app)
    private val cache = app.getSharedPreferences("calendario_escolar", 0)
    private val gson = Gson()
    var pendientes by mutableStateOf(emptyList<EnCola>())
        private set
    val cierres = mutableStateMapOf<Int, List<DiaCerrado>>()

    fun diasLocales(anio: Int): List<DiaCerrado> {
        cache.getString(anio.toString(), null)?.let {
            return gson.fromJson(it, Array<DiaCerrado>::class.java).toList()
        }
        return runCatching { getApplication<Application>().assets.open("$anio.tsv").bufferedReader().useLines { lineas ->
            lineas.map { val (fecha, motivo) = it.split('\t', limit = 2); DiaCerrado(fecha, motivo, "Feriado") }.toList()
        } }.getOrDefault(emptyList())
    }

    suspend fun cargarCalendario(anio: Int) {
        cierres[anio] = diasLocales(anio)
        val servicio = api ?: return
        try {
            val dias = servicio.calendario(anio)
            cierres[anio] = dias
            cache.edit().putString(anio.toString(), gson.toJson(dias)).apply()
        } catch (_: IOException) { } catch (_: HttpException) { }
    }

    fun evento(fecha: String, motivo: String?) = cambiar {
        if (motivo == null) it.quitarEvento(fecha) else it.evento(fecha, Evento(motivo))
        cargarCalendario(fecha.take(4).toInt())
    }

    fun salir() {
        cola.sesion.edit().clear().commit()
        api = null
        usuario = ""
        pendientes = emptyList()
        turnos = emptyList()
        mensaje = ""
        estadoConexion = ""
    }

    private var api: AgendaApi? = null
    private val acceso = Mutex()
    var usuario by mutableStateOf("")
        private set
    var turnos by mutableStateOf(emptyList<TurnoNube>())
        private set
    var mensaje by mutableStateOf("")
        private set
    var estadoConexion by mutableStateOf("")
        private set
    var enviando by mutableStateOf(false)
        private set

    init {
        val nombre = cola.sesion.getString("usuario", "").orEmpty()
        val clave = cola.sesion.getString("clave", null)
        if (nombre.isNotEmpty() && clave != null) {
            usuario = nombre
            api = agendaApi(SERVICIO, nombre, clave)
            pendientes = cola.listar(nombre)
            pendientes.filter { it.error.isEmpty() }.forEach { cola.programar(nombre, it.solicitud.id) }
        }
    }

    private suspend fun intentar(accion: suspend () -> Unit) {
        try {
            accion()
            mensaje = ""
        } catch (e: IOException) {
            mensaje = "Sin conexión. Comprueba internet o espera que Render inicie."
        } catch (e: HttpException) {
            val detalle = e.response()?.errorBody()?.string().orEmpty()
            mensaje = runCatching { JSONObject(detalle).getString("mensaje") }.getOrNull()
                ?: when (e.code()) {
                    401, 403 -> "Revisa el usuario, la contraseña y los permisos."
                    else -> "El servidor respondió ${e.code()}."
                }
        }
    }

    fun conectar(nombre: String, clave: String, listo: () -> Unit = {}) {
        if (enviando) return
        val servicio = agendaApi(SERVICIO, nombre, clave)
        enviando = true
        viewModelScope.launch {
            try {
                intentar {
                    turnos = servicio.listar()
                    api = servicio
                    usuario = nombre
                    cola.sesion.edit().putString("usuario", nombre).putString("clave", clave).commit()
                    pendientes = cola.listar(nombre)
                    pendientes.filter { it.error.isEmpty() || it.error == "Vuelve a iniciar sesión." }.forEach {
                        cola.guardar(nombre, it.copy(error = ""))
                        cola.programar(nombre, it.solicitud.id)
                    }
                    listo()
                }
            } finally { enviando = false }
        }
    }

    suspend fun actualizar() = acceso.withLock {
        val servicio = api ?: return@withLock
        pendientes = cola.listar(usuario)
        try {
            val lista = servicio.listar()
            if (api !== servicio) return@withLock
            turnos = lista
            estadoConexion = ""
        } catch (e: IOException) {
            estadoConexion = "Sin conexión. Mostrando la última consulta."
        } catch (e: HttpException) {
            estadoConexion = "No se pudo actualizar la agenda (${e.code()})."
        }
    }

    fun guardar(solicitud: SolicitudNube, listo: () -> Unit) {
        if (usuario.isEmpty()) return
        if (cola.guardar(usuario, EnCola(solicitud))) {
            cola.programar(usuario, solicitud.id)
            pendientes = cola.listar(usuario)
            listo()
        } else mensaje = "No se pudo guardar. Revisa el espacio disponible."
    }

    fun decidir(id: String, estado: String) = cambiar { it.decidir(id, DecisionNube(estado)) }

    private fun cambiar(accion: suspend (AgendaApi) -> Unit) {
        val servicio = api ?: return
        if (enviando) return
        enviando = true
        viewModelScope.launch {
            try {
                acceso.withLock { intentar { accion(servicio); turnos = servicio.listar() } }
            } finally { enviando = false }
        }
    }
}

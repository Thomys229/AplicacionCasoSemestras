package com.example.reservaescuela.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.reservaescuela.data.SolicitudNube
import com.example.reservaescuela.model.*
import com.example.reservaescuela.ui.AgendaViewModel
import com.example.reservaescuela.ui.components.*
import kotlinx.coroutines.delay
import java.util.UUID
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun AgendaScreen(vm: AgendaViewModel, usuario: String, modo: String) {
    var clave by remember { mutableStateOf("") }
    val ciclo = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm.usuario, ciclo) {
        if (vm.usuario == usuario) {
            clave = ""
            ciclo.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) { vm.actualizar(); delay(5000) }
            }
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            if (vm.mensaje.isNotBlank()) Text(vm.mensaje, color = MaterialTheme.colorScheme.error)
            if (vm.estadoConexion.isNotBlank()) Text(vm.estadoConexion)
        }
        if (vm.usuario != usuario) {
            item {
                Text("Conecta la cuenta de $usuario para reservar.")
                PasswordField(clave, { clave = it }, "Contraseña")
                Button(enabled = clave.isNotBlank() && !vm.enviando, onClick = { vm.conectar(usuario, clave) }) { Text("Ingresar") }
            }
        } else if (modo == "eventos") {
            item { Eventos(vm) }
        } else {
            if (modo != "lista") item { NuevaSolicitud(vm) }
            items(vm.pendientes.filter { fila -> vm.turnos.none { it.id == fila.solicitud.id } }) { fila ->
                Text("${fila.solicitud.actividad} · ${fila.solicitud.fecha} · " +
                    fila.error.ifEmpty { "Guardada en este teléfono, pendiente de envío" })
            }
            item { Text("Reservas · ${vm.usuario}", style = MaterialTheme.typography.titleMedium) }
            if (vm.turnos.isEmpty()) item { Text("Sin reservas recibidas en este teléfono.") }
            items(vm.turnos, key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${spaceName(r.espacio)} · ${r.estado}")
                        Text("${r.fecha} · ${r.inicio.take(5)}–${r.fin.take(5)}")
                        Text("${r.actividad} · ${r.personas} asistentes")
                        if (vm.usuario == "inspectoria" && r.estado == "Pendiente") {
                            Row {
                                TextButton(enabled = !vm.enviando, onClick = { vm.decidir(r.id, "Aceptada") }) { Text("Aceptar") }
                                TextButton(enabled = !vm.enviando, onClick = { vm.decidir(r.id, "Rechazada") }) { Text("Rechazar") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NuevaSolicitud(vm: AgendaViewModel) {
    var espacio by rememberSaveable { mutableIntStateOf(1) }
    var fecha by rememberSaveable { mutableStateOf("") }
    var taller by rememberSaveable { mutableStateOf(false) }
    var inicio by rememberSaveable { mutableStateOf("09:00") }
    var fin by rememberSaveable { mutableStateOf("10:00") }
    var actividad by rememberSaveable { mutableStateOf("") }
    var personas by rememberSaveable { mutableStateOf("1") }
    val id = rememberSaveable(espacio, fecha, inicio, fin, actividad, personas) { UUID.randomUUID().toString() }
    val hoy = LocalDate.now(ZoneId.of("America/Santiago"))
    val dia = fecha.takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
    LaunchedEffect(dia?.year) { dia?.let { vm.cargarCalendario(it.year) } }
    val disponible = dia != null && diaDisponible(dia, hoy.plusDays(1),
        (vm.cierres[dia.year] ?: vm.diasLocales(dia.year)).map { it.fecha }.toSet())
    val viernes = dia?.dayOfWeek?.value == 5
    val apertura = if (taller) "15:30" else "08:15"
    val cierre = when {
        viernes -> "14:00"
        taller -> "17:15"
        else -> "15:30"
    }
    val horario = inicio >= apertura && inicio < fin && fin <= cierre
    val capacidad = spaces.first { it.id == espacio }.capacity
    Column {
        SpaceDropdown(espacio) { espacio = it }
        FechaEscolar(fecha, hoy.plusDays(1), vm) {
            fecha = it
            if (LocalDate.parse(it).dayOfWeek.value == 5 && (taller || fin > "14:00")) {
                taller = false
                inicio = "09:00"
                fin = "10:00"
            }
        }
        if (dia != null && !viernes) {
            DropdownField("Jornada", listOf("Clases", "Taller"), if (taller) "Taller" else "Clases") {
                if ((it == "Taller") != taller) {
                    taller = it == "Taller"
                    inicio = if (taller) "15:30" else "09:00"
                    fin = if (taller) "16:30" else "10:00"
                }
            }
        }
        if (dia != null) Text("Horario disponible: $apertura–$cierre")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoraEscolar("Inicio", inicio) { inicio = it }
            HoraEscolar("Fin", fin) { fin = it }
        }
        if (!horario) Text("Elige inicio y término dentro de la jornada.")
        AppTextField(actividad, { actividad = it.take(120) }, "Actividad", enabled = !vm.enviando)
        AppTextField(personas, { personas = it.filter(Char::isDigit).take(3) }, "Asistentes (máx. $capacidad)")
        Button(enabled = !vm.enviando && actividad.isNotBlank() && disponible && horario && (personas.toIntOrNull() ?: 0) in 1..capacidad, onClick = {
            vm.guardar(SolicitudNube(id, espacio, fecha, inicio, fin, personas.toInt(), actividad.trim())) { actividad = "" }
        }) { Text(if (vm.usuario == "inspectoria") "Confirmar reserva" else "Solicitar reserva") }
    }
}

@Composable
private fun Eventos(vm: AgendaViewModel) {
    val hoy = LocalDate.now(ZoneId.of("America/Santiago"))
    var fecha by rememberSaveable { mutableStateOf("") }
    var motivo by rememberSaveable { mutableStateOf("") }
    var anio by rememberSaveable { mutableIntStateOf(hoy.year) }
    LaunchedEffect(anio) { vm.cargarCalendario(anio) }
    Column {
        Text("Bloquear un día sin clases", style = MaterialTheme.typography.titleMedium)
        FechaEscolar(fecha, hoy, vm) { fecha = it; anio = it.take(4).toInt() }
        AppTextField(motivo, { motivo = it.take(120) }, "Motivo del cierre")
        Button({ vm.evento(fecha, motivo) }, enabled = !vm.enviando && fecha.isNotEmpty() && motivo.isNotBlank()) { Text("Bloquear día") }
        DropdownField("Eventos del año", (hoy.year..2030).map { it.toString() }, anio.toString()) { anio = it.toInt() }
        vm.cierres[anio].orEmpty().filter { it.tipo == "Evento" && it.fecha >= hoy.toString() }.forEach {
            Text("${it.fecha} · ${it.motivo}")
            TextButton({ vm.evento(it.fecha, null) }, enabled = !vm.enviando) { Text("Habilitar día") }
        }
    }
}

package com.example.reservaescuela.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.reservaescuela.ui.AgendaViewModel
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

fun diaDisponible(fecha: LocalDate, minimo: LocalDate, cerrados: Set<String>) =
    fecha.year in 2026..2030 && fecha >= minimo && fecha.dayOfWeek.value <= 5 && fecha.toString() !in cerrados

@Composable
fun FechaEscolar(valor: String, minimo: LocalDate, vm: AgendaViewModel, elegir: (String) -> Unit) {
    var abierto by remember { mutableStateOf(false) }
    val inicial = valor.takeIf { it.isNotEmpty() }?.let(LocalDate::parse) ?: minimo
    var mes by remember(abierto) { mutableStateOf(YearMonth.from(inicial)) }
    OutlinedButton({ abierto = true }) { Text(valor.ifEmpty { "Elegir fecha" }) }
    if (!abierto) return
    LaunchedEffect(mes.year) { vm.cargarCalendario(mes.year) }
    val dias = vm.cierres[mes.year] ?: remember(mes.year) { vm.diasLocales(mes.year) }
    val cerrados = dias.associateBy { it.fecha }
    val rojo = MaterialTheme.colorScheme.error
    AlertDialog(onDismissRequest = { abierto = false }, confirmButton = {
        TextButton({ abierto = false }) { Text("Cerrar") }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ mes = mes.minusMonths(1) }, enabled = mes > YearMonth.from(minimo)) { Text("‹") }
                Text(mes.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-CL"))))
                TextButton({ mes = mes.plusMonths(1) }, enabled = mes < YearMonth.of(2030,12)) { Text("›") }
            }
            Row { listOf("L","M","X","J","V","S","D").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center)
            } }
            val desfase = mes.atDay(1).dayOfWeek.value - 1
            repeat((desfase + mes.lengthOfMonth() + 6) / 7) { semana ->
                Row {
                    repeat(7) { columna ->
                        val n = semana * 7 + columna - desfase + 1
                        if (n !in 1..mes.lengthOfMonth()) Spacer(Modifier.weight(1f))
                        else {
                            val fecha = mes.atDay(n)
                            TextButton(onClick = { elegir(fecha.toString()); abierto = false },
                                modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp),
                                enabled = diaDisponible(fecha, minimo, cerrados.keys),
                                colors = ButtonDefaults.textButtonColors(disabledContentColor =
                                    if (fecha.toString() in cerrados) rojo else Color.Gray)) { Text(n.toString()) }
                        }
                    }
                }
            }
            Text("Gris: sin clases o fecha pasada · Rojo: feriado o evento")
            dias.filter { it.fecha.startsWith(mes.toString()) }.forEach { Text("${it.fecha.takeLast(2)} · ${it.motivo}", color = rojo) }
        }
    })
}

@Composable
fun HoraEscolar(etiqueta: String, valor: String, elegir: (String) -> Unit) {
    val contexto = LocalContext.current
    OutlinedButton(onClick = {
        val hora = LocalTime.parse(valor)
        TimePickerDialog(contexto, { _, h, m -> elegir("%02d:%02d".format(Locale.ROOT,h,m)) },
            hora.hour, hora.minute, true).show()
    }) { Text("$etiqueta $valor") }
}

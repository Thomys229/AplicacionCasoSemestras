package escuela.reservas;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
class Calendario {
    record Cierre(LocalDate fecha, String motivo, String tipo) {}
    private final JdbcClient db;
    private final Map<Integer,List<Cierre>> feriados = new ConcurrentHashMap<>();

    Calendario(JdbcClient db) { this.db = db; }

    List<Cierre> feriados(int anio) {
        return feriados.computeIfAbsent(anio, y -> {
            var archivo = getClass().getResourceAsStream("/feriados/" + y + ".tsv");
            if (archivo == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Calendario escolar aún no publicado.");
            try (var lector = new BufferedReader(new InputStreamReader(archivo, StandardCharsets.UTF_8))) {
                return lector.lines().map(line -> line.split("\\t",2))
                    .map(c -> new Cierre(LocalDate.parse(c[0]),c[1],"Feriado")).toList();
            } catch (IOException e) { throw new UncheckedIOException(e); }
        });
    }

    void bloquearCambios() {
        db.sql("SELECT id FROM espacio_agenda WHERE id=1 FOR UPDATE").query(Integer.class).single();
    }

    boolean cerrado(LocalDate fecha) {
        return feriados(fecha.getYear()).stream().anyMatch(d -> d.fecha().equals(fecha))
            || db.sql("SELECT count(*) FROM evento_escolar WHERE fecha=?").param(fecha).query(Integer.class).single()>0;
    }

    List<Cierre> listar(int anio) {
        var dias = new ArrayList<>(feriados(anio));
        dias.addAll(db.sql("SELECT fecha,motivo,'Evento' AS tipo FROM evento_escolar WHERE fecha>=? AND fecha<? ORDER BY fecha")
            .params(LocalDate.of(anio,1,1),LocalDate.of(anio+1,1,1)).query(Cierre.class).list());
        return dias;
    }

    @Transactional
    public void guardar(LocalDate fecha, String motivo) {
        if (motivo==null || motivo.isBlank() || motivo.length()>120 || fecha.isBefore(LocalDate.now(ZoneId.of("America/Santiago")))
                || fecha.getDayOfWeek().getValue()>5 || feriados(fecha.getYear()).stream().anyMatch(d -> d.fecha().equals(fecha)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fecha o motivo inválido.");
        bloquearCambios();
        if (db.sql("SELECT count(*) FROM reserva_compartida WHERE fecha=? AND estado='Aceptada'").param(fecha).query(Integer.class).single()>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya hay reservas aceptadas ese día.");
        if(db.sql("UPDATE evento_escolar SET motivo=? WHERE fecha=?").params(motivo.trim(),fecha).update()==0)
            db.sql("INSERT INTO evento_escolar(fecha,motivo) VALUES (?,?)").params(fecha,motivo.trim()).update();
    }

    @Transactional
    public void quitar(LocalDate fecha) {
        bloquearCambios();
        db.sql("DELETE FROM evento_escolar WHERE fecha=?").param(fecha).update();
    }
}

@RestController
@RequestMapping("/api")
class CalendarioController {
    record Evento(String motivo) {}
    private final Calendario calendario;
    CalendarioController(Calendario calendario) { this.calendario=calendario; }

    @GetMapping("/calendario/{anio}")
    List<Calendario.Cierre> listar(@PathVariable("anio") int anio) { return calendario.listar(anio); }

    @PutMapping("/eventos/{fecha}")
    void guardar(@PathVariable("fecha") LocalDate fecha,@RequestBody Evento evento) { calendario.guardar(fecha,evento.motivo()); }

    @DeleteMapping("/eventos/{fecha}")
    void quitar(@PathVariable("fecha") LocalDate fecha) { calendario.quitar(fecha); }
}

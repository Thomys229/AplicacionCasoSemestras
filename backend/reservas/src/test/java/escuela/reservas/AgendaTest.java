package escuela.reservas;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
class AgendaTest {
    static final String clave = UUID.randomUUID().toString();
    @DynamicPropertySource static void configurar(DynamicPropertyRegistry p) {
        p.add("DB_URL", () -> System.getenv().getOrDefault("TEST_DB_URL","jdbc:h2:mem:agenda"));
        p.add("DB_USERNAME", () -> System.getenv().getOrDefault("TEST_DB_USER","sa"));
        p.add("DB_PASSWORD", () -> System.getenv().getOrDefault("TEST_DB_PASSWORD",""));
        p.add("DOCENTE_PASSWORD", () -> clave);
        p.add("INSPECTORIA_PASSWORD", () -> clave);
    }
    @Autowired TestRestTemplate cliente;
    TestRestTemplate docente() { return cliente.withBasicAuth("docente",clave); }
    TestRestTemplate admin() { return cliente.withBasicAuth("inspectoria",clave); }
    @Autowired Calendario calendario;
    LocalDate habil(LocalDate desde) {
        while (desde.getDayOfWeek().getValue()>5 || calendario.cerrado(desde)) desde=desde.plusDays(1);
        return desde;
    }
    @Test void eventoBloqueaReservasHastaQueInspectoriaLoRetire() {
        LocalDate fecha=habil(LocalDate.now(ZoneId.of("America/Santiago")).plusDays(30));
        String ruta="/api/eventos/"+fecha;
        var motivo=new HttpEntity<>(Map.of("motivo","Jornada docente"));
        assertEquals(403,docente().exchange(ruta,HttpMethod.PUT,motivo,String.class).getStatusCode().value());
        assertEquals(200,admin().exchange(ruta,HttpMethod.PUT,motivo,String.class).getStatusCode().value());
        var s=solicitud(5); s.put("fecha",fecha.toString());
        assertEquals(409,docente().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
        assertTrue(docente().getForObject("/api/calendario/"+fecha.getYear(),String.class).contains("Jornada docente"));
        admin().delete(ruta);
        assertEquals(200,admin().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
        assertEquals(409,admin().exchange(ruta,HttpMethod.PUT,motivo,String.class).getStatusCode().value());
    }
    @Test void feriadosIncluyenNavidad() {
        assertTrue(calendario.cerrado(LocalDate.of(2027,12,25)));
    }
    Map<String,Object> solicitud(int espacio) {
        return new HashMap<>(Map.of("id",UUID.randomUUID().toString(),"espacio",espacio,
            "fecha",habil(LocalDate.now(ZoneId.of("America/Santiago")).plusDays(1)).toString(),
            "inicio","09:00","fin","10:00","actividad","Prueba","personas",5));
    }
    ResponseEntity<String> decidir(TestRestTemplate usuario,Object id) {
        return usuario.exchange("/api/reservas/"+id+"/decision",HttpMethod.PUT,
            new HttpEntity<>(Map.of("estado","Aceptada")),String.class);
    }
    Agenda.Reserva leer(TestRestTemplate usuario,Object id) {
        return Arrays.stream(usuario.getForObject("/api/reservas",Agenda.Reserva[].class))
            .filter(r -> r.id().toString().equals(id)).findFirst().orElseThrow();
    }
    @Test void dosClientesVenLaMismaDecision() {
        var s=solicitud(1);
        assertEquals(401,cliente.getForEntity("/api/reservas",String.class).getStatusCode().value());
        assertTrue(docente().postForEntity("/api/reservas",s,String.class).getStatusCode().is2xxSuccessful());
        assertTrue(docente().postForEntity("/api/reservas",s,String.class).getStatusCode().is2xxSuccessful());
        assertEquals("Pendiente",leer(admin(),s.get("id")).estado());
        assertEquals(403,decidir(docente(),s.get("id")).getStatusCode().value());
        assertEquals(200,decidir(admin(),s.get("id")).getStatusCode().value());
        assertEquals("Aceptada",leer(docente(),s.get("id")).estado());
    }
    @Test void adminCreaUnaReservaVisibleAlDocente() {
        var s=solicitud(2);
        admin().postForEntity("/api/reservas",s,String.class);
        assertEquals("Aceptada",leer(docente(),s.get("id")).estado());
    }
    @Test void evitaDosAprobacionesSimultaneas() {
        var a=solicitud(3); var b=solicitud(3);
        docente().postForEntity("/api/reservas",a,String.class);
        docente().postForEntity("/api/reservas",b,String.class);
        var primera=CompletableFuture.supplyAsync(() -> decidir(admin(),a.get("id")).getStatusCode().value());
        var segunda=CompletableFuture.supplyAsync(() -> decidir(admin(),b.get("id")).getStatusCode().value());
        assertEquals(Set.of(200,409),Set.of(primera.join(),segunda.join()));
    }
    @Test void validaJornadaAlCrearYAprobar() {
        LocalDate lunes=habil(LocalDate.now(ZoneId.of("America/Santiago")).with(TemporalAdjusters.next(DayOfWeek.MONDAY)));
        while (lunes.getDayOfWeek()!=DayOfWeek.MONDAY) lunes=habil(lunes.with(TemporalAdjusters.next(DayOfWeek.MONDAY)));
        LocalDate viernes=lunes.plusDays(4);
        while (calendario.cerrado(viernes)) viernes=viernes.plusWeeks(1);
        var s=solicitud(7);
        s.put("fecha",lunes.toString());
        for (String[] tramo : new String[][] {{"08:14","09:00"},{"15:29","15:31"},{"16:00","17:16"}}) {
            s.put("inicio",tramo[0]); s.put("fin",tramo[1]);
            assertEquals(400,docente().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
        }
        s.put("inicio","15:30"); s.put("fin","17:15");
        assertEquals(200,docente().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
        assertEquals(200,decidir(admin(),s.get("id")).getStatusCode().value());
        s.put("id",UUID.randomUUID().toString()); s.put("fecha",viernes.toString());
        assertEquals(400,docente().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
        s.put("inicio","08:15"); s.put("fin","14:00");
        assertEquals(200,docente().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
    }

    @Test void validaCapacidadEnServidor() {
        var s=solicitud(1); s.put("personas",36);
        assertEquals(400,docente().postForEntity("/api/reservas",s,String.class).getStatusCode().value());
    }
}

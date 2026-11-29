package pe.edu.utp.huertohostel.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.huertohostel.dto.Chequeo;
import pe.edu.utp.huertohostel.entity.EventoMonitoreo;
import pe.edu.utp.huertohostel.security.Roles;
import pe.edu.utp.huertohostel.service.MonitoreoService;

import java.util.List;
import java.util.Map;

/**
 * Panel de monitoreo del servicio. Es informacion de operacion del sistema (no del hotel),
 * por eso solo la ve el administrador. La salud resumida para un monitor externo se publica
 * aparte y sin detalles en {@code /actuator/health}.
 */
@RestController
@RequestMapping("/api/v1/monitoreo")
@PreAuthorize(Roles.SOLO_ADMIN)
public class MonitoreoController {

    private final MonitoreoService monitoreoService;

    public MonitoreoController(MonitoreoService monitoreoService) {
        this.monitoreoService = monitoreoService;
    }

    /** Metricas de ahora con su umbral y su estado (NORMAL, ADVERTENCIA o CRITICO). */
    @GetMapping("/estado")
    public ResponseEntity<Map<String, Object>> estado() {
        List<Chequeo> chequeos = monitoreoService.chequear();
        boolean hayCritico = chequeos.stream().anyMatch(c -> "CRITICO".equals(c.estado()));
        boolean hayAdvertencia = chequeos.stream().anyMatch(c -> "ADVERTENCIA".equals(c.estado()));

        return ResponseEntity.ok(Map.of(
                "estadoGeneral", hayCritico ? "CRITICO" : hayAdvertencia ? "ADVERTENCIA" : "NORMAL",
                "chequeos", chequeos,
                "eventosAbiertos", monitoreoService.eventosAbiertos()));
    }

    /** Historial de eventos: cuando se detecto cada uno y cuanto tardo en recuperarse. */
    @GetMapping("/eventos")
    public ResponseEntity<List<EventoMonitoreo>> eventos() {
        return ResponseEntity.ok(monitoreoService.historialEventos());
    }

    /** Disponibilidad, MTTD y MTTR calculados con los eventos realmente registrados. */
    @GetMapping("/indicadores")
    public ResponseEntity<Map<String, Object>> indicadores() {
        return ResponseEntity.ok(monitoreoService.indicadores());
    }
}

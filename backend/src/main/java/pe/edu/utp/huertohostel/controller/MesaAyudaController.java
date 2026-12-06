package pe.edu.utp.huertohostel.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import pe.edu.utp.huertohostel.entity.EstadoSolicitudInterna;
import pe.edu.utp.huertohostel.entity.PrioridadSolicitud;
import pe.edu.utp.huertohostel.entity.SolicitudInterna;
import pe.edu.utp.huertohostel.entity.TipoSolicitudInterna;
import pe.edu.utp.huertohostel.security.Roles;
import pe.edu.utp.huertohostel.service.MesaAyudaService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Mesa de ayuda interna. Cualquier trabajador pide y consulta; solo el administrador decide.
 *
 * <p>Aprobar aqui no ejecuta la operacion: autoriza. La correccion del cobro se sigue haciendo en
 * {@code /api/v1/pagos/{id}/anular}, la merma en Inventario y el bloqueo en Incidencias.
 */
@RestController
@RequestMapping("/api/v1/mesa-ayuda")
@PreAuthorize(Roles.PERSONAL)
public class MesaAyudaController {

    private final MesaAyudaService mesaAyudaService;

    public MesaAyudaController(MesaAyudaService mesaAyudaService) {
        this.mesaAyudaService = mesaAyudaService;
    }

    /** El administrador ve toda la bandeja; el resto, solo lo suyo. Lo decide el servicio. */
    @GetMapping
    public ResponseEntity<List<SolicitudInterna>> listar(
            @RequestParam(required = false) EstadoSolicitudInterna estado,
            @RequestParam(required = false, defaultValue = "false") boolean soloMias) {
        return ResponseEntity.ok(mesaAyudaService.listar(estado, soloMias));
    }

    @GetMapping("/resumen")
    public ResponseEntity<Map<String, Object>> resumen() {
        return ResponseEntity.ok(mesaAyudaService.resumen());
    }

    @PostMapping
    public ResponseEntity<SolicitudInterna> registrar(@RequestBody Map<String, Object> body) {
        TipoSolicitudInterna tipo = body.get("tipo") != null
                ? TipoSolicitudInterna.valueOf(String.valueOf(body.get("tipo"))) : null;
        PrioridadSolicitud prioridad = body.get("prioridad") != null
                ? PrioridadSolicitud.valueOf(String.valueOf(body.get("prioridad"))) : null;
        BigDecimal monto = body.get("monto") != null && !String.valueOf(body.get("monto")).isBlank()
                ? new BigDecimal(String.valueOf(body.get("monto"))) : null;
        SolicitudInterna creada = mesaAyudaService.registrar(tipo, prioridad,
                texto(body.get("asunto")), texto(body.get("justificacion")), texto(body.get("referencia")), monto);
        return ResponseEntity.status(HttpStatus.CREATED).body(creada);
    }

    @PostMapping("/{id}/aprobar")
    @PreAuthorize(Roles.SOLO_ADMIN)
    public ResponseEntity<SolicitudInterna> aprobar(@PathVariable Integer id,
                                                    @RequestBody(required = false) Map<String, String> body) {
        return ResponseEntity.ok(mesaAyudaService.aprobar(id, body != null ? body.get("comentario") : null));
    }

    @PostMapping("/{id}/rechazar")
    @PreAuthorize(Roles.SOLO_ADMIN)
    public ResponseEntity<SolicitudInterna> rechazar(@PathVariable Integer id,
                                                     @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(mesaAyudaService.rechazar(id, body.get("comentario")));
    }

    /** Se ejecuto lo autorizado: cierra el ciclo. */
    @PostMapping("/{id}/atender")
    @PreAuthorize(Roles.SOLO_ADMIN)
    public ResponseEntity<SolicitudInterna> atender(@PathVariable Integer id,
                                                    @RequestBody(required = false) Map<String, String> body) {
        return ResponseEntity.ok(mesaAyudaService.marcarAtendida(id, body != null ? body.get("comentario") : null));
    }

    /** La retira quien la pidio, mientras siga pendiente. */
    @PostMapping("/{id}/cancelar")
    public ResponseEntity<SolicitudInterna> cancelar(@PathVariable Integer id) {
        return ResponseEntity.ok(mesaAyudaService.cancelar(id));
    }

    private static String texto(Object valor) {
        return valor == null ? null : String.valueOf(valor);
    }
}

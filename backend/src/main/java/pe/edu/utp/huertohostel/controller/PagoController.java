package pe.edu.utp.huertohostel.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import pe.edu.utp.huertohostel.security.Roles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.huertohostel.entity.ConceptoPago;
import pe.edu.utp.huertohostel.entity.Pago;
import pe.edu.utp.huertohostel.entity.PagoAnulado;
import pe.edu.utp.huertohostel.service.PagoService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/pagos")
public class PagoController {

    private final PagoService pagoService;

    public PagoController(PagoService pagoService) {
        this.pagoService = pagoService;
    }

    @PostMapping
    @PreAuthorize(Roles.COBRO)
    public ResponseEntity<Pago> registrar(@RequestBody Pago pago) {
        Pago creado = pagoService.registrar(pago);
        return ResponseEntity.status(HttpStatus.CREATED).body(creado);
    }

    /** Pasarela simulada (sandbox): no procesa datos reales de tarjeta. */
    @PostMapping("/pasarela/simular")
    @PreAuthorize(Roles.PASARELA)
    public ResponseEntity<Map<String, Object>> simularPasarela(@RequestBody Map<String, Object> body) {
        Integer idEstadia = body.get("idEstadia") != null
                ? Integer.valueOf(String.valueOf(body.get("idEstadia"))) : null;
        Integer idReserva = body.get("idReserva") != null
                ? Integer.valueOf(String.valueOf(body.get("idReserva"))) : null;
        BigDecimal monto = body.get("monto") != null
                ? new BigDecimal(String.valueOf(body.get("monto"))) : null;
        ConceptoPago concepto = body.get("concepto") != null
                ? ConceptoPago.valueOf(String.valueOf(body.get("concepto"))) : null;
        boolean simularRechazo = Boolean.parseBoolean(String.valueOf(body.get("simularRechazo")));

        Map<String, Object> resultado =
                pagoService.procesarPasarela(idEstadia, idReserva, monto, concepto, simularRechazo);
        return ResponseEntity.ok(resultado);
    }

    /**
     * Corrige un cobro mal registrado, que hasta aqui no tenia arreglo: la tabla pago solo recibia
     * INSERT. Lo autoriza y lo ejecuta el administrador --no se le presta un acceso temporal al
     * cajero, porque entonces la constancia diria que lo corrigio quien se equivoco-- y exige
     * motivo. El servicio ademas lo niega si el turno de caja ya cerro o si la estadia ya salio.
     */
    @PostMapping("/{idPago}/anular")
    @PreAuthorize(Roles.SOLO_ADMIN)
    public ResponseEntity<PagoAnulado> anular(@PathVariable Integer idPago,
                                              @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(pagoService.anular(idPago, body.get("motivo")));
    }

    /** Historial de pagos anulados de una estadia o de una reserva. */
    @GetMapping("/anulados")
    @PreAuthorize(Roles.CONSULTA_COBRO)
    public ResponseEntity<List<PagoAnulado>> anulados(@RequestParam(required = false) Integer idEstadia,
                                                      @RequestParam(required = false) Integer idReserva) {
        if (idEstadia != null) {
            return ResponseEntity.ok(pagoService.listarAnuladosPorEstadia(idEstadia));
        }
        if (idReserva != null) {
            return ResponseEntity.ok(pagoService.listarAnuladosPorReserva(idReserva));
        }
        throw new IllegalStateException("Indica la estadia o la reserva cuyos pagos anulados quieres ver.");
    }
}

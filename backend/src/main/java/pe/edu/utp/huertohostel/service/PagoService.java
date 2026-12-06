package pe.edu.utp.huertohostel.service;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.lang.NonNull;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.huertohostel.entity.ConceptoPago;
import pe.edu.utp.huertohostel.entity.Empleado;
import pe.edu.utp.huertohostel.entity.EstadoEstadia;
import pe.edu.utp.huertohostel.entity.EstadoTurno;
import pe.edu.utp.huertohostel.entity.MetodoPago;
import pe.edu.utp.huertohostel.entity.Estadia;
import pe.edu.utp.huertohostel.entity.Pago;
import pe.edu.utp.huertohostel.entity.PagoAnulado;
import pe.edu.utp.huertohostel.entity.Reserva;
import pe.edu.utp.huertohostel.entity.TurnoCaja;
import pe.edu.utp.huertohostel.repository.EstadiaRepository;
import pe.edu.utp.huertohostel.repository.PagoAnuladoRepository;
import pe.edu.utp.huertohostel.repository.PagoRepository;
import pe.edu.utp.huertohostel.repository.ReservaRepository;
import pe.edu.utp.huertohostel.security.Roles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class PagoService {

    /** Lo que cabe en pago_anulado.motivo. */
    private static final int LARGO_MOTIVO = 200;

    private final PagoRepository pagoRepository;
    private final PagoAnuladoRepository pagoAnuladoRepository;
    private final EstadiaRepository estadiaRepository;
    private final ReservaRepository reservaRepository;
    private final CajaService cajaService;
    private final UsuarioActualService usuarioActualService;
    private final AuditoriaGestionService auditoriaService;

    public PagoService(PagoRepository pagoRepository,
                       PagoAnuladoRepository pagoAnuladoRepository,
                       EstadiaRepository estadiaRepository,
                       ReservaRepository reservaRepository,
                       CajaService cajaService,
                       UsuarioActualService usuarioActualService,
                       AuditoriaGestionService auditoriaService) {
        this.pagoRepository = pagoRepository;
        this.pagoAnuladoRepository = pagoAnuladoRepository;
        this.estadiaRepository = estadiaRepository;
        this.reservaRepository = reservaRepository;
        this.cajaService = cajaService;
        this.usuarioActualService = usuarioActualService;
        this.auditoriaService = auditoriaService;
    }

    public List<Pago> listarPorReserva(Integer idReserva) {
        return pagoRepository.findDeReservaOSuEstadia(idReserva);
    }

    public List<Pago> listarPorEstadia(Integer idEstadia) {
        return pagoRepository.findByEstadiaIdEstadia(idEstadia);
    }

    @Transactional
    public Pago registrar(Pago pago) {
        if (pago.getMonto() == null || pago.getMonto().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("El monto del pago debe ser mayor a cero.");
        }
        pago.setIdPago(null); // un POST nunca puede pisar un pago existente
        vincularConSuReserva(pago);
        pago.setFechaPago(LocalDateTime.now());
        asignarTurnoYResponsable(pago);
        return pagoRepository.save(pago);
    }

    /**
     * Adelanto pagado por el propio huesped desde la web publica (sin sesion todavia). No entra a
     * ningun turno de caja ni tiene empleado responsable, igual que un pago desde el portal: el
     * huesped no abre ni cierra caja. Lo usa solo ReservaWebService.
     */
    @Transactional
    public Pago registrarPagoWeb(Pago pago) {
        if (pago.getMonto() == null || pago.getMonto().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("El monto del pago debe ser mayor a cero.");
        }
        if (pago.getReserva() == null) {
            throw new IllegalStateException("El pago web debe referirse a una reserva.");
        }
        pago.setIdPago(null);
        pago.setFechaPago(LocalDateTime.now());
        pago.setTurnoCaja(null);
        pago.setEmpleadoRegistra(null);
        return pagoRepository.save(pago);
    }

    /**
     * Todo pago queda ligado a su reserva aunque solo llegue la estadia (la pasarela de recepcion manda solo la
     * estadia), y si llegan las dos tienen que ser de la misma estadia. Asi el historial, los reportes y el saldo
     * hablan del mismo pago.
     */
    private void vincularConSuReserva(Pago pago) {
        Estadia estadia = pago.getEstadia();
        if (estadia != null && estadia.getReserva() == null && estadia.getIdEstadia() != null) {
            // el formulario manda solo { idEstadia }: se completa con la estadia real
            estadia = estadiaRepository.findById(estadia.getIdEstadia())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Estadia no encontrada con id: " + pago.getEstadia().getIdEstadia()));
            pago.setEstadia(estadia);
        }
        if (estadia == null || estadia.getReserva() == null) {
            return;
        }
        Reserva duena = estadia.getReserva();
        if (pago.getReserva() == null) {
            pago.setReserva(duena);
        } else if (pago.getReserva().getIdReserva() != null
                && !pago.getReserva().getIdReserva().equals(duena.getIdReserva())) {
            throw new IllegalStateException("La reserva del pago no corresponde a la estadia indicada.");
        }
    }

    /**
     * Unico lugar donde un pago recibe su turno y su responsable. El servidor lo decide,
     * nunca el cuerpo de la peticion. El personal exige la caja abierta y el pago entra a su
     * arqueo; el huesped (portal) paga sin turno porque no abre ni cierra caja.
     */
    private void asignarTurnoYResponsable(Pago pago) {
        pago.setTurnoCaja(null);
        pago.setEmpleadoRegistra(null);
        if (usuarioActualService.esPersonal()) {
            pago.setTurnoCaja(cajaService.exigirCajaAbierta());
            pago.setEmpleadoRegistra(usuarioActualService.obtenerEmpleado());
        }
    }

    /** Un huesped solo puede pagar con la pasarela sus propias reservas y estadias. */
    private void verificarQueEsSuyo(Pago pago) {
        Integer idCliente = usuarioActualService.obtenerCliente().getIdCliente();
        boolean reservaAjena = pago.getReserva() != null
                && !idCliente.equals(duenoDe(pago.getReserva()));
        boolean estadiaAjena = pago.getEstadia() != null
                && !idCliente.equals(duenoDe(pago.getEstadia().getReserva()));
        if (reservaAjena || estadiaAjena) {
            throw new AccessDeniedException("Solo puedes pagar tus propias reservas y estadias.");
        }
    }

    private Integer duenoDe(pe.edu.utp.huertohostel.entity.Reserva reserva) {
        return reserva != null && reserva.getCliente() != null ? reserva.getCliente().getIdCliente() : null;
    }

    /**
     * Pasarela de pago simulada (sandbox, RF24). No hay integracion externa ni se
     * manejan datos reales de tarjeta: se genera un codigo de operacion y, si la
     * operacion es aprobada, se registra el pago.
     */
    @Transactional
    public Map<String, Object> procesarPasarela(Integer idEstadia, Integer idReserva,
                                                BigDecimal monto, ConceptoPago concepto,
                                                boolean simularRechazo) {
        if (monto == null || monto.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException("El monto a procesar debe ser mayor a cero.");
        }
        if (idEstadia == null && idReserva == null) {
            throw new IllegalStateException("El pago debe referirse a una reserva o a una estadia.");
        }

        String codigoOperacion = "SIM-"
                + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);

        Map<String, Object> resultado = new HashMap<>();
        resultado.put("codigoOperacion", codigoOperacion);

        if (simularRechazo) {
            resultado.put("aprobado", false);
            resultado.put("mensaje", "Operacion rechazada por la pasarela simulada.");
            return resultado;
        }

        Pago pago = new Pago();
        pago.setMonto(monto);
        pago.setMetodoPago(MetodoPago.PASARELA_ONLINE);
        pago.setConcepto(concepto != null ? concepto : ConceptoPago.PAGO_PARCIAL_ESTADIA);
        pago.setNumTransaccionComprobante(codigoOperacion);

        if (idEstadia != null) {
            pago.setEstadia(estadiaRepository.findById(idEstadia)
                    .orElseThrow(() -> new EntityNotFoundException("Estadia no encontrada con id: " + idEstadia)));
        }
        if (idReserva != null) {
            pago.setReserva(reservaRepository.findById(idReserva)
                    .orElseThrow(() -> new EntityNotFoundException("Reserva no encontrada con id: " + idReserva)));
        }

        if (!usuarioActualService.esPersonal()) {
            verificarQueEsSuyo(pago);
        }

        Pago guardado = registrar(pago);

        resultado.put("aprobado", true);
        resultado.put("mensaje", "Pago aprobado por la pasarela simulada.");
        resultado.put("pago", guardado);
        return resultado;
    }

    // ------------------------------------------------------------------ correccion de un cobro

    /**
     * Anula un pago mal registrado: el cajero teclea 150 donde eran 15, se da cuenta y lo escala.
     * Es la unica forma de corregir un cobro, porque la tabla pago no admite UPDATE. El pago se
     * borra --asi todas las sumas del saldo dejan de contarlo sin tocar una sola consulta-- y
     * queda la constancia en pago_anulado con lo que era y quien hizo que.
     *
     * <p>Solo el administrador, y solo mientras el turno de caja donde entro el pago siga ABIERTO:
     * un arqueo cerrado o auditado no se cambia por detras. Tampoco despues del check-out, igual
     * que con los consumos. Lo que no cumpla esas condiciones se resuelve por la bitacora de caja,
     * que es donde el administrador cierra un descuadre dejando dicho como se resolvio.
     */
    @Transactional
    public PagoAnulado anular(@NonNull Integer idPago, String motivo) {
        exigirAdministrador();
        String razon = motivo == null ? "" : motivo.trim();
        if (razon.isEmpty()) {
            throw new IllegalStateException(
                    "Explica por que se anula el pago (monto equivocado, cobro duplicado...).");
        }
        if (razon.length() > LARGO_MOTIVO) {
            throw new IllegalStateException("El motivo no puede pasar de " + LARGO_MOTIVO + " caracteres.");
        }
        Pago pago = pagoRepository.findById(idPago)
                .orElseThrow(() -> new EntityNotFoundException("Pago no encontrado con id: " + idPago));

        TurnoCaja turno = pago.getTurnoCaja();
        if (turno == null) {
            throw new IllegalStateException("Este pago lo hizo el huesped por la pasarela y no entro a ninguna caja: "
                    + "la devolucion se gestiona con la pasarela, no se anula aqui.");
        }
        if (turno.getEstado() != EstadoTurno.ABIERTO) {
            throw new IllegalStateException("El turno de caja #" + turno.getIdTurnoCaja() + " ya esta "
                    + turno.getEstado() + ": su arqueo no se cambia por detras. Resuelvelo como diferencia "
                    + "en la bitacora de caja.");
        }
        Estadia estadia = pago.getEstadia();
        if (estadia != null && estadia.getEstadoEstadia() == EstadoEstadia.FINALIZADA) {
            throw new IllegalStateException("La estadia #" + estadia.getIdEstadia()
                    + " ya cerro con el check-out: su cuenta no se toca.");
        }
        Empleado quien = usuarioActualService.empleadoOpcional();

        PagoAnulado constancia = new PagoAnulado();
        constancia.setIdPagoOriginal(pago.getIdPago());
        constancia.setReserva(pago.getReserva());
        constancia.setEstadia(estadia);
        constancia.setMonto(pago.getMonto());
        constancia.setMetodoPago(pago.getMetodoPago());
        constancia.setConcepto(pago.getConcepto());
        constancia.setNumTransaccionComprobante(pago.getNumTransaccionComprobante());
        constancia.setFechaPagoOriginal(pago.getFechaPago());
        constancia.setTurnoCaja(turno);
        constancia.setEmpleadoRegistra(pago.getEmpleadoRegistra());
        constancia.setEmpleadoAnula(quien);
        constancia.setMotivo(razon);
        constancia.setFechaAnulacion(LocalDateTime.now());
        PagoAnulado guardada = pagoAnuladoRepository.save(constancia);

        pagoRepository.delete(pago);

        auditoriaService.registrar("PAGO_ANULADO", pago.getEmpleadoRegistra(),
                "Pago #" + idPago + " de S/ " + pago.getMonto() + " (" + pago.getMetodoPago()
                        + ", " + pago.getConcepto() + ") en el turno #" + turno.getIdTurnoCaja()
                        + ". Motivo: " + razon);
        return guardada;
    }

    /** Pagos anulados de una estadia: lo que se le ensena al huesped y al auditor. */
    public List<PagoAnulado> listarAnuladosPorEstadia(@NonNull Integer idEstadia) {
        return pagoAnuladoRepository.findByEstadiaIdEstadiaOrderByFechaAnulacionDesc(idEstadia);
    }

    /** Pagos anulados de una reserva, incluidos los que colgaban de su estadia. */
    public List<PagoAnulado> listarAnuladosPorReserva(@NonNull Integer idReserva) {
        return pagoAnuladoRepository.findDeReservaOSuEstadia(idReserva);
    }

    private void exigirAdministrador() {
        if (!usuarioActualService.tieneRol(Roles.ADMINISTRADOR)) {
            throw new AccessDeniedException("Solo un administrador puede anular un pago ya registrado.");
        }
    }
}

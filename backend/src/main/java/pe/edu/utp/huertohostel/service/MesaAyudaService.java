package pe.edu.utp.huertohostel.service;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.lang.NonNull;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.huertohostel.entity.Empleado;
import pe.edu.utp.huertohostel.entity.EstadoSolicitudInterna;
import pe.edu.utp.huertohostel.entity.PrioridadSolicitud;
import pe.edu.utp.huertohostel.entity.SolicitudInterna;
import pe.edu.utp.huertohostel.entity.TipoSolicitudInterna;
import pe.edu.utp.huertohostel.repository.SolicitudInternaRepository;
import pe.edu.utp.huertohostel.security.Roles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mesa de ayuda interna: lo que el personal pide y el administrador autoriza.
 *
 * <p>Por que existe. Un cajero que registraba mal un cobro buscaba al administrador y se lo pedia
 * de palabra. La correccion si quedaba registrada, pero la PETICION no: nadie sabia quien la pidio,
 * con que justificacion, ni cuanto se tardo en responderle. Aqui queda, y con ello se puede medir.
 *
 * <p>Lo que este servicio NO hace: ejecutar la operacion autorizada. Aprobar una
 * {@code CORRECCION_COBRO} no anula ningun pago; el administrador lo anula despues por
 * {@code POST /api/v1/pagos/{id}/anular}, que tiene sus propias guardas (turno abierto, estadia en
 * curso). Si esta clase ejecutara, habria dos sitios decidiendo sobre el mismo cobro.
 */
@Service
@Transactional(readOnly = true)
public class MesaAyudaService {

    private static final int LARGO_ASUNTO = 120;
    private static final int LARGO_REFERENCIA = 80;
    private static final int LARGO_COMENTARIO = 300;

    private final SolicitudInternaRepository repository;
    private final UsuarioActualService usuarioActualService;
    private final AuditoriaGestionService auditoriaService;

    public MesaAyudaService(SolicitudInternaRepository repository,
                            UsuarioActualService usuarioActualService,
                            AuditoriaGestionService auditoriaService) {
        this.repository = repository;
        this.usuarioActualService = usuarioActualService;
        this.auditoriaService = auditoriaService;
    }

    // ------------------------------------------------------------------ pedir

    /** Cualquier trabajador puede pedir. Nace PENDIENTE y a nombre de quien ha iniciado sesion. */
    @Transactional
    public SolicitudInterna registrar(TipoSolicitudInterna tipo, PrioridadSolicitud prioridad, String asunto,
                                      String justificacion, String referencia, BigDecimal monto) {
        if (tipo == null) {
            throw new IllegalStateException("Indica que tipo de solicitud es.");
        }
        String titulo = exigirTexto(asunto, "Ponle un asunto a la solicitud.", LARGO_ASUNTO, "El asunto");
        String porQue = exigirTexto(justificacion, "Explica por que lo necesitas.", Integer.MAX_VALUE, "");
        if (monto != null && monto.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalStateException("El monto no puede ser negativo.");
        }
        String aQue = referencia == null ? "" : referencia.trim();
        if (aQue.length() > LARGO_REFERENCIA) {
            throw new IllegalStateException("La referencia no puede pasar de " + LARGO_REFERENCIA + " caracteres.");
        }

        SolicitudInterna s = new SolicitudInterna();
        s.setTipo(tipo);
        s.setPrioridad(prioridad != null ? prioridad : PrioridadSolicitud.MEDIA);
        s.setAsunto(titulo);
        s.setJustificacion(porQue);
        s.setReferencia(aQue.isEmpty() ? null : aQue);
        s.setMonto(monto);
        s.setEstado(EstadoSolicitudInterna.PENDIENTE);
        s.setEmpleadoSolicita(usuarioActualService.obtenerEmpleado());
        s.setFechaSolicitud(LocalDateTime.now());
        return repository.save(s);
    }

    // ------------------------------------------------------------------ decidir

    /**
     * Autoriza la peticion. Solo el administrador, y nunca la suya propia: si el que autoriza es el
     * mismo que pidio, no hay segregacion de funciones y la firma no vale nada.
     */
    @Transactional
    public SolicitudInterna aprobar(@NonNull Integer id, String comentario) {
        return decidir(id, EstadoSolicitudInterna.APROBADA, comentario, false);
    }

    /** Deniega la peticion. El motivo es obligatorio: un "no" sin explicacion no es auditable. */
    @Transactional
    public SolicitudInterna rechazar(@NonNull Integer id, String comentario) {
        return decidir(id, EstadoSolicitudInterna.RECHAZADA, comentario, true);
    }

    private SolicitudInterna decidir(Integer id, EstadoSolicitudInterna decision, String comentario,
                                     boolean comentarioObligatorio) {
        exigirAdministrador();
        SolicitudInterna s = buscar(id);
        if (s.getEstado() != EstadoSolicitudInterna.PENDIENTE) {
            throw new IllegalStateException("Esta solicitud ya esta " + s.getEstado() + ": no se puede volver a decidir.");
        }
        String nota = comentario == null ? "" : comentario.trim();
        if (comentarioObligatorio && nota.isEmpty()) {
            throw new IllegalStateException("Explica por que se rechaza la solicitud.");
        }
        if (nota.length() > LARGO_COMENTARIO) {
            throw new IllegalStateException("El comentario no puede pasar de " + LARGO_COMENTARIO + " caracteres.");
        }
        Empleado quien = usuarioActualService.obtenerEmpleado();
        if (s.getEmpleadoSolicita() != null && quien != null
                && quien.getIdEmpleado() != null
                && quien.getIdEmpleado().equals(s.getEmpleadoSolicita().getIdEmpleado())) {
            throw new AccessDeniedException("No puedes decidir sobre tu propia solicitud: pidesela a otro administrador.");
        }

        s.setEstado(decision);
        s.setEmpleadoResuelve(quien);
        s.setComentarioResolucion(nota.isEmpty() ? null : nota);
        s.setFechaResolucion(LocalDateTime.now());
        if (decision == EstadoSolicitudInterna.RECHAZADA) {
            s.setFechaCierre(s.getFechaResolucion());
        }
        SolicitudInterna guardada = repository.save(s);

        auditoriaService.registrar("SOLICITUD_INTERNA_" + decision, s.getEmpleadoSolicita(),
                codigo(s) + " (" + s.getTipo() + "): " + s.getAsunto()
                        + (s.getMonto() != null ? " por S/ " + s.getMonto() : "")
                        + (nota.isEmpty() ? "" : ". Comentario: " + nota));
        return guardada;
    }

    // ------------------------------------------------------------------ cerrar

    /**
     * La operacion autorizada ya se ejecuto: el ciclo se cierra. Se marca aparte de APROBADA a
     * proposito, porque entre autorizar y ejecutar hay un hueco real y conviene poder contarlo.
     */
    @Transactional
    public SolicitudInterna marcarAtendida(@NonNull Integer id, String comentario) {
        exigirAdministrador();
        SolicitudInterna s = buscar(id);
        if (s.getEstado() != EstadoSolicitudInterna.APROBADA) {
            throw new IllegalStateException("Solo se cierra una solicitud aprobada. Esta esta " + s.getEstado() + ".");
        }
        String nota = comentario == null ? "" : comentario.trim();
        if (nota.length() > LARGO_COMENTARIO) {
            throw new IllegalStateException("El comentario no puede pasar de " + LARGO_COMENTARIO + " caracteres.");
        }
        s.setEstado(EstadoSolicitudInterna.ATENDIDA);
        s.setFechaCierre(LocalDateTime.now());
        if (!nota.isEmpty()) {
            s.setComentarioResolucion(nota);
        }
        return repository.save(s);
    }

    /** Quien la pidio puede retirarla mientras nadie la haya decidido todavia. */
    @Transactional
    public SolicitudInterna cancelar(@NonNull Integer id) {
        SolicitudInterna s = buscar(id);
        Empleado quien = usuarioActualService.obtenerEmpleado();
        boolean esSuya = s.getEmpleadoSolicita() != null && quien != null
                && quien.getIdEmpleado() != null
                && quien.getIdEmpleado().equals(s.getEmpleadoSolicita().getIdEmpleado());
        if (!esSuya && !usuarioActualService.tieneRol(Roles.ADMINISTRADOR)) {
            throw new AccessDeniedException("Solo quien pidio la solicitud puede retirarla.");
        }
        if (s.getEstado() != EstadoSolicitudInterna.PENDIENTE) {
            throw new IllegalStateException("Esta solicitud ya esta " + s.getEstado() + ": ya no se puede retirar.");
        }
        s.setEstado(EstadoSolicitudInterna.CANCELADA);
        s.setFechaCierre(LocalDateTime.now());
        return repository.save(s);
    }

    // ------------------------------------------------------------------ consultar

    /**
     * El administrador ve toda la bandeja; el resto del personal ve solo lo suyo. No es una
     * restriccion de pantalla: la decide el servidor, mirando quien pregunta.
     */
    public List<SolicitudInterna> listar(EstadoSolicitudInterna estado, boolean soloMias) {
        boolean todas = usuarioActualService.tieneRol(Roles.ADMINISTRADOR) && !soloMias;
        if (todas) {
            return estado == null
                    ? repository.findByOrderByFechaSolicitudDesc()
                    : repository.findByEstadoOrderByFechaSolicitudDesc(estado);
        }
        Integer yo = usuarioActualService.obtenerEmpleado().getIdEmpleado();
        return estado == null
                ? repository.findByEmpleadoSolicitaIdEmpleadoOrderByFechaSolicitudDesc(yo)
                : repository.findByEmpleadoSolicitaIdEmpleadoAndEstadoOrderByFechaSolicitudDesc(yo, estado);
    }

    /** Lo que necesita la cabecera de la pantalla y, mas adelante, el informe de tiempos. */
    public Map<String, Object> resumen() {
        Map<String, Object> r = new LinkedHashMap<>();
        boolean esAdmin = usuarioActualService.tieneRol(Roles.ADMINISTRADOR);
        // Quien pregunta, en id de EMPLEADO. La pantalla lo necesita para saber que filas son
        // suyas: el `userId` de la sesion es el id de USUARIO, que es otra tabla y otro numero.
        Empleado yoMismo = usuarioActualService.empleadoOpcional();
        r.put("miIdEmpleado", yoMismo != null ? yoMismo.getIdEmpleado() : null);
        if (esAdmin) {
            r.put("pendientes", repository.countByEstado(EstadoSolicitudInterna.PENDIENTE));
            r.put("aprobadasSinEjecutar", repository.countByEstado(EstadoSolicitudInterna.APROBADA));
        } else {
            Integer yo = usuarioActualService.obtenerEmpleado().getIdEmpleado();
            r.put("pendientes", repository.contarDeEmpleadoEnEstado(yo, EstadoSolicitudInterna.PENDIENTE));
            r.put("aprobadasSinEjecutar", repository.contarDeEmpleadoEnEstado(yo, EstadoSolicitudInterna.APROBADA));
        }
        Double minutos = repository.minutosMediosDeRespuesta();
        r.put("minutosMediosDeRespuesta", minutos == null ? null : Math.round(minutos * 10.0) / 10.0);
        r.put("puedeDecidir", esAdmin);
        return r;
    }

    // ------------------------------------------------------------------ apoyo

    private SolicitudInterna buscar(Integer id) {
        return repository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud interna no encontrada: " + id));
    }

    private static String codigo(SolicitudInterna s) {
        return s.getCodigo() != null ? s.getCodigo() : "Solicitud #" + s.getIdSolicitudInterna();
    }

    private static String exigirTexto(String valor, String siFalta, int largo, String nombre) {
        String t = valor == null ? "" : valor.trim();
        if (t.isEmpty()) {
            throw new IllegalStateException(siFalta);
        }
        if (t.length() > largo) {
            throw new IllegalStateException(nombre + " no puede pasar de " + largo + " caracteres.");
        }
        return t;
    }

    private void exigirAdministrador() {
        if (!usuarioActualService.tieneRol(Roles.ADMINISTRADOR)) {
            throw new AccessDeniedException("Solo un administrador decide sobre las solicitudes internas.");
        }
    }
}

package pe.edu.utp.huertohostel.service;

import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import pe.edu.utp.huertohostel.entity.Empleado;
import pe.edu.utp.huertohostel.entity.EstadoSolicitudInterna;
import pe.edu.utp.huertohostel.entity.PrioridadSolicitud;
import pe.edu.utp.huertohostel.entity.SolicitudInterna;
import pe.edu.utp.huertohostel.entity.TipoSolicitudInterna;
import pe.edu.utp.huertohostel.repository.SolicitudInternaRepository;
import pe.edu.utp.huertohostel.security.Roles;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * La mesa de ayuda interna: lo que el personal pide y el administrador autoriza.
 *
 * <p>Lo que estas pruebas fijan, por encima de todo, es la SEGREGACION DE FUNCIONES: quien pide no
 * decide, ni siquiera siendo administrador. Es la diferencia con el "token de permiso temporal"
 * que proponia el analisis: alli el que se equivoca acaba firmando su propia correccion.
 */
@ExtendWith(MockitoExtension.class)
class MesaAyudaServiceTest {

    private static final int CAJERO = 5;
    private static final int ADMIN = 1;

    @Mock SolicitudInternaRepository repository;
    @Mock UsuarioActualService usuarioActualService;
    @Mock AuditoriaGestionService auditoriaService;

    MesaAyudaService mesa;

    @BeforeEach
    void preparar() {
        mesa = new MesaAyudaService(repository, usuarioActualService, auditoriaService);
    }

    // ------------------------------------------------------------------ pedir

    @Test
    void unaPeticionNaceePendienteYANombreDeQuienLaPide() {
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(CAJERO));
        devolverLoGuardado();

        SolicitudInterna s = mesa.registrar(TipoSolicitudInterna.CORRECCION_COBRO, PrioridadSolicitud.ALTA,
                "Monto mal registrado en la 205", "Teclee 150 donde eran 15.", "Pago #4", new BigDecimal("150.00"));

        assertEquals(EstadoSolicitudInterna.PENDIENTE, s.getEstado());
        assertEquals(CAJERO, s.getEmpleadoSolicita().getIdEmpleado());
        assertEquals(PrioridadSolicitud.ALTA, s.getPrioridad());
        assertEquals("Pago #4", s.getReferencia());
        assertEquals(new BigDecimal("150.00"), s.getMonto());
        assertNotNull(s.getFechaSolicitud());
        // nadie ha decidido todavia
        assertNull(s.getEmpleadoResuelve());
        assertNull(s.getFechaResolucion());
    }

    @Test
    void sinPrioridadSeAsumeMedia() {
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(CAJERO));
        devolverLoGuardado();

        SolicitudInterna s = mesa.registrar(TipoSolicitudInterna.OTRO, null, "Algo", "Porque si", null, null);

        assertEquals(PrioridadSolicitud.MEDIA, s.getPrioridad());
        assertNull(s.getReferencia());
    }

    @Test
    void sinAsuntoOSinJustificacionNoSeRegistra() {
        assertThrows(IllegalStateException.class, () -> mesa.registrar(
                TipoSolicitudInterna.OTRO, null, "   ", "Porque si", null, null));
        assertThrows(IllegalStateException.class, () -> mesa.registrar(
                TipoSolicitudInterna.OTRO, null, "Algo", "   ", null, null));
        assertThrows(IllegalStateException.class, () -> mesa.registrar(
                null, null, "Algo", "Porque si", null, null));

        verify(repository, never()).save(any());
    }

    @Test
    void unMontoNegativoNoTieneSentidoEnUnaPeticionDeDinero() {
        assertThrows(IllegalStateException.class, () -> mesa.registrar(TipoSolicitudInterna.DEVOLUCION_DINERO,
                null, "Devolver", "El huesped cancelo", null, new BigDecimal("-10")));

        verify(repository, never()).save(any());
    }

    // ------------------------------------------------------------------ decidir

    @Test
    void soloElAdministradorDecide() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> mesa.aprobar(9, null));
        assertThrows(AccessDeniedException.class, () -> mesa.rechazar(9, "no"));

        verify(repository, never()).save(any());
    }

    /**
     * El corazon del modulo: ni el administrador se autoriza a si mismo. Si pudiera, la mesa
     * dejaria constancia de una firma que no vale nada.
     */
    @Test
    void nadieDecideSobreSuPropiaSolicitud() {
        SolicitudInterna suya = pendienteDe(ADMIN);
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(suya));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(ADMIN));

        AccessDeniedException e = assertThrows(AccessDeniedException.class, () -> mesa.aprobar(9, null));

        assertEquals("No puedes decidir sobre tu propia solicitud: pidesela a otro administrador.", e.getMessage());
        verify(repository, never()).save(any());
    }

    @Test
    void aprobarDejaQuienAutorizoYCuando() {
        SolicitudInterna delCajero = pendienteDe(CAJERO);
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(delCajero));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(ADMIN));
        devolverLoGuardado();

        SolicitudInterna s = mesa.aprobar(9, "Verificado contra el comprobante.");

        assertEquals(EstadoSolicitudInterna.APROBADA, s.getEstado());
        assertEquals(ADMIN, s.getEmpleadoResuelve().getIdEmpleado());
        assertEquals("Verificado contra el comprobante.", s.getComentarioResolucion());
        assertNotNull(s.getFechaResolucion());
        // aprobada NO es atendida: la operacion todavia no se ha ejecutado
        assertNull(s.getFechaCierre());
    }

    @Test
    void rechazarSinMotivoNoSePermite() {
        SolicitudInterna delCajero = pendienteDe(CAJERO);
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(delCajero));

        // Ni siquiera llega a mirar quien decide: sin motivo no hay nada que decidir.
        assertThrows(IllegalStateException.class, () -> mesa.rechazar(9, "   "));

        verify(repository, never()).save(any());
    }

    @Test
    void rechazarCierraElTicketEnElActo() {
        SolicitudInterna delCajero = pendienteDe(CAJERO);
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(delCajero));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(ADMIN));
        devolverLoGuardado();

        SolicitudInterna s = mesa.rechazar(9, "El cobro estaba bien; revisa el comprobante.");

        assertEquals(EstadoSolicitudInterna.RECHAZADA, s.getEstado());
        assertNotNull(s.getFechaCierre());
        assertEquals(s.getFechaResolucion(), s.getFechaCierre());
    }

    @Test
    void unaSolicitudYaDecididaNoSeVuelveADecidir() {
        SolicitudInterna yaAprobada = pendienteDe(CAJERO);
        yaAprobada.setEstado(EstadoSolicitudInterna.APROBADA);
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(yaAprobada));

        assertThrows(IllegalStateException.class, () -> mesa.aprobar(9, null));

        verify(repository, never()).save(any());
    }

    @Test
    void laDecisionQuedaEnLaAuditoria() {
        SolicitudInterna delCajero = pendienteDe(CAJERO);
        delCajero.setMonto(new BigDecimal("150.00"));
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(delCajero));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(ADMIN));
        devolverLoGuardado();

        mesa.aprobar(9, "Verificado.");

        verify(auditoriaService).registrar(eq("SOLICITUD_INTERNA_APROBADA"), eq(delCajero.getEmpleadoSolicita()),
                anyString());
    }

    @Test
    void unaSolicitudQueNoExisteNoSeAprueba() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(99)).thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class, () -> mesa.aprobar(99, null));
    }

    // ------------------------------------------------------------------ cerrar

    @Test
    void soloSeCierraLoQueSeAprobo() {
        SolicitudInterna pendiente = pendienteDe(CAJERO);
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(pendiente));

        assertThrows(IllegalStateException.class, () -> mesa.marcarAtendida(9, null));

        verify(repository, never()).save(any());
    }

    @Test
    void atenderCierraElCicloYDejaLaHora() {
        SolicitudInterna aprobada = pendienteDe(CAJERO);
        aprobada.setEstado(EstadoSolicitudInterna.APROBADA);
        aprobada.setEmpleadoResuelve(empleado(ADMIN));
        aprobada.setFechaResolucion(LocalDateTime.now().minusMinutes(5));
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findById(9)).thenReturn(Optional.of(aprobada));
        devolverLoGuardado();

        SolicitudInterna s = mesa.marcarAtendida(9, "Pago #4 anulado.");

        assertEquals(EstadoSolicitudInterna.ATENDIDA, s.getEstado());
        assertNotNull(s.getFechaCierre());
        assertEquals("Pago #4 anulado.", s.getComentarioResolucion());
    }

    @Test
    void retirarLaSolicitudEsCosaDeQuienLaPidio() {
        SolicitudInterna delCajero = pendienteDe(CAJERO);
        when(repository.findById(9)).thenReturn(Optional.of(delCajero));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(7)); // otro trabajador
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> mesa.cancelar(9));

        verify(repository, never()).save(any());
    }

    @Test
    void quienLaPidioPuedeRetirarlaMientrasSigaPendiente() {
        SolicitudInterna delCajero = pendienteDe(CAJERO);
        when(repository.findById(9)).thenReturn(Optional.of(delCajero));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(CAJERO));
        devolverLoGuardado();

        SolicitudInterna s = mesa.cancelar(9);

        assertEquals(EstadoSolicitudInterna.CANCELADA, s.getEstado());
        assertNotNull(s.getFechaCierre());
    }

    @Test
    void unaSolicitudYaAprobadaNoSePuedeRetirar() {
        SolicitudInterna aprobada = pendienteDe(CAJERO);
        aprobada.setEstado(EstadoSolicitudInterna.APROBADA);
        when(repository.findById(9)).thenReturn(Optional.of(aprobada));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(CAJERO));

        assertThrows(IllegalStateException.class, () -> mesa.cancelar(9));

        verify(repository, never()).save(any());
    }

    // ------------------------------------------------------------------ consultar

    @Test
    void elAdministradorVeTodaLaBandeja() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.findByOrderByFechaSolicitudDesc()).thenReturn(List.of(pendienteDe(CAJERO)));

        assertEquals(1, mesa.listar(null, false).size());
        verify(repository, never()).findByEmpleadoSolicitaIdEmpleadoOrderByFechaSolicitudDesc(any());
    }

    @Test
    void elRestoDelPersonalSoloVeLoSuyo() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(false);
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(CAJERO));
        when(repository.findByEmpleadoSolicitaIdEmpleadoOrderByFechaSolicitudDesc(CAJERO))
                .thenReturn(List.of(pendienteDe(CAJERO)));

        assertEquals(1, mesa.listar(null, false).size());
        verify(repository, never()).findByOrderByFechaSolicitudDesc();
    }

    @Test
    void elAdministradorTambienPuedePedirVerSoloLoSuyo() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(ADMIN));
        when(repository.findByEmpleadoSolicitaIdEmpleadoOrderByFechaSolicitudDesc(ADMIN)).thenReturn(List.of());

        assertEquals(0, mesa.listar(null, true).size());
        verify(repository, never()).findByOrderByFechaSolicitudDesc();
    }

    @Test
    void elResumenDelAdministradorCuentaTodaLaBandeja() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.countByEstado(EstadoSolicitudInterna.PENDIENTE)).thenReturn(3L);
        when(repository.countByEstado(EstadoSolicitudInterna.APROBADA)).thenReturn(1L);
        when(repository.minutosMediosDeRespuesta()).thenReturn(12.3456);

        Map<String, Object> r = mesa.resumen();

        assertEquals(3L, r.get("pendientes"));
        assertEquals(1L, r.get("aprobadasSinEjecutar"));
        assertEquals(12.3, r.get("minutosMediosDeRespuesta"));
        assertEquals(true, r.get("puedeDecidir"));
    }

    @Test
    void sinNadaDecididoTodaviaElTiempoMedioEsNuloYNoCero() {
        when(usuarioActualService.tieneRol(Roles.ADMINISTRADOR)).thenReturn(true);
        when(repository.minutosMediosDeRespuesta()).thenReturn(null);

        assertNull(mesa.resumen().get("minutosMediosDeRespuesta"));
    }

    // ------------------------------------------------------------------ apoyo

    private void devolverLoGuardado() {
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static Empleado empleado(int id) {
        Empleado e = new Empleado();
        e.setIdEmpleado(id);
        return e;
    }

    private static SolicitudInterna pendienteDe(int idEmpleado) {
        SolicitudInterna s = new SolicitudInterna();
        s.setIdSolicitudInterna(9);
        s.setCodigo("MDA-000009");
        s.setTipo(TipoSolicitudInterna.CORRECCION_COBRO);
        s.setPrioridad(PrioridadSolicitud.ALTA);
        s.setAsunto("Monto mal registrado");
        s.setJustificacion("Teclee 150 donde eran 15.");
        s.setEstado(EstadoSolicitudInterna.PENDIENTE);
        s.setEmpleadoSolicita(empleado(idEmpleado));
        s.setFechaSolicitud(LocalDateTime.now().minusMinutes(10));
        return s;
    }
}

package pe.edu.utp.huertohostel.service;

import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.edu.utp.huertohostel.entity.Cliente;
import pe.edu.utp.huertohostel.entity.ConsumoEstadia;
import pe.edu.utp.huertohostel.entity.Empleado;
import pe.edu.utp.huertohostel.entity.Estadia;
import pe.edu.utp.huertohostel.entity.EstadoEstadia;
import pe.edu.utp.huertohostel.entity.EstadoSolicitud;
import pe.edu.utp.huertohostel.entity.Producto;
import pe.edu.utp.huertohostel.entity.SolicitudServicio;
import pe.edu.utp.huertohostel.repository.ConsumoEstadiaRepository;
import pe.edu.utp.huertohostel.repository.EstadiaRepository;
import pe.edu.utp.huertohostel.repository.ProductoRepository;
import pe.edu.utp.huertohostel.repository.SolicitudServicioRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * El ciclo completo de una solicitud del huesped, el canal que se abre con el check-in:
 * pedir desde la web, que recepcion la atienda y que lo cobrable acabe en el folio.
 *
 * <p>Se prueba contra {@link PortalService}, que es donde vive tanto el lado del huesped
 * (POST /api/v1/portal/solicitudes) como el del personal (/api/v1/solicitudes).
 */
@ExtendWith(MockitoExtension.class)
class PortalSolicitudesTest {

    private static final int ID_CLIENTE = 7;
    private static final int ID_ESTADIA = 21;

    @Mock EstadiaRepository estadiaRepository;
    @Mock SolicitudServicioRepository solicitudRepository;
    @Mock ProductoRepository productoRepository;
    @Mock ConsumoEstadiaRepository consumoRepository;
    @Mock EstadiaService estadiaService;
    @Mock UsuarioActualService usuarioActualService;

    PortalService portal;

    @BeforeEach
    void preparar() {
        portal = new PortalService(estadiaRepository, solicitudRepository, productoRepository,
                consumoRepository, estadiaService, usuarioActualService);
    }

    // ------------------------------------------------------------------ el canal se abre al entrar

    @Test
    void sinEstadiaEnCursoElHuespedNoPuedePedirNada() {
        clienteConEstadias(List.of());

        assertThrows(EntityNotFoundException.class,
                () -> portal.solicitarServicio("Una toalla mas", null, null));
        verify(solicitudRepository, never()).save(any());
    }

    @Test
    void sinDescripcionSeRechazaAntesDeMirarLaEstadia() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> portal.solicitarServicio("   ", null, null));

        assertEquals("Describe el servicio que necesitas.", e.getMessage());
        verify(solicitudRepository, never()).save(any());
    }

    // ------------------------------------------------------------------ el huesped pide

    @Test
    void unTextoLibreNaceePendienteYNoCobrable() {
        clienteConEstadias(List.of(estadia()));
        devolverLoGuardado();

        SolicitudServicio s = portal.solicitarServicio("Necesito una toalla mas", null, null);

        assertEquals(EstadoSolicitud.PENDIENTE, s.getEstado());
        assertFalse(s.getEsCobrable());
        assertEquals(BigDecimal.ZERO, s.getMontoUnidad());
        assertEquals((short) 1, s.getCantidad());
        assertNotNull(s.getFechaSolicitud());
        assertEquals(ID_ESTADIA, s.getEstadia().getIdEstadia());
    }

    @Test
    void unProductoDelCatalogoNaceCobrableYCongelaElPrecioDeEseMomento() {
        clienteConEstadias(List.of(estadia()));
        Producto gaseosa = producto(3, new BigDecimal("5.50"));
        when(productoRepository.findById(3)).thenReturn(Optional.of(gaseosa));
        devolverLoGuardado();

        SolicitudServicio s = portal.solicitarServicio("Dos gaseosas", 3, (short) 2);

        assertTrue(s.getEsCobrable());
        assertEquals(new BigDecimal("5.50"), s.getMontoUnidad());
        assertEquals((short) 2, s.getCantidad());

        // El hostel sube la tarifa despues de que el huesped pidio: no le cambia lo ya pedido.
        gaseosa.setPrecioVenta(new BigDecimal("9.00"));
        assertEquals(new BigDecimal("5.50"), s.getMontoUnidad());
    }

    @Test
    void unaCantidadInvalidaSeNormalizaAUno() {
        clienteConEstadias(List.of(estadia()));
        devolverLoGuardado();

        SolicitudServicio s = portal.solicitarServicio("Lo que sea", null, (short) 0);

        assertEquals((short) 1, s.getCantidad());
    }

    // ------------------------------------------------------------------ el personal la atiende

    @Test
    void tomarlaDejaRegistradoQuienLaAtiende() {
        SolicitudServicio pendiente = guardada(11, false, null, new BigDecimal("0.00"));
        when(solicitudRepository.findById(11)).thenReturn(Optional.of(pendiente));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(4));
        devolverLoGuardado();

        SolicitudServicio s = portal.cambiarEstado(11, EstadoSolicitud.EN_ATENCION);

        assertEquals(EstadoSolicitud.EN_ATENCION, s.getEstado());
        assertEquals(4, s.getEmpleadoAsignado().getIdEmpleado());
        assertNull(s.getFechaAtencion());
    }

    @Test
    void atenderlaSellaLaHoraYEsLaQueMideElTiempoDeRespuesta() {
        SolicitudServicio pendiente = guardada(12, false, null, new BigDecimal("0.00"));
        when(solicitudRepository.findById(12)).thenReturn(Optional.of(pendiente));
        when(usuarioActualService.obtenerEmpleado()).thenReturn(empleado(4));
        devolverLoGuardado();

        SolicitudServicio s = portal.cambiarEstado(12, EstadoSolicitud.ATENDIDA);

        assertEquals(EstadoSolicitud.ATENDIDA, s.getEstado());
        assertNotNull(s.getFechaAtencion());
        assertEquals(4, s.getEmpleadoAsignado().getIdEmpleado());
    }

    // ------------------------------------------------------------------ y lo cobrable llega al folio

    @Test
    void unaSolicitudNoCobrableNoSePuedeCargarAlFolio() {
        SolicitudServicio toalla = guardada(13, false, null, BigDecimal.ZERO);
        when(solicitudRepository.findById(13)).thenReturn(Optional.of(toalla));

        assertThrows(IllegalStateException.class, () -> portal.cargarAlFolio(13));
        verify(estadiaService, never()).registrarConsumo(anyInt(), any());
    }

    @Test
    void cargarAlFolioLlevaElPrecioCongeladoYLaCantidadPedida() {
        Producto gaseosa = producto(3, new BigDecimal("9.00")); // tarifa de hoy, mas alta
        SolicitudServicio s = guardada(14, true, gaseosa, new BigDecimal("5.50")); // la de cuando pidio
        s.setCantidad((short) 2);
        when(solicitudRepository.findById(14)).thenReturn(Optional.of(s));
        when(estadiaService.registrarConsumo(eq(ID_ESTADIA), any())).thenAnswer(i -> i.getArgument(1));

        portal.cargarAlFolio(14);

        ArgumentCaptor<ConsumoEstadia> cap = ArgumentCaptor.forClass(ConsumoEstadia.class);
        verify(estadiaService).registrarConsumo(eq(ID_ESTADIA), cap.capture());
        ConsumoEstadia consumo = cap.getValue();
        assertEquals(3, consumo.getProducto().getIdProducto());
        assertEquals((short) 2, consumo.getCantidad());
        assertEquals(new BigDecimal("5.50"), consumo.getPrecioUnitario());
        assertEquals(14, consumo.getSolicitud().getIdSolicitud());
    }

    /**
     * Regresion del 05/12/2026: nada registraba que una solicitud ya se habia cobrado, asi que
     * pulsar el boton dos veces le cobraba al huesped el mismo pedido dos veces.
     */
    @Test
    void lamismaSolicitudNoSePuedeCargarDosVeces() {
        Producto gaseosa = producto(3, new BigDecimal("5.50"));
        SolicitudServicio s = guardada(15, true, gaseosa, new BigDecimal("5.50"));
        when(solicitudRepository.findById(15)).thenReturn(Optional.of(s));
        when(consumoRepository.existsBySolicitudIdSolicitud(15)).thenReturn(true);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> portal.cargarAlFolio(15));

        assertEquals("Esta solicitud ya se cargo al folio.", e.getMessage());
        verify(estadiaService, never()).registrarConsumo(anyInt(), any());
    }

    // ------------------------------------------------------------------ apoyo

    private void clienteConEstadias(List<Estadia> estadias) {
        Cliente c = new Cliente();
        c.setIdCliente(ID_CLIENTE);
        when(usuarioActualService.obtenerCliente()).thenReturn(c);
        when(estadiaRepository.findByClienteAndEstado(ID_CLIENTE, EstadoEstadia.EN_CURSO))
                .thenReturn(estadias);
    }

    private void devolverLoGuardado() {
        when(solicitudRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static Estadia estadia() {
        Estadia e = new Estadia();
        e.setIdEstadia(ID_ESTADIA);
        return e;
    }

    private static Producto producto(int id, BigDecimal precio) {
        Producto p = new Producto();
        p.setIdProducto(id);
        p.setPrecioVenta(precio);
        return p;
    }

    private static Empleado empleado(int id) {
        Empleado e = new Empleado();
        e.setIdEmpleado(id);
        return e;
    }

    private static SolicitudServicio guardada(int id, boolean cobrable, Producto producto,
                                              BigDecimal montoUnidad) {
        SolicitudServicio s = new SolicitudServicio();
        s.setIdSolicitud(id);
        s.setEstadia(estadia());
        s.setDescripcion("Pedido del huesped");
        s.setCantidad((short) 1);
        s.setEstado(EstadoSolicitud.PENDIENTE);
        s.setEsCobrable(cobrable);
        s.setProducto(producto);
        s.setMontoUnidad(montoUnidad);
        return s;
    }
}

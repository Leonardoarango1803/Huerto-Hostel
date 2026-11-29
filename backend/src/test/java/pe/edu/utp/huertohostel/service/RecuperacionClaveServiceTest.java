package pe.edu.utp.huertohostel.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.edu.utp.huertohostel.entity.Cliente;
import pe.edu.utp.huertohostel.entity.TipoUsuarioEnum;
import pe.edu.utp.huertohostel.entity.TokenRecuperacion;
import pe.edu.utp.huertohostel.entity.Usuario;
import pe.edu.utp.huertohostel.exception.AccesoBloqueadoException;
import pe.edu.utp.huertohostel.repository.ClienteRepository;
import pe.edu.utp.huertohostel.repository.TokenRecuperacionRepository;
import pe.edu.utp.huertohostel.repository.UsuarioRepository;
import pe.edu.utp.huertohostel.security.ProteccionLoginService;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RecuperacionClaveServiceTest {

    @Mock UsuarioRepository usuarioRepository;
    @Mock ClienteRepository clienteRepository;
    @Mock TokenRecuperacionRepository tokenRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock CuentaService cuentaService;
    @Mock ProteccionLoginService proteccion;
    @Mock CorreoService correo;
    @Mock AuditoriaGestionService auditoria;

    private static final Clock RELOJ = Clock.fixed(Instant.parse("2026-11-15T15:00:00Z"), ZoneId.of("America/Lima"));
    private static final LocalDateTime AHORA = LocalDateTime.now(RELOJ);

    private RecuperacionClaveService servicio;
    private Usuario huesped;

    @BeforeEach
    void preparar() {
        servicio = new RecuperacionClaveService(usuarioRepository, clienteRepository, tokenRepository, passwordEncoder,
                cuentaService, proteccion, correo, auditoria, RELOJ, "https://huerto.test/");
        Cliente c = new Cliente();
        c.setIdCliente(5);
        c.setNombres("Ana Lucia");
        c.setCorreo("ana@correo.test");
        huesped = new Usuario();
        huesped.setIdUsuario(9);
        huesped.setUsername("ana@correo.test");
        huesped.setTipoUsuario(TipoUsuarioEnum.CLIENTE);
        huesped.setEstado(true);
        huesped.setCliente(c);
        when(clienteRepository.findFirstByCorreoIgnoreCase("ana@correo.test")).thenReturn(Optional.of(c));
        when(usuarioRepository.findByClienteIdCliente(5)).thenReturn(Optional.of(huesped));
        when(tokenRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(passwordEncoder.encode(anyString())).thenAnswer(i -> "hash:" + i.getArgument(0));
    }

    /** Pide el enlace y devuelve el token que viajo en el correo (el que la base nunca guarda). */
    private String pedirYCapturarToken() {
        servicio.solicitar("  ANA@correo.test ", "1.1.1.1");
        ArgumentCaptor<String> texto = ArgumentCaptor.forClass(String.class);
        verify(correo).enviar(eq("ana@correo.test"), eq("Ana"), contains("nueva contraseña"), anyString(), texto.capture());
        Matcher m = Pattern.compile("restablecer\\?token=([A-Za-z0-9_-]+)").matcher(texto.getValue());
        assertTrue(m.find(), texto.getValue());
        return m.group(1);
    }

    @Test
    void elCorreoLlevaUnEnlaceYLaBaseSoloGuardaElHash() {
        String token = pedirYCapturarToken();
        ArgumentCaptor<TokenRecuperacion> guardado = ArgumentCaptor.forClass(TokenRecuperacion.class);
        verify(tokenRepository).save(guardado.capture());
        TokenRecuperacion t = guardado.getValue();
        assertEquals(RecuperacionClaveService.hash(token), t.getTokenHash());
        assertFalse(t.getTokenHash().contains(token));
        assertEquals(AHORA.plusMinutes(30), t.getExpiraEn());
        verify(tokenRepository).anularVigentes(9, AHORA); // un enlace nuevo anula los anteriores
        assertTrue(token.length() >= 40, "32 bytes al azar");
    }

    @Test
    void unCorreoSinCuentaNoEnviaNadaPeroNoFalla() {
        when(clienteRepository.findFirstByCorreoIgnoreCase("nadie@correo.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("nadie@correo.test")).thenReturn(Optional.empty());
        servicio.solicitar("nadie@correo.test", "1.1.1.1");
        verify(correo, never()).enviar(any(), any(), any(), any(), any());
        verify(tokenRepository, never()).save(any());
    }

    @Test
    void elPersonalNoRecuperaPorCorreo() {
        Usuario empleado = new Usuario();
        empleado.setTipoUsuario(TipoUsuarioEnum.EMPLEADO);
        empleado.setEstado(true);
        when(clienteRepository.findFirstByCorreoIgnoreCase("maria@hostel.test")).thenReturn(Optional.empty());
        when(usuarioRepository.findByUsername("maria@hostel.test")).thenReturn(Optional.of(empleado));
        servicio.solicitar("maria@hostel.test", "1.1.1.1");
        verify(correo, never()).enviar(any(), any(), any(), any(), any());
    }

    @Test
    void masDeTresPedidosPorHoraDelMismoCorreoSeIgnoranEnSilencio() {
        for (int i = 0; i < 5; i++) servicio.solicitar("ana@correo.test", "1.1.1." + i);
        verify(correo, times(3)).enviar(any(), any(), any(), any(), any());
    }

    @Test
    void demasiadosPedidosDesdeLaMismaConexionSeFrenan() {
        when(clienteRepository.findFirstByCorreoIgnoreCase(anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < 10; i++) servicio.solicitar("x" + i + "@correo.test", "9.9.9.9");
        assertThrows(AccesoBloqueadoException.class, () -> servicio.solicitar("otro@correo.test", "9.9.9.9"));
    }

    @Test
    void conElEnlaceVigenteCambiaLaClaveCierraSesionesYAvisa() {
        String token = pedirYCapturarToken();
        TokenRecuperacion t = new TokenRecuperacion();
        t.setUsuario(huesped);
        t.setTokenHash(RecuperacionClaveService.hash(token));
        t.setExpiraEn(AHORA.plusMinutes(10));
        when(tokenRepository.findByTokenHash(RecuperacionClaveService.hash(token))).thenReturn(Optional.of(t));
        huesped.setDebeCambiarPassword(true);

        assertTrue(servicio.tokenVigente(token));
        servicio.restablecer(token, "NuevaClave2026");

        assertEquals("hash:NuevaClave2026", huesped.getPasswordHash());
        assertEquals(AHORA, huesped.getPasswordActualizada(), "los JWT anteriores dejan de valer");
        assertFalse(huesped.getDebeCambiarPassword());
        assertNotNull(t.getUsadoEn());
        verify(cuentaService).invalidarCache("ana@correo.test");
        verify(proteccion).desbloquear("ana@correo.test");
        verify(correo).enviar(eq("ana@correo.test"), eq("Ana"), contains("cambió"), anyString(), anyString());
    }

    @Test
    void unEnlaceUsadoOVencidoNoSirve() {
        TokenRecuperacion usado = new TokenRecuperacion();
        usado.setUsuario(huesped);
        usado.setExpiraEn(AHORA.plusMinutes(10));
        usado.setUsadoEn(AHORA.minusMinutes(1));
        when(tokenRepository.findByTokenHash(RecuperacionClaveService.hash("usado"))).thenReturn(Optional.of(usado));
        TokenRecuperacion vencido = new TokenRecuperacion();
        vencido.setUsuario(huesped);
        vencido.setExpiraEn(AHORA.minusSeconds(1));
        when(tokenRepository.findByTokenHash(RecuperacionClaveService.hash("vencido"))).thenReturn(Optional.of(vencido));

        assertThrows(IllegalStateException.class, () -> servicio.restablecer("usado", "NuevaClave2026"));
        assertThrows(IllegalStateException.class, () -> servicio.restablecer("vencido", "NuevaClave2026"));
        assertThrows(IllegalStateException.class, () -> servicio.restablecer("no-existe", "NuevaClave2026"));
        assertFalse(servicio.tokenVigente(null));
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void laClaveNuevaCumpleLaPolitica() {
        TokenRecuperacion t = new TokenRecuperacion();
        t.setUsuario(huesped);
        t.setExpiraEn(AHORA.plusMinutes(10));
        when(tokenRepository.findByTokenHash(RecuperacionClaveService.hash("tok"))).thenReturn(Optional.of(t));
        assertThrows(IllegalStateException.class, () -> servicio.restablecer("tok", "corta1"));
        assertThrows(IllegalStateException.class, () -> servicio.restablecer("tok", "sololetrasaqui"));
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void correoInvalidoSeRechazaYLasPlantillasEscapanHtml() {
        assertThrows(IllegalArgumentException.class, () -> servicio.solicitar("sin-arroba", "1.1.1.1"));
        assertTrue(RecuperacionClaveService.Plantillas.recuperar("<b>Eva</b>", "https://x/restablecer?token=a", 30, false)
                .contains("&lt;b&gt;Eva&lt;/b&gt;"));
        assertEquals("a***@correo.test", CorreoService.enmascarar("ana@correo.test"));
    }
}

package pe.edu.utp.huertohostel.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.huertohostel.entity.Cliente;
import pe.edu.utp.huertohostel.entity.TipoUsuarioEnum;
import pe.edu.utp.huertohostel.entity.TokenRecuperacion;
import pe.edu.utp.huertohostel.entity.Usuario;
import pe.edu.utp.huertohostel.exception.AccesoBloqueadoException;
import pe.edu.utp.huertohostel.repository.ClienteRepository;
import pe.edu.utp.huertohostel.repository.TokenRecuperacionRepository;
import pe.edu.utp.huertohostel.repository.UsuarioRepository;
import pe.edu.utp.huertohostel.security.PoliticaClaves;
import pe.edu.utp.huertohostel.security.ProteccionLoginService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Olvide mi contrasena" para los huespedes del portal (decision del usuario: el personal sigue pidiendo al
 * administrador que le restablezca la clave, con reautenticacion y auditoria).
 *
 * <ol>
 *   <li>{@link #solicitar}: si el correo es de una cuenta de huesped activa, crea un token de un solo uso (30 min) y
 *   envia el enlace. Responde siempre igual, exista o no la cuenta, para no revelar que correos estan registrados.</li>
 *   <li>{@link #restablecer}: con el token vigente fija la clave nueva, cierra todas las sesiones abiertas (sello
 *   password_actualizada del JWT), levanta el bloqueo por intentos fallidos y avisa por correo que la clave cambio.</li>
 * </ol>
 * En la base solo se guarda el hash SHA-256 del token. Limites en memoria: 3 enlaces por correo y 10 por IP cada hora.
 */
@Service
@Transactional(readOnly = true)
public class RecuperacionClaveService {

    static final Duration VIGENCIA = Duration.ofMinutes(30);
    static final Duration VENTANA_LIMITE = Duration.ofHours(1);
    static final int MAX_POR_CORREO = 3;
    static final int MAX_POR_IP = 10;

    private static final SecureRandom AZAR = new SecureRandom();

    private final UsuarioRepository usuarioRepository;
    private final ClienteRepository clienteRepository;
    private final TokenRecuperacionRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final CuentaService cuentaService;
    private final ProteccionLoginService proteccion;
    private final CorreoService correo;
    private final AuditoriaGestionService auditoria;
    private final Clock clock;
    private final String webUrl;

    private final Map<String, Deque<Instant>> pedidosPorCorreo = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> pedidosPorIp = new ConcurrentHashMap<>();

    public RecuperacionClaveService(UsuarioRepository usuarioRepository, ClienteRepository clienteRepository,
                                    TokenRecuperacionRepository tokenRepository, PasswordEncoder passwordEncoder,
                                    CuentaService cuentaService, ProteccionLoginService proteccion,
                                    CorreoService correo, AuditoriaGestionService auditoria, Clock clock,
                                    @Value("${app.web-url:http://localhost:5173}") String webUrl) {
        this.usuarioRepository = usuarioRepository;
        this.clienteRepository = clienteRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.cuentaService = cuentaService;
        this.proteccion = proteccion;
        this.correo = correo;
        this.auditoria = auditoria;
        this.clock = clock;
        this.webUrl = webUrl.endsWith("/") ? webUrl.substring(0, webUrl.length() - 1) : webUrl;
    }

    // ------------------------------------------------------------------ 1. pedir el enlace

    @Transactional
    public void solicitar(String correoIngresado, String ip) {
        String email = correoIngresado == null ? "" : correoIngresado.trim().toLowerCase(Locale.ROOT);
        if (email.isEmpty() || !email.contains("@") || email.length() > 100) {
            throw new IllegalArgumentException("Escribe el correo con el que creaste tu cuenta.");
        }
        Instant ahora = clock.instant();
        // Por IP si se avisa (no revela nada de la cuenta); por correo se calla para no confirmar que existe.
        if (!dentroDelLimite(pedidosPorIp, ip == null ? "?" : ip, MAX_POR_IP, ahora)) {
            throw new AccesoBloqueadoException("Demasiados pedidos desde esta conexión. Inténtalo en una hora.",
                    VENTANA_LIMITE.toSeconds());
        }
        if (!dentroDelLimite(pedidosPorCorreo, email, MAX_POR_CORREO, ahora)) {
            return;
        }
        Optional<Usuario> cuenta = cuentaDeHuesped(email);
        if (cuenta.isEmpty()) {
            return; // misma respuesta que si existiera
        }
        Usuario usuario = cuenta.get();
        LocalDateTime hoy = LocalDateTime.now(clock);
        tokenRepository.anularVigentes(usuario.getIdUsuario(), hoy);

        byte[] bytes = new byte[32];
        AZAR.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        TokenRecuperacion t = new TokenRecuperacion();
        t.setUsuario(usuario);
        t.setTokenHash(hash(token));
        t.setCreadoEn(hoy);
        t.setExpiraEn(hoy.plus(VIGENCIA));
        t.setIp(ip != null && ip.length() > 64 ? ip.substring(0, 64) : ip);
        tokenRepository.save(t);

        Cliente c = usuario.getCliente();
        String nombre = c != null && c.getNombres() != null ? c.getNombres().split(" ")[0] : "";
        String enlace = webUrl + "/restablecer?token=" + token;
        correo.enviar(destinoDe(usuario, email), nombre, "Crea una nueva contraseña · El Huerto Hostel",
                Plantillas.recuperar(nombre, enlace, VIGENCIA.toMinutes(), usuario.getGoogleSub() != null),
                "Hola " + nombre + ":\n\nPara crear una nueva contraseña entra a este enlace (vale " + VIGENCIA.toMinutes()
                        + " minutos y un solo uso):\n" + enlace + "\n\nSi no lo pediste, ignora este correo: tu contraseña sigue igual.\n\nEl Huerto Hostel");
    }

    // ------------------------------------------------------------------ 2. usar el enlace

    /** Para la pantalla: si el enlace sigue sirviendo (sin decir de quien es). */
    public boolean tokenVigente(String token) {
        return buscarVigente(token).isPresent();
    }

    @Transactional
    public void restablecer(String token, String nueva) {
        TokenRecuperacion t = buscarVigente(token).orElseThrow(() -> new IllegalStateException(
                "El enlace venció o ya se usó. Pide uno nuevo desde \"¿Olvidaste tu contraseña?\"."));
        Usuario usuario = t.getUsuario();
        PoliticaClaves.validar(nueva, usuario.getUsername());

        LocalDateTime ahora = LocalDateTime.now(clock);
        usuario.setPasswordHash(passwordEncoder.encode(nueva));
        usuario.setDebeCambiarPassword(false);
        usuario.setPasswordActualizada(ahora); // los JWT emitidos antes dejan de valer: se cierran todas las sesiones
        usuarioRepository.save(usuario);
        t.setUsadoEn(ahora);
        tokenRepository.save(t);
        tokenRepository.anularVigentes(usuario.getIdUsuario(), ahora);
        cuentaService.invalidarCache(usuario.getUsername());
        proteccion.desbloquear(usuario.getUsername());
        auditoria.registrar("CLAVE_RECUPERADA", null, "Huesped " + usuario.getUsername() + " creo una nueva contrasena desde el enlace del correo");

        Cliente c = usuario.getCliente();
        String nombre = c != null && c.getNombres() != null ? c.getNombres().split(" ")[0] : "";
        correo.enviar(destinoDe(usuario, null), nombre, "Tu contraseña cambió · El Huerto Hostel",
                Plantillas.claveCambiada(nombre, webUrl + "/ingresar"),
                "Hola " + nombre + ":\n\nLa contraseña de tu cuenta en El Huerto Hostel acaba de cambiar.\nSi no fuiste tú, avísanos de inmediato en recepción.\n\nEl Huerto Hostel");
    }

    // ------------------------------------------------------------------ apoyo

    /** Cuenta de huesped activa por el correo de su ficha o por su usuario (en la web el usuario es el correo). */
    Optional<Usuario> cuentaDeHuesped(String email) {
        Optional<Usuario> u = clienteRepository.findFirstByCorreoIgnoreCase(email)
                .flatMap(c -> usuarioRepository.findByClienteIdCliente(c.getIdCliente()));
        if (u.isEmpty()) {
            u = usuarioRepository.findByUsername(email);
        }
        return u.filter(x -> x.getTipoUsuario() == TipoUsuarioEnum.CLIENTE && !Boolean.FALSE.equals(x.getEstado()));
    }

    private static String destinoDe(Usuario u, String porDefecto) {
        Cliente c = u.getCliente();
        if (c != null && c.getCorreo() != null && !c.getCorreo().isBlank()) return c.getCorreo().trim();
        if (u.getUsername() != null && u.getUsername().contains("@")) return u.getUsername();
        return porDefecto;
    }

    private Optional<TokenRecuperacion> buscarVigente(String token) {
        if (token == null || token.isBlank() || token.length() > 100) return Optional.empty();
        LocalDateTime ahora = LocalDateTime.now(clock);
        return tokenRepository.findByTokenHash(hash(token.trim()))
                .filter(t -> t.getUsadoEn() == null && t.getExpiraEn().isAfter(ahora))
                .filter(t -> t.getUsuario() != null && !Boolean.FALSE.equals(t.getUsuario().getEstado())
                        && t.getUsuario().getTipoUsuario() == TipoUsuarioEnum.CLIENTE);
    }

    private static boolean dentroDelLimite(Map<String, Deque<Instant>> mapa, String clave, int maximo, Instant ahora) {
        Deque<Instant> marcas = mapa.computeIfAbsent(clave, k -> new ArrayDeque<>());
        synchronized (marcas) {
            while (!marcas.isEmpty() && marcas.peekFirst().isBefore(ahora.minus(VENTANA_LIMITE))) {
                marcas.pollFirst();
            }
            if (marcas.size() >= maximo) return false;
            marcas.addLast(ahora);
            return true;
        }
    }

    static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Correos en HTML sencillo (tablas e estilos en linea, como piden los clientes de correo). */
    static final class Plantillas {
        private Plantillas() {}

        private static String marco(String contenido) {
            return "<div style=\"background:#FBF7F0;padding:24px 12px;font-family:Arial,Helvetica,sans-serif;color:#1F2A1D\">"
                    + "<table role=\"presentation\" width=\"100%\" style=\"max-width:520px;margin:0 auto;background:#ffffff;border:1px solid #EFE6D6;border-radius:16px\">"
                    + "<tr><td style=\"padding:20px 24px;border-bottom:1px solid #EFE6D6;font-size:18px;font-weight:bold;color:#2D5A27\">El Huerto Hostel</td></tr>"
                    + "<tr><td style=\"padding:24px;font-size:15px;line-height:1.55\">" + contenido + "</td></tr>"
                    + "</table><p style=\"text-align:center;font-size:12px;color:#7A7468;margin-top:16px\">Ica, Perú · Este es un correo automático.</p></div>";
        }

        static String recuperar(String nombre, String enlace, long minutos, boolean conGoogle) {
            return marco("<p style=\"margin:0 0 12px\">Hola " + escapar(nombre) + ":</p>"
                    + "<p style=\"margin:0 0 20px\">Recibimos un pedido para crear una nueva contraseña de tu cuenta.</p>"
                    + "<p style=\"margin:0 0 20px;text-align:center\"><a href=\"" + escapar(enlace) + "\" style=\"display:inline-block;background:#C4532F;color:#ffffff;text-decoration:none;font-weight:bold;padding:14px 26px;border-radius:999px\">Crear nueva contraseña</a></p>"
                    + "<p style=\"margin:0 0 12px;font-size:13px;color:#5B5548\">El enlace vale " + minutos + " minutos y sirve una sola vez.</p>"
                    + (conGoogle ? "<p style=\"margin:0 0 12px;font-size:13px;color:#5B5548\">También puedes seguir entrando con tu cuenta de Google.</p>" : "")
                    + "<p style=\"margin:0;font-size:13px;color:#5B5548\">Si no lo pediste, ignora este correo: tu contraseña sigue igual.</p>");
        }

        static String claveCambiada(String nombre, String ingresar) {
            return marco("<p style=\"margin:0 0 12px\">Hola " + escapar(nombre) + ":</p>"
                    + "<p style=\"margin:0 0 16px\">La contraseña de tu cuenta acaba de cambiar y cerramos las sesiones que tenías abiertas.</p>"
                    + "<p style=\"margin:0 0 16px\"><a href=\"" + escapar(ingresar) + "\" style=\"color:#2D5A27;font-weight:bold\">Ingresar a mi cuenta</a></p>"
                    + "<p style=\"margin:0;font-size:13px;color:#5B5548\">Si no fuiste tú, avísanos de inmediato en recepción.</p>");
        }

        static String escapar(String s) {
            return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
        }
    }
}

package pe.edu.utp.huertohostel.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Envio de correos con la API HTTP de Brevo (https://api.brevo.com/v3/smtp/email). Se usa la API y no SMTP porque
 * los servicios gratuitos de Render suelen tener bloqueados los puertos SMTP.
 *
 * <ul>
 *   <li>Sin {@code app.correo.brevo-api-key} (en local) no se envia nada: el correo se escribe en el log del backend,
 *   enlaces incluidos, para poder probar el flujo sin cuenta de correo.</li>
 *   <li>Se envia en segundo plano y despues de confirmar la transaccion: la respuesta al usuario no espera a Brevo
 *   (ni deja ver por el tiempo de respuesta si una cuenta existe) y nunca sale un correo de algo que se deshizo.</li>
 *   <li>Si Brevo falla se registra el error; no se reintenta (el usuario puede pedir otro enlace).</li>
 * </ul>
 */
@Service
public class CorreoService {

    private static final Logger log = LoggerFactory.getLogger(CorreoService.class);
    private static final String URL = "https://api.brevo.com/v3/smtp/email";

    private final String apiKey;
    private final String remitente;
    private final String remitenteNombre;
    private final RestClient http;
    private final ExecutorService envios = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "correo");
        t.setDaemon(true);
        return t;
    });

    /** Solo para desarrollo: sin Brevo, escribir el correo completo (con el enlace) en el log. Apagado por defecto. */
    private final boolean mostrarEnLog;

    public CorreoService(@Value("${app.correo.brevo-api-key:}") String apiKey,
                         @Value("${app.correo.remitente:}") String remitente,
                         @Value("${app.correo.remitente-nombre:El Huerto Hostel}") String remitenteNombre,
                         @Value("${app.correo.mostrar-en-log:false}") boolean mostrarEnLog) {
        this.mostrarEnLog = mostrarEnLog;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.remitente = remitente == null ? "" : remitente.trim();
        this.remitenteNombre = remitenteNombre;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(5000);
        f.setReadTimeout(10000);
        this.http = RestClient.builder().requestFactory(f).build();
    }

    /** true si hay clave y remitente: los correos salen de verdad. */
    public boolean activo() {
        return !apiKey.isEmpty() && !remitente.isEmpty();
    }

    /** Programa el envio (tras el commit si hay transaccion). No lanza: un fallo de correo no deshace la operacion. */
    public void enviar(String para, String nombre, String asunto, String html, String texto) {
        Runnable tarea = () -> envios.execute(() -> enviarAhora(para, nombre, asunto, html, texto));
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tarea.run();
                }
            });
        } else {
            tarea.run();
        }
    }

    void enviarAhora(String para, String nombre, String asunto, String html, String texto) {
        if (!activo()) {
            if (mostrarEnLog) {
                log.info("[correo sin enviar: modo desarrollo] Para: {} | Asunto: {}\n{}", para, asunto, texto);
            } else {
                // Sin el contenido: un enlace de recuperacion en los logs de produccion seria una puerta abierta.
                log.warn("Correo NO enviado a {} ({}): falta configurar BREVO_API_KEY y MAIL_FROM.", enmascarar(para), asunto);
            }
            return;
        }
        try {
            Map<String, Object> cuerpo = Map.of(
                    "sender", Map.of("name", remitenteNombre, "email", remitente),
                    "to", List.of(nombre == null || nombre.isBlank() ? Map.of("email", para) : Map.of("email", para, "name", nombre)),
                    "subject", asunto,
                    "htmlContent", html,
                    "textContent", texto);
            http.post().uri(URL)
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(cuerpo)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Correo enviado a {} ({})", enmascarar(para), asunto);
        } catch (Exception e) {
            log.error("No se pudo enviar el correo a {} ({}): {}", enmascarar(para), asunto, e.getMessage());
        }
    }

    /** "ana.rojas@gmail.com" -> "a***@gmail.com": el log no guarda correos completos. */
    static String enmascarar(String correo) {
        if (correo == null) return "";
        int arroba = correo.indexOf('@');
        return arroba <= 1 ? "***" + (arroba >= 0 ? correo.substring(arroba) : "") : correo.charAt(0) + "***" + correo.substring(arroba);
    }

    @PreDestroy
    void cerrar() {
        envios.shutdown();
    }
}

package pe.edu.utp.huertohostel.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.huertohostel.security.CaptchaService;
import pe.edu.utp.huertohostel.service.RecuperacionClaveService;

import java.util.Map;

/**
 * "Olvide mi contrasena" (huespedes). Publico: quien lo usa no tiene sesion. El pedido del enlace exige captcha y
 * responde siempre lo mismo, exista o no la cuenta.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class RecuperacionClaveController {

    static final String MENSAJE = "Si el correo tiene una cuenta, te enviamos un enlace para crear una nueva contraseña. "
            + "Revisa tu bandeja de entrada y la carpeta de spam.";

    private final RecuperacionClaveService recuperacion;
    private final CaptchaService captcha;

    public RecuperacionClaveController(RecuperacionClaveService recuperacion, CaptchaService captcha) {
        this.recuperacion = recuperacion;
        this.captcha = captcha;
    }

    /** {correo, captcha}: envia el enlace si corresponde. */
    @PostMapping("/recuperar")
    public ResponseEntity<Map<String, String>> recuperar(@RequestBody Map<String, String> body, HttpServletRequest http) {
        String ip = AuthController.ipCliente(http);
        captcha.exigir(body.get("captcha"), ip);
        recuperacion.solicitar(body.get("correo"), ip);
        return ResponseEntity.ok(Map.of("mensaje", MENSAJE));
    }

    /** Si el enlace sigue sirviendo (para avisar antes de que escriba la clave). */
    @GetMapping("/restablecer")
    public ResponseEntity<Map<String, Boolean>> vigente(@RequestParam String token) {
        return ResponseEntity.ok(Map.of("vigente", recuperacion.tokenVigente(token)));
    }

    /** {token, password}: fija la clave nueva y cierra las sesiones abiertas. */
    @PostMapping("/restablecer")
    public ResponseEntity<Map<String, String>> restablecer(@RequestBody Map<String, String> body) {
        recuperacion.restablecer(body.get("token"), body.get("password"));
        return ResponseEntity.ok(Map.of("mensaje", "Listo, tu contraseña cambió. Ya puedes ingresar con ella."));
    }
}

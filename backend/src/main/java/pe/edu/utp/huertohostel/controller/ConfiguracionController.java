package pe.edu.utp.huertohostel.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.utp.huertohostel.entity.ConfiguracionHotel;
import pe.edu.utp.huertohostel.security.Roles;
import pe.edu.utp.huertohostel.service.ConfiguracionHotelService;

/** Datos del hotel para el comprobante. Solo el administrador los edita. */
@RestController
@RequestMapping("/api/v1/configuracion/hotel")
@PreAuthorize(Roles.SOLO_ADMIN)
public class ConfiguracionController {

    private final ConfiguracionHotelService configuracionHotelService;

    public ConfiguracionController(ConfiguracionHotelService configuracionHotelService) {
        this.configuracionHotelService = configuracionHotelService;
    }

    @GetMapping
    public ResponseEntity<ConfiguracionHotel> obtener() {
        return ResponseEntity.ok(configuracionHotelService.obtener());
    }

    @PutMapping
    public ResponseEntity<ConfiguracionHotel> guardar(@RequestBody ConfiguracionHotel datos) {
        return ResponseEntity.ok(configuracionHotelService.guardar(datos));
    }
}

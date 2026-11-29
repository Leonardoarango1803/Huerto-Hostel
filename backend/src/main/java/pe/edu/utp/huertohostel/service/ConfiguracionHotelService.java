package pe.edu.utp.huertohostel.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.huertohostel.entity.ConfiguracionHotel;
import pe.edu.utp.huertohostel.repository.ConfiguracionHotelRepository;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Datos del hotel que se imprimen en el comprobante. Viven en la base (fila unica) y se editan
 * desde Configuracion, en vez de ser variables de entorno: corregir un telefono no deberia
 * exigir acceso a Render ni un redespliegue.
 */
@Service
@Transactional(readOnly = true)
public class ConfiguracionHotelService {

    private static final short ID = 1;

    private final ConfiguracionHotelRepository repositorio;
    private final Clock clock;

    public ConfiguracionHotelService(ConfiguracionHotelRepository repositorio, Clock clock) {
        this.repositorio = repositorio;
        this.clock = clock;
    }

    /**
     * La fila la siembra la migracion V34. Si aun asi faltara, se devuelve una en memoria con los
     * valores por defecto: el comprobante debe poder emitirse igual.
     */
    public ConfiguracionHotel obtener() {
        return repositorio.findById(ID).orElseGet(() -> {
            ConfiguracionHotel c = new ConfiguracionHotel();
            c.setNombre("El Huerto Hostel");
            c.setMensajePie("Gracias por su visita");
            return c;
        });
    }

    /**
     * Guarda los datos. Los campos en blanco se normalizan a null para que el comprobante
     * simplemente no imprima esa linea, en vez de dejar un rotulo vacio.
     */
    @Transactional
    public ConfiguracionHotel guardar(ConfiguracionHotel datos) {
        if (datos.getNombre() == null || datos.getNombre().isBlank()) {
            throw new IllegalStateException("El nombre del hotel es obligatorio.");
        }
        ConfiguracionHotel actual = repositorio.findById(ID).orElseGet(ConfiguracionHotel::new);
        actual.setIdConfiguracion(ID);
        actual.setNombre(datos.getNombre().trim());
        actual.setRuc(enBlancoANulo(datos.getRuc()));
        actual.setDireccion(enBlancoANulo(datos.getDireccion()));
        actual.setTelefono(enBlancoANulo(datos.getTelefono()));
        actual.setCorreo(enBlancoANulo(datos.getCorreo()));
        actual.setMensajePie(enBlancoANulo(datos.getMensajePie()));
        actual.setFechaActualizacion(LocalDateTime.now(clock));
        return repositorio.save(actual);
    }

    private static String enBlancoANulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }
}

package pe.edu.utp.huertohostel.service;

import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.huertohostel.dto.Chequeo;
import pe.edu.utp.huertohostel.entity.EventoMonitoreo;
import pe.edu.utp.huertohostel.entity.SeveridadEvento;
import pe.edu.utp.huertohostel.repository.EventoMonitoreoRepository;

import javax.sql.DataSource;
import java.lang.management.ManagementFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Monitoreo del servicio (Lab 15). Observa las metricas tecnicas del sistema, las compara con
 * umbrales configurables y abre o cierra eventos por si solo.
 *
 * <p>Por que estas metricas y no otras: son los puntos donde este sistema realmente se rompe.
 * La base esta en Supabase fuera del pais (latencia), el pool de Hikari es de 5 conexiones
 * (se satura antes que nada), Render free tiene poca memoria, y la liberacion de reservas
 * corre sola cada 15 minutos: si se detiene nadie se entera hasta que una habitacion queda
 * bloqueada. Los 5xx son el sintoma que el usuario sufre primero.
 *
 * <p>Los eventos se guardan para que la disponibilidad, el MTTD y el MTTR se calculen con datos
 * medidos. Mientras no haya ocurrido nada, los indicadores dicen exactamente eso.
 */
@Service
public class MonitoreoService {

    private static final Logger log = LoggerFactory.getLogger(MonitoreoService.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbc;
    private final MeterRegistry meterRegistry;
    private final LiberacionReservasService liberacionReservasService;
    private final EventoMonitoreoRepository eventoRepository;
    private final Clock clock;

    @Value("${app.monitoreo.bd-latencia-advertencia}") private double bdLatAdv;
    @Value("${app.monitoreo.bd-latencia-critico}") private double bdLatCrit;
    @Value("${app.monitoreo.conexiones-advertencia}") private double conexAdv;
    @Value("${app.monitoreo.conexiones-critico}") private double conexCrit;
    @Value("${app.monitoreo.memoria-advertencia}") private double memAdv;
    @Value("${app.monitoreo.memoria-critico}") private double memCrit;
    @Value("${app.monitoreo.job-advertencia-min}") private double jobAdv;
    @Value("${app.monitoreo.job-critico-min}") private double jobCrit;
    @Value("${app.monitoreo.errores-advertencia}") private double errAdv;
    @Value("${app.monitoreo.errores-critico}") private double errCrit;
    @Value("${app.monitoreo.ventana-indicadores-dias}") private int ventanaDias;

    /** 5xx acumulados en la revision anterior: la metrica es cuantos aparecieron desde entonces. */
    private final AtomicLong erroresEnUltimaRevision = new AtomicLong(0);
    /** Momento de la revision anterior: con el se estima cuando empezo una falla. */
    private final AtomicReference<LocalDateTime> ultimaRevision = new AtomicReference<>();

    public MonitoreoService(DataSource dataSource,
                            MeterRegistry meterRegistry,
                            LiberacionReservasService liberacionReservasService,
                            EventoMonitoreoRepository eventoRepository,
                            Clock clock) {
        this.dataSource = dataSource;
        this.jdbc = new JdbcTemplate(dataSource);
        this.meterRegistry = meterRegistry;
        this.liberacionReservasService = liberacionReservasService;
        this.eventoRepository = eventoRepository;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ metricas

    /** Foto del sistema ahora mismo. No escribe nada: es lo que pinta el panel. */
    public List<Chequeo> chequear() {
        List<Chequeo> checks = new ArrayList<>();
        checks.add(latenciaBd());
        checks.add(usoConexiones());
        checks.add(usoMemoria());
        checks.add(retrasoJob());
        checks.add(erroresServidor());
        checks.add(tiempoEncendido());
        return checks;
    }

    private Chequeo latenciaBd() {
        long inicio = System.nanoTime();
        String detalle;
        double ms;
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            ms = (System.nanoTime() - inicio) / 1_000_000.0;
            detalle = "Ida y vuelta de un SELECT 1 contra Supabase.";
        } catch (Exception e) {
            // Sin base no hay servicio: se reporta por encima del umbral critico, no como lentitud.
            ms = bdLatCrit * 10;
            detalle = "La base de datos no respondio: " + e.getClass().getSimpleName();
        }
        return Chequeo.de("bd_latencia", "Latencia de la base de datos",
                "Cuanto tarda la base en responder la consulta mas simple.",
                ms, "ms", bdLatAdv, bdLatCrit, detalle,
                "Revisar el estado de Supabase y la red; si persiste, avisar que el sistema ira lento.");
    }

    private Chequeo usoConexiones() {
        double pct = 0;
        String detalle = "No se pudo leer el pool de conexiones.";
        try {
            HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
            int activas = hikari.getHikariPoolMXBean().getActiveConnections();
            int esperando = hikari.getHikariPoolMXBean().getThreadsAwaitingConnection();
            int maximo = hikari.getMaximumPoolSize();
            pct = maximo == 0 ? 0 : (activas * 100.0) / maximo;
            detalle = activas + " de " + maximo + " conexiones en uso"
                    + (esperando > 0 ? ", " + esperando + " peticiones esperando" : "") + ".";
        } catch (Exception e) {
            log.debug("No se pudo leer el pool de Hikari: {}", e.toString());
        }
        return Chequeo.de("bd_conexiones", "Pool de conexiones",
                "Porcentaje del pool de Hikari en uso. Con el pool lleno las peticiones se encolan.",
                pct, "%", conexAdv, conexCrit, detalle,
                "Buscar consultas lentas que retienen conexiones; subir el tamano del pool solo si Supabase lo permite.");
    }

    private Chequeo usoMemoria() {
        Runtime rt = Runtime.getRuntime();
        long max = rt.maxMemory();
        long usada = rt.totalMemory() - rt.freeMemory();
        double pct = max == 0 ? 0 : (usada * 100.0) / max;
        return Chequeo.de("memoria", "Memoria del proceso",
                "Memoria usada por la aplicacion sobre el maximo que puede pedir.",
                pct, "%", memAdv, memCrit,
                mb(usada) + " MB usados de " + mb(max) + " MB.",
                "Revisar consultas que traen demasiadas filas; si se repite, subir el plan de Render.");
    }

    private Chequeo retrasoJob() {
        var ultima = liberacionReservasService.ultimaCorrida();
        double minutos;
        String detalle;
        if (ultima == null || ultima.toEpochMilli() <= 0) {
            // Aun no corrio desde el arranque: se mide desde que encendio, no desde 1970.
            minutos = ManagementFactory.getRuntimeMXBean().getUptime() / 60000.0;
            detalle = "Aun no ha corrido desde que arranco el servidor.";
        } else {
            minutos = Duration.between(ultima, clock.instant()).toMinutes();
            detalle = "Ultima ejecucion hace " + (long) minutos + " min (programada cada 15 min).";
        }
        return Chequeo.de("job_liberacion", "Liberacion de reservas",
                "Minutos desde la ultima corrida del proceso que libera reservas no usadas.",
                minutos, "min", jobAdv, jobCrit, detalle,
                "Revisar el log del planificador; si esta detenido, reiniciar el backend y liberar a mano las reservas vencidas.");
    }

    private Chequeo erroresServidor() {
        long acumulado = contarErrores5xx();
        long nuevos = Math.max(0, acumulado - erroresEnUltimaRevision.get());
        return Chequeo.de("errores_5xx", "Errores del servidor",
                "Respuestas 5xx detectadas desde la revision anterior.",
                nuevos, "errores", errAdv, errCrit,
                "Total acumulado desde el arranque: " + acumulado + ".",
                "Abrir el log, identificar el endpoint que falla y registrar el incidente en la mesa de ayuda.");
    }

    private long contarErrores5xx() {
        long acumulado = 0;
        try {
            for (Timer t : meterRegistry.find("http.server.requests").tag("outcome", "SERVER_ERROR").timers()) {
                acumulado += t.count();
            }
        } catch (Exception e) {
            log.debug("No se pudieron leer las metricas HTTP: {}", e.toString());
        }
        return acumulado;
    }

    private Chequeo tiempoEncendido() {
        double horas = ManagementFactory.getRuntimeMXBean().getUptime() / 3_600_000.0;
        return Chequeo.informativa("uptime", "Tiempo encendido",
                "Horas que lleva el proceso en marcha sin reiniciarse.",
                horas, "h", "Un reinicio inesperado deja este valor cerca de cero.");
    }

    private static long mb(long bytes) {
        return bytes / (1024 * 1024);
    }

    // ------------------------------------------------------------------ eventos

    /**
     * Revisa las metricas y mantiene los eventos al dia: abre uno cuando una metrica cruza su
     * umbral y lo cierra cuando vuelve a la normalidad. Es la pieza que convierte "una metrica
     * alta" en un hecho con fecha de inicio y de fin, que es lo que luego se puede medir.
     */
    @Scheduled(cron = "${app.monitoreo.revision-cron}")
    @Transactional
    public void revisar() {
        LocalDateTime ahora = LocalDateTime.now(clock);
        LocalDateTime previa = ultimaRevision.get();
        try {
            for (Chequeo c : chequear()) {
                Optional<EventoMonitoreo> abierto =
                        eventoRepository.findFirstByMetricaAndResueltoEnIsNullOrderByDetectadoEnDesc(c.clave());

                if (c.esNormal()) {
                    abierto.ifPresent(e -> {
                        e.setResueltoEn(ahora);
                        eventoRepository.save(e);
                        log.info("Monitoreo: {} se recupero tras {} min", e.getMetrica(), e.minutosRecuperacion());
                    });
                } else if (abierto.isEmpty()) {
                    eventoRepository.save(nuevoEvento(c, previa != null ? previa : ahora, ahora));
                    log.warn("Monitoreo: {} en {} ({} {} >= umbral {})",
                            c.clave(), c.estado(), c.valor(), c.unidad(), c.umbralCruzado());
                } else if (abierto.get().getSeveridad() == SeveridadEvento.ADVERTENCIA
                        && c.severidad() == SeveridadEvento.CRITICO) {
                    // Empeoro: se cierra la advertencia y se abre el critico, para no perder el salto.
                    EventoMonitoreo e = abierto.get();
                    e.setResueltoEn(ahora);
                    eventoRepository.save(e);
                    eventoRepository.save(nuevoEvento(c, ahora, ahora));
                    log.warn("Monitoreo: {} paso de ADVERTENCIA a CRITICO", c.clave());
                }
            }
            // El contador de 5xx avanza solo despues de evaluar, para no perder errores por el camino.
            erroresEnUltimaRevision.set(contarErrores5xx());
        } catch (Exception e) {
            log.error("Monitoreo: fallo la revision programada", e);
        } finally {
            ultimaRevision.set(ahora);
        }
    }

    public List<EventoMonitoreo> eventosAbiertos() {
        return eventoRepository.findByResueltoEnIsNullOrderByDetectadoEnDesc();
    }

    public List<EventoMonitoreo> historialEventos() {
        return eventoRepository.findTop100ByOrderByDetectadoEnDesc();
    }

    private EventoMonitoreo nuevoEvento(Chequeo c, LocalDateTime inicioEstimado, LocalDateTime ahora) {
        EventoMonitoreo e = new EventoMonitoreo();
        e.setMetrica(c.clave());
        e.setSeveridad(c.severidad());
        e.setValor(BigDecimal.valueOf(Math.min(c.valor(), 9_999_999_999.99)));
        e.setUmbral(BigDecimal.valueOf(c.umbralCruzado()));
        e.setMensaje(recortar(c.nombre() + ": " + c.valor() + " " + c.unidad() + ". " + c.detalle()));
        e.setInicioEstimado(inicioEstimado);
        e.setDetectadoEn(ahora);
        return e;
    }

    /** La columna mensaje admite 300 caracteres: un detalle largo no debe tumbar la revision. */
    private static String recortar(String texto) {
        return texto.length() <= 300 ? texto : texto.substring(0, 297) + "...";
    }

    // ------------------------------------------------------------------ indicadores

    /**
     * Disponibilidad, MTTD y MTTR medidos sobre los eventos registrados en la ventana.
     * Solo los eventos CRITICOS descuentan disponibilidad: una advertencia no es una caida.
     */
    public Map<String, Object> indicadores() {
        LocalDateTime ahora = LocalDateTime.now(clock);
        LocalDateTime desde = ahora.minusDays(ventanaDias);
        List<EventoMonitoreo> eventos = eventoRepository.desde(desde);

        long minutosVentana = Duration.between(desde, ahora).toMinutes();
        long minutosCaido = minutosDeIndisponibilidad(eventos, desde, ahora);
        double disponibilidad = minutosVentana == 0 ? 100.0
                : ((minutosVentana - minutosCaido) * 100.0) / minutosVentana;

        var deteccion = eventos.stream().mapToLong(EventoMonitoreo::minutosDeteccion).average();
        var recuperacion = eventos.stream()
                .filter(e -> e.getResueltoEn() != null)
                .mapToLong(EventoMonitoreo::minutosRecuperacion)
                .average();

        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ventanaDias", ventanaDias);
        m.put("disponibilidadPorcentaje", Math.round(disponibilidad * 1000.0) / 1000.0);
        m.put("minutosIndisponible", minutosCaido);
        m.put("totalEventos", eventos.size());
        m.put("eventosCriticos", eventos.stream().filter(e -> e.getSeveridad() == SeveridadEvento.CRITICO).count());
        m.put("eventosAbiertos", eventos.stream().filter(e -> e.getResueltoEn() == null).count());
        m.put("mttdMinutos", deteccion.isPresent() ? Math.round(deteccion.getAsDouble() * 10.0) / 10.0 : null);
        m.put("mttrMinutos", recuperacion.isPresent() ? Math.round(recuperacion.getAsDouble() * 10.0) / 10.0 : null);
        return m;
    }

    /**
     * Minutos con al menos un evento critico abierto. Los tramos se fusionan: dos fallas a la vez
     * son un solo rato caido, contarlas por separado inventaria indisponibilidad que no existio.
     */
    private long minutosDeIndisponibilidad(List<EventoMonitoreo> eventos, LocalDateTime desde, LocalDateTime hasta) {
        List<LocalDateTime[]> tramos = eventos.stream()
                .filter(e -> e.getSeveridad() == SeveridadEvento.CRITICO)
                .map(e -> new LocalDateTime[]{
                        e.getDetectadoEn().isBefore(desde) ? desde : e.getDetectadoEn(),
                        e.getResueltoEn() == null ? hasta : e.getResueltoEn()})
                .filter(t -> t[1].isAfter(t[0]))
                .sorted(Comparator.comparing(t -> t[0]))
                .toList();

        long total = 0;
        LocalDateTime inicioActual = null;
        LocalDateTime finActual = null;
        for (LocalDateTime[] t : tramos) {
            if (inicioActual == null) {
                inicioActual = t[0];
                finActual = t[1];
            } else if (!t[0].isAfter(finActual)) {
                if (t[1].isAfter(finActual)) finActual = t[1];
            } else {
                total += Duration.between(inicioActual, finActual).toMinutes();
                inicioActual = t[0];
                finActual = t[1];
            }
        }
        if (inicioActual != null) {
            total += Duration.between(inicioActual, finActual).toMinutes();
        }
        return total;
    }
}

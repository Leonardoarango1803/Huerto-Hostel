package pe.edu.utp.huertohostel.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pe.edu.utp.huertohostel.entity.EstadoOperativoHab;
import pe.edu.utp.huertohostel.entity.EstadoReserva;
import pe.edu.utp.huertohostel.entity.Habitacion;
import pe.edu.utp.huertohostel.entity.Reserva;
import pe.edu.utp.huertohostel.repository.EstadiaRepository;
import pe.edu.utp.huertohostel.repository.HabitacionRepository;
import pe.edu.utp.huertohostel.repository.ReservaRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Libera las reservas que no se usaron para que la habitacion no quede RESERVADA para siempre.
 *
 * <ul>
 *   <li>{@code PENDIENTE_ADELANTO}: no confirmo (no pago el adelanto). Se libera al llegar su dia de
 *       check-in; si se hizo el mismo dia de la llegada, se le da hasta el cierre de ese dia.</li>
 *   <li>{@code CONFIRMADA} sin estadia: el cliente pago pero no llego. Se libera al terminar su dia de
 *       check-in.</li>
 *   <li>{@code EN_CURSO}, {@code COMPLETADA} y {@code CANCELADA}: nunca se tocan.</li>
 * </ul>
 *
 * Queda {@code CANCELADA} con una nota automatica. No mueve dinero ni exige caja: un adelanto ya
 * cobrado queda registrado como pago y su devolucion o retencion es manual.
 *
 * <p>"Hoy" se calcula en la zona del hotel (America/Lima), no en la del servidor: Render corre en UTC
 * y a partir de las 19:00 de Lima el dia ya seria el siguiente.
 */
@Service
public class LiberacionReservasService {

    public static final String ZONA = "America/Lima";

    private static final Logger log = LoggerFactory.getLogger(LiberacionReservasService.class);
    private static final Duration MINIMO_ENTRE_CORRIDAS = Duration.ofMinutes(1);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final List<EstadoReserva> ACTIVAS =
            List.of(EstadoReserva.PENDIENTE_ADELANTO, EstadoReserva.CONFIRMADA);

    private final ReservaRepository reservaRepository;
    private final HabitacionRepository habitacionRepository;
    private final EstadiaRepository estadiaRepository;
    private final Clock clock;
    private final BloqueoPorIncidencia bloqueoPorIncidencia;
    private final TransactionTemplate transaccion;
    /** Cerrojo del camino de lectura: evita que dos peticiones corran a la vez. No es el sello. */
    private final AtomicReference<Instant> ultimoIntento = new AtomicReference<>(Instant.EPOCH);
    /** Sello de la ultima corrida que TERMINO BIEN. Es lo unico que mira el monitoreo. */
    private final AtomicReference<Instant> ultimaCorrida = new AtomicReference<>(Instant.EPOCH);

    /**
     * Instante de la ultima corrida que termino bien (Instant.EPOCH si aun no corrio ninguna).
     * Lo consulta el monitoreo: si este proceso se detiene o falla una y otra vez, las
     * habitaciones quedan reservadas y nadie se entera.
     *
     * <p>Se separa del cerrojo a proposito. Cuando los dos eran el mismo campo, el camino de
     * lectura lo adelantaba al tomar su turno, antes de saber si la corrida iba a salir bien: una
     * liberacion que fallara siempre quedaba registrada como reciente y la alarma nunca se
     * encendia mientras alguien siguiera listando reservas.
     */
    public Instant ultimaCorrida() {
        return ultimaCorrida.get();
    }

    public LiberacionReservasService(ReservaRepository reservaRepository,
                                     HabitacionRepository habitacionRepository,
                                     EstadiaRepository estadiaRepository,
                                     PlatformTransactionManager transactionManager,
                                     Clock clock,
                                     BloqueoPorIncidencia bloqueoPorIncidencia) {
        this.bloqueoPorIncidencia = bloqueoPorIncidencia;
        this.reservaRepository = reservaRepository;
        this.habitacionRepository = habitacionRepository;
        this.estadiaRepository = estadiaRepository;
        this.clock = clock;
        // Transaccion propia: quien la llama puede estar en una lectura de solo lectura.
        this.transaccion = new TransactionTemplate(transactionManager);
        this.transaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Corrida programada (cada 15 minutos por defecto, en hora de Lima). */
    @Scheduled(cron = "${app.reservas.liberacion-cron:0 */15 * * * *}", zone = ZONA)
    public void liberarProgramado() {
        ejecutarSinRomper();
    }

    /**
     * Para engancharla al listar reservas y habitaciones. Una vez por minuto como maximo.
     * Respaldo de la corrida programada: un servicio gratuito de Render puede estar dormido
     * justo cuando tocaba ejecutarla.
     */
    public void liberarSiHaceFalta() {
        Instant ahora = clock.instant();
        Instant previa = ultimoIntento.get();
        if (Duration.between(previa, ahora).compareTo(MINIMO_ENTRE_CORRIDAS) < 0) {
            return;
        }
        if (!ultimoIntento.compareAndSet(previa, ahora)) {
            return; // otra peticion ya la esta corriendo
        }
        ejecutarSinRomper();
    }

    /**
     * Una falla aqui nunca debe tumbar una lectura de reservas o habitaciones.
     *
     * <p>El sello se marca al terminar bien, y es el unico sitio donde se marca: antes solo lo
     * hacia {@link #liberarSiHaceFalta()} al tomar su turno, de modo que la corrida programada
     * trabajaba sin dejar rastro y el monitoreo la daba por detenida para siempre. Se marca
     * <b>solo si la corrida termino bien</b>: si falla una y otra vez, el proceso no esta
     * cumpliendo su trabajo y la alarma debe seguir encendida.
     */
    private void ejecutarSinRomper() {
        try {
            int liberadas = liberarVencidas();
            ultimaCorrida.set(clock.instant());
            if (liberadas > 0) {
                log.info("Reservas liberadas automaticamente: {}", liberadas);
            }
        } catch (RuntimeException e) {
            log.warn("No se pudieron liberar las reservas vencidas: {}", e.getMessage());
        }
    }

    /** Devuelve cuantas reservas se liberaron. */
    public int liberarVencidas() {
        Integer liberadas = transaccion.execute(status -> aplicar(LocalDate.now(clock)));
        return liberadas == null ? 0 : liberadas;
    }

    int aplicar(LocalDate hoy) {
        int liberadas = 0;
        List<Reserva> activas = reservaRepository.findByEstadoReservaIn(ACTIVAS);
        for (Reserva reserva : activas) {
            if (!debeLiberarse(reserva, hoy)) {
                continue;
            }
            // Si ya ingreso (tiene estadia) no es una reserva sin usar, aunque el estado quedara atrasado.
            if (estadiaRepository.findByReservaIdReserva(reserva.getIdReserva()).isPresent()) {
                continue;
            }
            liberar(reserva, hoy);
            liberadas++;
        }
        sincronizarReservadas(activas, hoy);
        return liberadas;
    }

    /**
     * RESERVADO significa "hoy llega alguien" (llegada hoy o antes y todavia sin ingresar):
     * <ul>
     *   <li>una habitacion DISPONIBLE con una reserva activa que llega hoy pasa a RESERVADO;</li>
     *   <li>una habitacion RESERVADO sin ninguna reserva activa que llegue hoy vuelve a DISPONIBLE (o a
     *   MANTENIMIENTO si una incidencia la bloquea). Corrige las que se marcaron al reservar con meses de
     *   anticipacion, como hacia el sistema antes.</li>
     * </ul>
     * Nunca toca una habitacion ocupada, en limpieza o en mantenimiento. Reutiliza la lista ya leida.
     */
    void sincronizarReservadas(List<Reserva> activas, LocalDate hoy) {
        java.util.Set<Integer> llegaAlguien = new java.util.HashSet<>();
        java.util.Map<Integer, Habitacion> porMarcar = new java.util.HashMap<>();
        for (Reserva r : activas) {
            Habitacion h = r.getHabitacion();
            if (h == null || !ACTIVAS.contains(r.getEstadoReserva()) || !llegaHoyOAntes(r, hoy)) {
                continue; // ya liberada en esta corrida, sin habitacion o para otro dia
            }
            llegaAlguien.add(h.getIdHabitacion());
            if (h.getEstadoOperativo() == EstadoOperativoHab.DISPONIBLE) {
                porMarcar.put(h.getIdHabitacion(), h);
            }
        }
        for (Reserva r : activas) {
            Habitacion h = r.getHabitacion();
            if (h == null || !porMarcar.containsKey(h.getIdHabitacion()) || !ACTIVAS.contains(r.getEstadoReserva())
                    || !llegaHoyOAntes(r, hoy)) {
                continue;
            }
            // Una reserva con estado atrasado que en realidad ya ingreso no debe bloquear la habitacion.
            if (estadiaRepository.findByReservaIdReserva(r.getIdReserva()).isPresent()) {
                continue;
            }
            Habitacion marcar = porMarcar.remove(h.getIdHabitacion());
            marcar.setEstadoOperativo(EstadoOperativoHab.RESERVADO);
            habitacionRepository.save(marcar);
        }
        for (Habitacion h : habitacionRepository.findByEstadoOperativo(EstadoOperativoHab.RESERVADO)) {
            if (!llegaAlguien.contains(h.getIdHabitacion())) {
                h.setEstadoOperativo(bloqueoPorIncidencia.estadoAlLiberar(h, EstadoOperativoHab.DISPONIBLE));
                habitacionRepository.save(h);
            }
        }
    }

    /** La reserva ocupa la habitacion hoy: su llegada es hoy o ya paso (y sigue activa). */
    static boolean llegaHoyOAntes(Reserva reserva, LocalDate hoy) {
        return reserva.getFechaCheckinPrevisto() != null && !reserva.getFechaCheckinPrevisto().isAfter(hoy);
    }

    /** La regla, sin tocar base de datos. {@code hoy} es la fecha en la zona del hotel. */
    static boolean debeLiberarse(Reserva reserva, LocalDate hoy) {
        LocalDate checkin = reserva.getFechaCheckinPrevisto();
        if (checkin == null || reserva.getEstadoReserva() == null) {
            return false;
        }
        switch (reserva.getEstadoReserva()) {
            case PENDIENTE_ADELANTO:
                if (hoy.isAfter(checkin)) {
                    return true;
                }
                // Dia de la llegada: solo si no se registro ese mismo dia (una reserva recien creada
                // para hoy conserva su dia completo).
                return hoy.isEqual(checkin) && registradaAntesDe(reserva, checkin);
            case CONFIRMADA:
                return hoy.isAfter(checkin);
            default:
                return false;
        }
    }

    private static boolean registradaAntesDe(Reserva reserva, LocalDate dia) {
        return reserva.getFechaRegistro() != null && reserva.getFechaRegistro().toLocalDate().isBefore(dia);
    }

    private void liberar(Reserva reserva, LocalDate hoy) {
        boolean teniaAdelanto = reserva.getEstadoReserva() == EstadoReserva.CONFIRMADA;
        String nota = "Liberada automaticamente el " + hoy.format(FECHA) + ": no se registro check-in"
                + (teniaAdelanto ? " (tenia adelanto pagado; revisar su devolucion o retencion)" : "");
        String previa = reserva.getObservaciones();
        reserva.setObservaciones(previa == null || previa.isBlank() ? nota : previa + " | " + nota);
        reserva.setEstadoReserva(EstadoReserva.CANCELADA);
        reservaRepository.save(reserva);

        if (reserva.getHabitacion() != null) {
            liberarHabitacionSiNoQuedanReservas(reserva.getHabitacion());
        }
    }

    /**
     * RESERVADO -> DISPONIBLE solo si la habitacion estaba reservada y no queda otra reserva activa que
     * llegue hoy (las de otros dias no la bloquean). Nunca toca una habitacion OCUPADA, en limpieza o en
     * mantenimiento.
     */
    public void liberarHabitacionSiNoQuedanReservas(Habitacion habitacion) {
        if (habitacion.getEstadoOperativo() != EstadoOperativoHab.RESERVADO) {
            return;
        }
        LocalDate hoy = LocalDate.now(clock);
        boolean quedanActivas = reservaRepository
                .findByHabitacionIdHabitacionAndEstadoReservaIn(habitacion.getIdHabitacion(), ACTIVAS)
                .stream().anyMatch(r -> llegaHoyOAntes(r, hoy));
        if (!quedanActivas) {
            habitacion.setEstadoOperativo(bloqueoPorIncidencia.estadoAlLiberar(habitacion, EstadoOperativoHab.DISPONIBLE));
            habitacionRepository.save(habitacion);
        }
    }
}

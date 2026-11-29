package pe.edu.utp.huertohostel.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.utp.huertohostel.entity.EventoMonitoreo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EventoMonitoreoRepository extends JpaRepository<EventoMonitoreo, Integer> {

    /** Evento aun abierto de una metrica (solo puede haber uno a la vez). */
    Optional<EventoMonitoreo> findFirstByMetricaAndResueltoEnIsNullOrderByDetectadoEnDesc(String metrica);

    List<EventoMonitoreo> findByResueltoEnIsNullOrderByDetectadoEnDesc();

    List<EventoMonitoreo> findTop100ByOrderByDetectadoEnDesc();

    @Query("SELECT e FROM EventoMonitoreo e WHERE e.detectadoEn >= :desde ORDER BY e.detectadoEn DESC")
    List<EventoMonitoreo> desde(@Param("desde") LocalDateTime desde);
}

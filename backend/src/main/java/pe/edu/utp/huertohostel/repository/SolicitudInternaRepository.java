package pe.edu.utp.huertohostel.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.utp.huertohostel.entity.EstadoSolicitudInterna;
import pe.edu.utp.huertohostel.entity.SolicitudInterna;

import java.util.List;

public interface SolicitudInternaRepository extends JpaRepository<SolicitudInterna, Integer> {

    List<SolicitudInterna> findByOrderByFechaSolicitudDesc();

    List<SolicitudInterna> findByEstadoOrderByFechaSolicitudDesc(EstadoSolicitudInterna estado);

    List<SolicitudInterna> findByEmpleadoSolicitaIdEmpleadoOrderByFechaSolicitudDesc(Integer idEmpleado);

    List<SolicitudInterna> findByEmpleadoSolicitaIdEmpleadoAndEstadoOrderByFechaSolicitudDesc(
            Integer idEmpleado, EstadoSolicitudInterna estado);

    long countByEstado(EstadoSolicitudInterna estado);

    /**
     * Minutos medios entre pedir y decidir, sobre lo que ya se decidio. Es el tiempo de respuesta
     * de la mesa: el indicador que no se podia medir cuando la peticion era verbal.
     *
     * <p>Consulta nativa a proposito: restar dos timestamps da un INTERVAL, y sacarle los segundos
     * necesita {@code EXTRACT(EPOCH FROM ...)}, que no existe en HQL. Intentar colarlo con
     * {@code FUNCTION('EXTRACT', EPOCH FROM ...)} no compila, porque HQL no sabe analizar el
     * {@code FROM} de dentro del EXTRACT.
     */
    @Query(value = """
            SELECT AVG(EXTRACT(EPOCH FROM (fecha_resolucion - fecha_solicitud)) / 60.0)
            FROM solicitud_interna WHERE fecha_resolucion IS NOT NULL
            """, nativeQuery = true)
    Double minutosMediosDeRespuesta();

    @Query("SELECT COUNT(s) FROM SolicitudInterna s WHERE s.empleadoSolicita.idEmpleado = :idEmpleado AND s.estado = :estado")
    long contarDeEmpleadoEnEstado(@Param("idEmpleado") Integer idEmpleado,
                                  @Param("estado") EstadoSolicitudInterna estado);
}

package pe.edu.utp.huertohostel.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.utp.huertohostel.entity.EstadoSolicitud;
import pe.edu.utp.huertohostel.entity.SolicitudServicio;

import java.util.List;

public interface SolicitudServicioRepository extends JpaRepository<SolicitudServicio, Integer> {

    List<SolicitudServicio> findByEstadiaIdEstadiaOrderByFechaSolicitudDesc(Integer idEstadia);

    List<SolicitudServicio> findByEstadoOrderByFechaSolicitudAsc(EstadoSolicitud estado);

    /** Solicitudes de la estadia aun sin atender (y, aparte, las cobrables: su monto todavia no esta en el folio). */
    long countByEstadiaIdEstadiaAndEstadoIn(Integer idEstadia, java.util.Collection<EstadoSolicitud> estados);

    long countByEstadiaIdEstadiaAndEstadoInAndEsCobrableTrue(Integer idEstadia, java.util.Collection<EstadoSolicitud> estados);

    List<SolicitudServicio> findByEstadoInOrderByFechaSolicitudAsc(List<EstadoSolicitud> estados);

    /**
     * Solicitudes cobrables de la estadia cuyo monto todavia NO esta en el folio, en cualquier
     * estado salvo CANCELADA. Es lo que hay que avisar antes del check-out: contar solo las «sin
     * atender» dejaba escapar el caso peligroso, el de la que se atendio y nunca se cobro.
     */
    @Query("""
            SELECT COUNT(s) FROM SolicitudServicio s
            WHERE s.estadia.idEstadia = :idEstadia
              AND s.esCobrable = true
              AND s.estado <> pe.edu.utp.huertohostel.entity.EstadoSolicitud.CANCELADA
              AND NOT EXISTS (SELECT 1 FROM ConsumoEstadia c WHERE c.solicitud = s)
            """)
    long contarCobrablesSinCargar(@Param("idEstadia") Integer idEstadia);
}

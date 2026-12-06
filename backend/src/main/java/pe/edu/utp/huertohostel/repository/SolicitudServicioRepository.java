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
    default long contarCobrablesSinCargar(Integer idEstadia) {
        return contarCobrablesSinCargarSalvo(idEstadia, EstadoSolicitud.CANCELADA);
    }

    /**
     * El estado excluido va como PARAMETRO y no escrito en el HQL, a proposito. Un literal de enum
     * dentro de la consulta ({@code s.estado <> ...EstadoSolicitud.CANCELADA}) lo traduce Hibernate
     * a {@code 'CANCELADA'::EstadoSolicitud}, un cast al tipo con el nombre de la clase Java, que en
     * Postgres no existe (el tipo se llama {@code estado_solicitud_enum}): la consulta arranca bien,
     * se valida bien, y revienta con un 500 en cuanto alguien la ejecuta. Como parametro, Hibernate
     * lo enlaza con el tipo nombrado de la columna, igual que el resto de consultas de esta clase.
     */
    @Query("""
            SELECT COUNT(s) FROM SolicitudServicio s
            WHERE s.estadia.idEstadia = :idEstadia
              AND s.esCobrable = true
              AND s.estado <> :excluida
              AND NOT EXISTS (SELECT 1 FROM ConsumoEstadia c WHERE c.solicitud = s)
            """)
    long contarCobrablesSinCargarSalvo(@Param("idEstadia") Integer idEstadia,
                                       @Param("excluida") EstadoSolicitud excluida);
}

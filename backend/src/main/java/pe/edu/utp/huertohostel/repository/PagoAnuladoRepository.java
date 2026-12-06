package pe.edu.utp.huertohostel.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.utp.huertohostel.entity.PagoAnulado;

import java.util.List;

public interface PagoAnuladoRepository extends JpaRepository<PagoAnulado, Integer> {

    /**
     * Pagos anulados de una reserva: los que colgaban de ella y los que colgaban de su estadia,
     * igual que {@code PagoRepository.findDeReservaOSuEstadia} para que las dos listas cuadren.
     */
    @Query("""
            SELECT a FROM PagoAnulado a LEFT JOIN a.estadia e
            WHERE (a.reserva IS NOT NULL AND a.reserva.idReserva = :idReserva)
               OR (e IS NOT NULL AND e.reserva.idReserva = :idReserva)
            ORDER BY a.fechaAnulacion DESC
            """)
    List<PagoAnulado> findDeReservaOSuEstadia(@Param("idReserva") Integer idReserva);

    List<PagoAnulado> findByEstadiaIdEstadiaOrderByFechaAnulacionDesc(Integer idEstadia);
}

package pe.edu.utp.huertohostel.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pe.edu.utp.huertohostel.entity.TokenRecuperacion;

import java.time.LocalDateTime;
import java.util.Optional;

public interface TokenRecuperacionRepository extends JpaRepository<TokenRecuperacion, Integer> {

    Optional<TokenRecuperacion> findByTokenHash(String tokenHash);

    /** Anula los enlaces aun sin usar de un usuario (al pedir uno nuevo o al cambiar la clave). */
    @Modifying
    @Query("UPDATE TokenRecuperacion t SET t.usadoEn = :ahora WHERE t.usuario.idUsuario = :idUsuario AND t.usadoEn IS NULL")
    int anularVigentes(@Param("idUsuario") Integer idUsuario, @Param("ahora") LocalDateTime ahora);
}

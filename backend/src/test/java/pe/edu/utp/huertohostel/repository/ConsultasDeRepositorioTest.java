package pe.edu.utp.huertohostel.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import pe.edu.utp.huertohostel.entity.EstadoSolicitud;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Vigila una trampa que ningun otro test puede ver.
 *
 * <p>Los tests de servicio simulan el repositorio, asi que no ejecutan ninguna consulta. Y la
 * validacion de arranque de Hibernate solo comprueba que el HQL COMPILA, no que el SQL que genera
 * FUNCIONE contra Postgres. Un literal de enum escrito dentro de un {@code @Query} pasa las dos
 * barreras: arranca, valida, y revienta con un 500 al ejecutarse.
 *
 * <p>Pasó el 06/12/2026 (INC-010): {@code s.estado <> ...EstadoSolicitud.CANCELADA} se tradujo a
 * {@code 'CANCELADA'::EstadoSolicitud}, un cast al nombre de la clase Java, y el tipo de Postgres
 * se llama {@code estado_solicitud_enum}. Dejo el folio del portal caido. La salida es siempre la
 * misma: el enum entra como parametro, no como literal.
 */
class ConsultasDeRepositorioTest {

    /** {@code Clase.CONSTANTE} en una consulta JPQL: un literal de enum (o algo igual de sospechoso). */
    private static final Pattern LITERAL_DE_ENUM = Pattern.compile("\\b[A-Z][A-Za-z]*\\.[A-Z][A-Z_]{2,}\\b");

    @Test
    void ningunaConsultaEscribeUnLiteralDeEnumDentroDelHql() throws Exception {
        List<String> culpables = new ArrayList<>();
        int revisadas = 0;

        for (Class<?> repositorio : repositorios()) {
            for (Method metodo : repositorio.getDeclaredMethods()) {
                Query q = metodo.getAnnotation(Query.class);
                // El SQL nativo no pasa por Hibernate: ahi el literal lo resuelve Postgres y funciona.
                if (q == null || q.nativeQuery()) continue;
                revisadas++;
                if (LITERAL_DE_ENUM.matcher(q.value()).find()) {
                    culpables.add(repositorio.getSimpleName() + "." + metodo.getName());
                }
            }
        }

        assertTrue(revisadas > 0, "No encontre ningun @Query: la prueba no estaria vigilando nada.");
        assertTrue(culpables.isEmpty(),
                "Literal de enum dentro de un @Query (Hibernate lo casteara a un tipo que no existe en Postgres). "
                        + "Pasalo como @Param: " + culpables);
    }

    @Test
    void elDetectorSiReconoceElLiteralQueRompioElPortal() {
        String consultaRota = "AND s.estado <> pe.edu.utp.huertohostel.entity.EstadoSolicitud.CANCELADA";
        assertTrue(LITERAL_DE_ENUM.matcher(consultaRota).find(),
                "Si esto falla, el detector no vería el fallo real y la prueba de arriba no vale nada.");
    }

    @Test
    void contarSinCargarExcluyeLasCanceladas() {
        // Sin base de datos no se puede ejecutar la consulta, pero si fijar lo que le pide el metodo
        // por defecto: que lo cancelado no cuente como "cobrable sin cargar".
        SolicitudServicioRepository repo = mock(SolicitudServicioRepository.class, CALLS_REAL_METHODS);

        assertEquals(0L, repo.contarCobrablesSinCargar(59));

        verify(repo).contarCobrablesSinCargarSalvo(59, EstadoSolicitud.CANCELADA);
    }

    private static List<Class<?>> repositorios() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider escaner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition definicion) {
                return definicion.getMetadata().isInterface();
            }
        };
        escaner.addIncludeFilter(new AssignableTypeFilter(Repository.class));

        List<Class<?>> clases = new ArrayList<>();
        for (BeanDefinition d : escaner.findCandidateComponents("pe.edu.utp.huertohostel.repository")) {
            clases.add(Class.forName(d.getBeanClassName()));
        }
        return clases;
    }
}

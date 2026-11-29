import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/**
 * Prueba de restauracion del respaldo SIN tocar produccion.
 *
 * Ejecuta el archivo completo (vaciado, inserciones y secuencias) dentro de UNA transaccion y
 * despues hace ROLLBACK. En PostgreSQL hasta TRUNCATE es transaccional, de modo que al deshacer
 * la transaccion la base queda exactamente como estaba. Si el proceso muriera a mitad, el motor
 * deshace igual al cerrarse la conexion.
 *
 * Lo que demuestra: que el esquema acepta cada INSERT, que no se viola ninguna clave foranea ni
 * restriccion unica, y que el orden de carga es correcto. Lo que NO demuestra: que funcione sobre
 * una base recien creada (eso exige un segundo proyecto; queda como prueba pendiente).
 */
public class ProbarRespaldo {

    public static void main(String[] args) throws Exception {
        Path archivo = Paths.get(args[0]);
        List<String> sentencias = new ArrayList<>();
        for (String linea : Files.readAllLines(archivo, StandardCharsets.UTF_8)) {
            String s = linea.trim();
            // BEGIN y COMMIT se descartan a proposito: la transaccion la controla este programa,
            // y ejecutar el COMMIT del archivo haria permanente el cambio.
            if (s.isEmpty() || s.startsWith("--") || s.equalsIgnoreCase("BEGIN;") || s.equalsIgnoreCase("COMMIT;")) {
                continue;
            }
            sentencias.add(s);
        }
        System.out.println("Sentencias a ejecutar: " + sentencias.size());

        try (Connection cn = DriverManager.getConnection(System.getenv("DATABASE_URL"),
                System.getenv("DATABASE_USERNAME"), System.getenv("DATABASE_PASSWORD"))) {

            long antes = contar(cn);
            String muestra = primerHuesped(cn);
            System.out.println("Filas en produccion ANTES      : " + antes);

            cn.setAutoCommit(false);
            try (Statement st = cn.createStatement()) {
                int insertados = 0, otros = 0;
                boolean truncadoComprobado = false;

                for (String s : sentencias) {
                    st.execute(s);
                    if (s.startsWith("INSERT")) {
                        insertados++;
                    } else {
                        otros++;
                        if (s.startsWith("TRUNCATE")) {
                            long tras = contar(cn);
                            System.out.println("Filas tras el TRUNCATE (en la tx): " + tras
                                    + (tras == 0 ? "  <- el vaciado se ejecuto" : "  <- INESPERADO"));
                            truncadoComprobado = tras == 0;
                        }
                    }
                }
                long dentro = contar(cn);
                System.out.println("Filas tras restaurar (en la tx) : " + dentro);
                System.out.println("INSERT ejecutados               : " + insertados);
                System.out.println("Otras sentencias (truncate/setval): " + otros);

                cn.rollback();
                System.out.println("\nROLLBACK hecho: produccion intacta.");

                cn.setAutoCommit(true);
                long despues = contar(cn);
                String muestraDespues = primerHuesped(cn);
                System.out.println("Filas en produccion DESPUES     : " + despues);

                boolean ok = truncadoComprobado && dentro == antes && despues == antes
                        && Objects.equals(muestra, muestraDespues);
                System.out.println("\n" + (ok
                        ? "RESULTADO: el respaldo restaura correctamente y produccion quedo igual."
                        : "RESULTADO: revisar, algo no cuadra."));
            } catch (SQLException e) {
                cn.rollback();
                System.out.println("\nFALLO al restaurar -> ROLLBACK. Produccion intacta.");
                System.out.println("Motivo: " + e.getMessage());
                throw e;
            }
        }
    }

    static long contar(Connection cn) throws SQLException {
        // Se recorre tabla por tabla: pg_stat_user_tables no refleja los cambios de la transaccion.
        long total = 0;
        List<String> tablas = new ArrayList<>();
        try (Statement s = cn.createStatement();
             ResultSet r = s.executeQuery("SELECT tablename FROM pg_tables WHERE schemaname='public' "
                 + "AND tablename NOT IN ('flyway_schema_history','schema_migrations','migrations')")) {
            while (r.next()) tablas.add(r.getString(1));
        }
        try (Statement s = cn.createStatement()) {
            for (String t : tablas) {
                try (ResultSet r = s.executeQuery("SELECT count(*) FROM public.\"" + t + "\"")) {
                    r.next(); total += r.getLong(1);
                }
            }
        }
        return total;
    }

    /** Un valor concreto para comprobar que los datos originales siguen ahi tras el rollback. */
    static String primerHuesped(Connection cn) throws SQLException {
        try (Statement s = cn.createStatement();
             ResultSet r = s.executeQuery(
                 "SELECT numero_documento FROM public.cliente ORDER BY id_cliente LIMIT 1")) {
            return r.next() ? r.getString(1) : null;
        }
    }
}

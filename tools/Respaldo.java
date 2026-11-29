import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Respaldo logico de los DATOS del hostel, en sentencias INSERT.
 *
 * Por que INSERT y no el formato de pg_dump: en este equipo no hay pg_dump ni psql, y la CLI de
 * Supabase exige Docker. Un archivo de INSERT se puede ejecutar tal cual desde el editor SQL de
 * Supabase, desde cualquier cliente o desde este mismo driver JDBC, sin instalar nada.
 *
 * El ESQUEMA no se respalda: lo reconstruyen las migraciones Flyway V1-V33. Por eso el archivo
 * empieza vaciando las tablas (las semillas de V3-V7 ya habran insertado filas al arrancar la
 * aplicacion) y termina recolocando las secuencias.
 *
 * Las tablas se ordenan por dependencias de clave foranea para que la carga no falle.
 */
public class Respaldo {

    /** Bitacora de Flyway y tablas internas de Supabase: no son datos del negocio. */
    private static final Set<String> EXCLUIDAS =
            Set.of("flyway_schema_history", "schema_migrations", "migrations");

    public static void main(String[] args) throws Exception {
        String destino = args[0];
        try (Connection cn = DriverManager.getConnection(System.getenv("DATABASE_URL"),
                System.getenv("DATABASE_USERNAME"), System.getenv("DATABASE_PASSWORD"))) {

            List<String> tablas = tablasDelNegocio(cn);
            Map<String, Set<String>> padres = dependencias(cn, tablas);
            List<String> orden = ordenarPorDependencias(tablas, padres);

            int totalFilas = 0;
            StringBuilder sb = new StringBuilder();
            sb.append("-- Respaldo de datos - El Huerto Hostel PMS\n")
              .append("-- Generado: ").append(LocalDateTime.now()).append('\n')
              .append("-- CONTIENE DATOS PERSONALES DE HUESPEDES. No subir a ningun repositorio.\n")
              .append("--\n-- Restauracion: crear el proyecto, arrancar el backend (Flyway crea el\n")
              .append("-- esquema V1-V33) y ejecutar este archivo completo.\n\n")
              .append("BEGIN;\n\n-- Se vacian las tablas para que las semillas de Flyway no choquen con estos datos.\n");

            StringBuilder trunc = new StringBuilder("TRUNCATE ");
            for (int i = orden.size() - 1; i >= 0; i--) {
                trunc.append("public.").append(orden.get(i)).append(i > 0 ? ", " : "");
            }
            sb.append(trunc).append(" RESTART IDENTITY CASCADE;\n\n");

            for (String t : orden) {
                List<String> cols = columnas(cn, t);
                if (cols.isEmpty()) continue;
                List<String> filas = filasComoInsert(cn, t, cols);
                if (filas.isEmpty()) continue;
                sb.append("-- ").append(t).append(" (").append(filas.size()).append(" filas)\n");
                filas.forEach(f -> sb.append(f).append('\n'));
                sb.append('\n');
                totalFilas += filas.size();
            }

            sb.append("-- Se recolocan las secuencias para que los proximos ids no choquen.\n");
            for (String t : orden) {
                String[] seq = secuencia(cn, t);   // [nombre de la secuencia, columna]
                if (seq != null) {
                    sb.append("SELECT setval('").append(seq[0]).append("', COALESCE((SELECT MAX(\"")
                      .append(seq[1]).append("\") FROM public.").append(t).append("), 1));\n");
                }
            }
            sb.append("\nCOMMIT;\n");

            try (Writer w = new OutputStreamWriter(new FileOutputStream(destino), StandardCharsets.UTF_8)) {
                w.write(sb.toString());
            }
            System.out.println("Tablas respaldadas : " + orden.size());
            System.out.println("Filas respaldadas  : " + totalFilas);
            System.out.println("Archivo            : " + destino);
            System.out.printf ("Tamano             : %.1f KB%n", new File(destino).length() / 1024.0);
        }
    }

    static List<String> tablasDelNegocio(Connection cn) throws SQLException {
        List<String> t = new ArrayList<>();
        try (Statement s = cn.createStatement();
             ResultSet r = s.executeQuery(
                 "SELECT tablename FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename")) {
            while (r.next()) {
                String n = r.getString(1);
                if (!EXCLUIDAS.contains(n)) t.add(n);
            }
        }
        return t;
    }

    /** hijo -> tablas de las que depende por clave foranea. */
    static Map<String, Set<String>> dependencias(Connection cn, List<String> tablas) throws SQLException {
        Map<String, Set<String>> m = new HashMap<>();
        tablas.forEach(t -> m.put(t, new HashSet<>()));
        String q = "SELECT DISTINCT hijo.relname, padre.relname FROM pg_constraint c "
                 + "JOIN pg_class hijo ON hijo.oid = c.conrelid "
                 + "JOIN pg_class padre ON padre.oid = c.confrelid "
                 + "JOIN pg_namespace n ON n.oid = hijo.relnamespace "
                 + "WHERE c.contype = 'f' AND n.nspname = 'public'";
        try (Statement s = cn.createStatement(); ResultSet r = s.executeQuery(q)) {
            while (r.next()) {
                String hijo = r.getString(1), padre = r.getString(2);
                // Una autorreferencia no condiciona el orden ENTRE tablas.
                if (!hijo.equals(padre) && m.containsKey(hijo) && m.containsKey(padre)) {
                    m.get(hijo).add(padre);
                }
            }
        }
        return m;
    }

    /** Orden topologico: primero las tablas sin padres. */
    static List<String> ordenarPorDependencias(List<String> tablas, Map<String, Set<String>> padres) {
        List<String> orden = new ArrayList<>();
        Set<String> puestas = new HashSet<>();
        List<String> pendientes = new ArrayList<>(tablas);
        while (!pendientes.isEmpty()) {
            boolean avanzo = false;
            Iterator<String> it = pendientes.iterator();
            while (it.hasNext()) {
                String t = it.next();
                if (puestas.containsAll(padres.getOrDefault(t, Set.of()))) {
                    orden.add(t);
                    puestas.add(t);
                    it.remove();
                    avanzo = true;
                }
            }
            if (!avanzo) { // ciclo de claves foraneas: se anaden tal cual y se avisa
                System.out.println("AVISO: ciclo de FK entre " + pendientes + "; revisar el orden de carga.");
                orden.addAll(pendientes);
                break;
            }
        }
        return orden;
    }

    static List<String> columnas(Connection cn, String tabla) throws SQLException {
        List<String> c = new ArrayList<>();
        try (PreparedStatement p = cn.prepareStatement(
                "SELECT column_name FROM information_schema.columns "
              + "WHERE table_schema = 'public' AND table_name = ? AND is_generated = 'NEVER' "
              + "ORDER BY ordinal_position")) {
            p.setString(1, tabla);
            try (ResultSet r = p.executeQuery()) { while (r.next()) c.add(r.getString(1)); }
        }
        return c;
    }

    /**
     * Deja que PostgreSQL arme el literal con quote_nullable: asi los textos se escapan solos y
     * los NULL salen como NULL. Todo se vuelca como texto y el motor lo convierte al insertar.
     */
    static List<String> filasComoInsert(Connection cn, String tabla, List<String> cols) throws SQLException {
        StringBuilder expr = new StringBuilder();
        StringBuilder lista = new StringBuilder();
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) { expr.append(" || ', ' || "); lista.append(", "); }
            expr.append("quote_nullable(").append('"').append(cols.get(i)).append('"').append("::text)");
            lista.append('"').append(cols.get(i)).append('"');
        }
        String q = "SELECT 'INSERT INTO public." + tabla + " (" + lista + ") VALUES (' || "
                 + expr + " || ');' FROM public." + tabla;
        List<String> filas = new ArrayList<>();
        try (Statement s = cn.createStatement(); ResultSet r = s.executeQuery(q)) {
            while (r.next()) filas.add(r.getString(1));
        }
        return filas;
    }

    /**
     * Secuencia de la columna de identidad y el nombre de esa columna, o null si la tabla no
     * tiene. Se devuelve la columna tal cual la declara el catalogo: deducirla del nombre de la
     * secuencia parecia funcionar y generaba MAX(area) en vez de MAX(id_area).
     */
    static String[] secuencia(Connection cn, String tabla) throws SQLException {
        try (PreparedStatement p = cn.prepareStatement(
                "SELECT pg_get_serial_sequence('public.' || ?, column_name), column_name "
              + "FROM information_schema.columns "
              + "WHERE table_schema = 'public' AND table_name = ? "
              + "  AND pg_get_serial_sequence('public.' || ?, column_name) IS NOT NULL LIMIT 1")) {
            p.setString(1, tabla); p.setString(2, tabla); p.setString(3, tabla);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? new String[]{r.getString(1), r.getString(2)} : null;
            }
        }
    }
}

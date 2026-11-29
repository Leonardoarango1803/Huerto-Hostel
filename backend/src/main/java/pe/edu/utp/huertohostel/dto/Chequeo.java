package pe.edu.utp.huertohostel.dto;

import pe.edu.utp.huertohostel.entity.SeveridadEvento;

/**
 * Una metrica observada junto a sus umbrales y que hacer si se pasa.
 * En todas las metricas del sistema "mas alto es peor", por eso la comparacion es unica.
 */
public record Chequeo(
        String clave,
        String nombre,
        String descripcion,
        double valor,
        String unidad,
        double umbralAdvertencia,
        double umbralCritico,
        String estado,
        String detalle,
        String accion) {

    public static final String NORMAL = "NORMAL";

    public static Chequeo de(String clave, String nombre, String descripcion, double valor, String unidad,
                             double umbralAdvertencia, double umbralCritico, String detalle, String accion) {
        String estado = valor >= umbralCritico ? SeveridadEvento.CRITICO.name()
                : valor >= umbralAdvertencia ? SeveridadEvento.ADVERTENCIA.name()
                : NORMAL;
        return new Chequeo(clave, nombre, descripcion, redondear(valor), unidad,
                umbralAdvertencia, umbralCritico, estado, detalle, accion);
    }

    /** Metrica que solo informa (no dispara eventos): se publica con umbrales inalcanzables. */
    public static Chequeo informativa(String clave, String nombre, String descripcion,
                                      double valor, String unidad, String detalle) {
        return new Chequeo(clave, nombre, descripcion, redondear(valor), unidad,
                Double.MAX_VALUE, Double.MAX_VALUE, NORMAL, detalle, "—");
    }

    private static double redondear(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public boolean esNormal() {
        return NORMAL.equals(estado);
    }

    public SeveridadEvento severidad() {
        return esNormal() ? null : SeveridadEvento.valueOf(estado);
    }

    /** El umbral que se cruzo, para dejarlo registrado en el evento. */
    public double umbralCruzado() {
        return SeveridadEvento.CRITICO.name().equals(estado) ? umbralCritico : umbralAdvertencia;
    }
}

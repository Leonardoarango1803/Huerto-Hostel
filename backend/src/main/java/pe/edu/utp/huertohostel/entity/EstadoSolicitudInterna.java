package pe.edu.utp.huertohostel.entity;

/**
 * Ciclo de vida de una peticion interna. APROBADA y ATENDIDA son dos cosas distintas a proposito:
 * entre autorizar y ejecutar hay un hueco real, y si no se distinguen no se puede saber cuantas
 * autorizaciones se concedieron y nunca se usaron.
 */
public enum EstadoSolicitudInterna {
    PENDIENTE,
    APROBADA,
    RECHAZADA,
    ATENDIDA,
    CANCELADA
}

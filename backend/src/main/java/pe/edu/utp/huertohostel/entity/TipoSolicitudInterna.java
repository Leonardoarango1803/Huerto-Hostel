package pe.edu.utp.huertohostel.entity;

/** Que pide el trabajador. Cada tipo se ejecuta despues en su propio modulo, no en la mesa. */
public enum TipoSolicitudInterna {
    /** Se registro un monto equivocado: la ejecuta el admin con POST /api/v1/pagos/{id}/anular. */
    CORRECCION_COBRO,
    /** Reembolso al huesped. Se puede pedir y aprobar, pero la operacion aun no existe (ver V36). */
    DEVOLUCION_DINERO,
    /** Dar de baja producto roto o vencido: se ejecuta en Inventario (AJUSTE_MERMA). */
    MERMA_INVENTARIO,
    /** Sacar de servicio una habitacion por averia grave: se ejecuta en Incidencias. */
    BLOQUEO_HABITACION,
    /** Alta de usuario, cambio de rol o desbloqueo: se ejecuta en Usuarios. */
    ACCESO_O_PERMISO,
    OTRO
}

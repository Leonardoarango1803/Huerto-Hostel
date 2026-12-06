import api from "./axiosConfig";
import type { Persona } from "./pagos";

export type TipoSolicitudInterna =
  | "CORRECCION_COBRO"
  | "DEVOLUCION_DINERO"
  | "MERMA_INVENTARIO"
  | "BLOQUEO_HABITACION"
  | "ACCESO_O_PERMISO"
  | "OTRO";

export type EstadoSolicitudInterna = "PENDIENTE" | "APROBADA" | "RECHAZADA" | "ATENDIDA" | "CANCELADA";

export type PrioridadSolicitud = "BAJA" | "MEDIA" | "ALTA";

export interface SolicitudInterna {
  idSolicitudInterna: number;
  codigo: string;
  tipo: TipoSolicitudInterna;
  prioridad: PrioridadSolicitud;
  asunto: string;
  justificacion: string;
  referencia?: string | null;
  monto?: number | null;
  estado: EstadoSolicitudInterna;
  empleadoSolicita?: Persona | null;
  empleadoResuelve?: Persona | null;
  comentarioResolucion?: string | null;
  fechaSolicitud: string;
  fechaResolucion?: string | null;
  fechaCierre?: string | null;
}

export interface ResumenMesaAyuda {
  /** Id de EMPLEADO de quien pregunta (el userId de la sesion es el id de usuario, otra tabla). */
  miIdEmpleado: number | null;
  pendientes: number;
  aprobadasSinEjecutar: number;
  minutosMediosDeRespuesta: number | null;
  puedeDecidir: boolean;
}

export interface NuevaSolicitudInterna {
  tipo: TipoSolicitudInterna;
  prioridad: PrioridadSolicitud;
  asunto: string;
  justificacion: string;
  referencia?: string;
  monto?: string;
}

/**
 * Mesa de ayuda interna. Aprobar aqui AUTORIZA, no ejecuta: la correccion del cobro se sigue
 * haciendo en Pagos, la merma en Inventario y el bloqueo en Incidencias.
 */
export const mesaAyudaApi = {
  listar: (params?: { estado?: EstadoSolicitudInterna; soloMias?: boolean }) =>
    api.get<SolicitudInterna[]>("/api/v1/mesa-ayuda", { params }).then((r) => r.data),

  resumen: () => api.get<ResumenMesaAyuda>("/api/v1/mesa-ayuda/resumen").then((r) => r.data),

  registrar: (datos: NuevaSolicitudInterna) =>
    api.post<SolicitudInterna>("/api/v1/mesa-ayuda", datos).then((r) => r.data),

  aprobar: (id: number, comentario?: string) =>
    api.post<SolicitudInterna>(`/api/v1/mesa-ayuda/${id}/aprobar`, { comentario }).then((r) => r.data),

  rechazar: (id: number, comentario: string) =>
    api.post<SolicitudInterna>(`/api/v1/mesa-ayuda/${id}/rechazar`, { comentario }).then((r) => r.data),

  atender: (id: number, comentario?: string) =>
    api.post<SolicitudInterna>(`/api/v1/mesa-ayuda/${id}/atender`, { comentario }).then((r) => r.data),

  cancelar: (id: number) =>
    api.post<SolicitudInterna>(`/api/v1/mesa-ayuda/${id}/cancelar`, {}).then((r) => r.data),
};

export const ETIQUETA_TIPO: Record<TipoSolicitudInterna, string> = {
  CORRECCION_COBRO: "Corrección de cobro",
  DEVOLUCION_DINERO: "Devolución de dinero",
  MERMA_INVENTARIO: "Merma de inventario",
  BLOQUEO_HABITACION: "Bloqueo de habitación",
  ACCESO_O_PERMISO: "Acceso o permiso",
  OTRO: "Otro",
};

/** Donde se ejecuta cada tipo una vez autorizado. La mesa autoriza; la operación vive en su módulo. */
export const DONDE_SE_EJECUTA: Record<TipoSolicitudInterna, string> = {
  CORRECCION_COBRO: "Pagos › Anular",
  DEVOLUCION_DINERO: "Aún no implementado como operación",
  MERMA_INVENTARIO: "Inventario › Ajuste de merma",
  BLOQUEO_HABITACION: "Incidencias",
  ACCESO_O_PERMISO: "Usuarios",
  OTRO: "—",
};

export const ESTILO_ESTADO: Record<EstadoSolicitudInterna, string> = {
  PENDIENTE: "bg-amber-100 text-amber-800",
  APROBADA: "bg-emerald-100 text-emerald-800",
  RECHAZADA: "bg-red-100 text-red-800",
  ATENDIDA: "bg-slate-200 text-slate-700",
  CANCELADA: "bg-slate-100 text-slate-500",
};

export const ESTILO_PRIORIDAD: Record<PrioridadSolicitud, string> = {
  ALTA: "bg-red-100 text-red-800",
  MEDIA: "bg-blue-100 text-blue-800",
  BAJA: "bg-slate-100 text-slate-600",
};

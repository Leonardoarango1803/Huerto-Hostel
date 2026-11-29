import api from "./axiosConfig";

// ---------- Formas de respuesta (espejo de MonitoreoService) ----------

export type EstadoChequeo = "NORMAL" | "ADVERTENCIA" | "CRITICO";

export interface Chequeo {
  clave: string;
  nombre: string;
  descripcion: string;
  valor: number;
  unidad: string;
  umbralAdvertencia: number;
  umbralCritico: number;
  estado: EstadoChequeo;
  /** Lectura en palabras: "3 de 5 conexiones en uso". */
  detalle: string;
  /** Que hacer si la metrica se pasa del umbral. */
  accion: string;
}

export interface EventoMonitoreo {
  idEvento: number;
  metrica: string;
  severidad: "ADVERTENCIA" | "CRITICO";
  valor: number | null;
  umbral: number | null;
  mensaje: string;
  inicioEstimado: string;
  detectadoEn: string;
  resueltoEn: string | null;
}

export interface EstadoMonitoreo {
  estadoGeneral: EstadoChequeo;
  chequeos: Chequeo[];
  eventosAbiertos: EventoMonitoreo[];
}

export interface IndicadoresServicio {
  ventanaDias: number;
  disponibilidadPorcentaje: number;
  minutosIndisponible: number;
  totalEventos: number;
  eventosCriticos: number;
  eventosAbiertos: number;
  /** null mientras no se haya registrado ningun evento: no se inventa un promedio. */
  mttdMinutos: number | null;
  mttrMinutos: number | null;
}

export const monitoreoApi = {
  estado: () => api.get<EstadoMonitoreo>("/api/v1/monitoreo/estado").then((r) => r.data),

  eventos: () => api.get<EventoMonitoreo[]>("/api/v1/monitoreo/eventos").then((r) => r.data),

  indicadores: () =>
    api.get<IndicadoresServicio>("/api/v1/monitoreo/indicadores").then((r) => r.data),
};

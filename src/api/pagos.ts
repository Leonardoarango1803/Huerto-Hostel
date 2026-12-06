import api from "./axiosConfig";

export interface Persona {
  idEmpleado?: number;
  nombres: string;
  apellidos: string;
}

/** Constancia de un pago anulado: lo que era y quien hizo que. */
export interface PagoAnulado {
  idAnulacion: number;
  idPagoOriginal: number;
  monto: number;
  metodoPago: string;
  concepto: string;
  numTransaccionComprobante?: string | null;
  fechaPagoOriginal?: string | null;
  turnoCaja?: { idTurnoCaja: number } | null;
  empleadoRegistra?: Persona | null;
  empleadoAnula?: Persona | null;
  motivo: string;
  fechaAnulacion: string;
}

export const pagosApi = {
  /**
   * Corrige un cobro mal registrado. Solo el administrador: el cajero que se equivoco lo escala,
   * no recibe un acceso prestado, para que la constancia no diga que lo corrigio quien fallo.
   * El servidor lo niega si el turno de caja ya cerro o si la estadia ya hizo el check-out.
   */
  anular: (idPago: number, motivo: string) =>
    api.post<PagoAnulado>(`/api/v1/pagos/${idPago}/anular`, { motivo }).then((r) => r.data),

  anuladosDeReserva: (idReserva: number) =>
    api.get<PagoAnulado[]>("/api/v1/pagos/anulados", { params: { idReserva } }).then((r) => r.data),

  anuladosDeEstadia: (idEstadia: number) =>
    api.get<PagoAnulado[]>("/api/v1/pagos/anulados", { params: { idEstadia } }).then((r) => r.data),
};

import api from "./axiosConfig";

/** Datos del hotel que salen impresos en el comprobante de estadia. */
export interface ConfiguracionHotel {
  nombre: string;
  ruc?: string | null;
  direccion?: string | null;
  telefono?: string | null;
  correo?: string | null;
  mensajePie?: string | null;
  fechaActualizacion?: string;
}

export const configuracionApi = {
  obtenerHotel: () =>
    api.get<ConfiguracionHotel>("/api/v1/configuracion/hotel").then((r) => r.data),

  guardarHotel: (datos: ConfiguracionHotel) =>
    api.put<ConfiguracionHotel>("/api/v1/configuracion/hotel", datos).then((r) => r.data),
};

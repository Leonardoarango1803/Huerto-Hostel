import api from "./axiosConfig";

/** "Olvide mi contrasena" (huespedes). Publico: no necesita sesion. */
export const recuperacionApi = {
  /** Siempre responde el mismo mensaje, exista o no la cuenta. */
  pedirEnlace: (correo: string, captcha: string | null) =>
    api.post<{ mensaje: string }>("/api/v1/auth/recuperar", { correo, captcha }).then((r) => r.data),

  enlaceVigente: (token: string) =>
    api.get<{ vigente: boolean }>("/api/v1/auth/restablecer", { params: { token } }).then((r) => r.data.vigente),

  restablecer: (token: string, password: string) =>
    api.post<{ mensaje: string }>("/api/v1/auth/restablecer", { token, password }).then((r) => r.data),
};

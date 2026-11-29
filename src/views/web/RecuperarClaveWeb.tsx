import { useEffect, useState, type FormEvent, type ReactNode } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { CheckCircle2, Eye, EyeOff, MailCheck } from "lucide-react";
import { Captcha, captchaDisponible } from "../../components/acceso/Captcha";
import { recuperacionApi } from "../../api/recuperacion";
import { mensajeDeError } from "../../api/errores";
import { WebLayout } from "./WebLayout";

const campo =
  "min-h-[50px] w-full rounded-xl border border-slate-300 bg-white px-3.5 text-base font-normal text-tinta placeholder:text-slate-400 focus:outline-none focus:ring-2 focus:ring-huerto/30 focus:border-huerto";
const boton = "min-h-[52px] rounded-full bg-huerto hover:bg-huerto-oscuro disabled:opacity-60 text-white font-bold text-base";

function Tarjeta({ titulo, bajada, children }: { titulo: string; bajada: string; children: ReactNode }) {
  return (
    <WebLayout>
      <main className="max-w-[560px] mx-auto px-4 sm:px-6 py-10 sm:py-14">
        <div className="bg-white border border-[#EFE6D6] rounded-[28px] shadow-sm p-7 sm:p-10 flex flex-col gap-5">
          <div className="flex flex-col gap-1.5">
            <h1 className="m-0 font-display text-[clamp(28px,3.4vw,36px)] font-semibold">{titulo}</h1>
            <p className="m-0 text-[15px] text-slate-600">{bajada}</p>
          </div>
          {children}
        </div>
      </main>
    </WebLayout>
  );
}

/** /recuperar: el huesped pide el enlace para crear una nueva contraseña. */
export function RecuperarWeb() {
  const [correo, setCorreo] = useState("");
  const [captcha, setCaptcha] = useState<string | null>(null);
  const [reinicioCaptcha, setReinicioCaptcha] = useState(0);
  const [enviando, setEnviando] = useState(false);
  const [error, setError] = useState("");
  const [enviado, setEnviado] = useState<string | null>(null);

  const enviar = async (e: FormEvent) => {
    e.preventDefault();
    if (!correo.includes("@")) {
      setError("Escribe el correo con el que creaste tu cuenta.");
      return;
    }
    setError("");
    setEnviando(true);
    try {
      const r = await recuperacionApi.pedirEnlace(correo.trim(), captcha);
      setEnviado(r.mensaje);
    } catch (err) {
      setError(mensajeDeError(err, "No pudimos procesar el pedido. Inténtalo de nuevo."));
      if (captchaDisponible) {
        setCaptcha(null);
        setReinicioCaptcha((n) => n + 1);
      }
    } finally {
      setEnviando(false);
    }
  };

  if (enviado) {
    return (
      <Tarjeta titulo="Revisa tu correo" bajada={correo.trim()}>
        <div role="status" className="flex gap-3 items-start bg-huerto-suave text-emerald-900 rounded-2xl px-4 py-4 text-[15px] leading-relaxed">
          <MailCheck size={22} className="shrink-0 mt-0.5" />
          <span>{enviado} El enlace vale 30 minutos.</span>
        </div>
        <Link to="/ingresar" className="text-center font-bold text-huerto">Volver a Mi cuenta</Link>
      </Tarjeta>
    );
  }

  return (
    <Tarjeta titulo="¿Olvidaste tu contraseña?" bajada="Escribe el correo de tu cuenta y te enviaremos un enlace para crear una nueva.">
      {error && <div role="alert" className="bg-red-100 text-red-800 text-sm font-semibold rounded-xl px-4 py-3">{error}</div>}
      <form onSubmit={enviar} className="flex flex-col gap-4" aria-label="Pedir enlace para crear una nueva contraseña">
        <label className="flex flex-col gap-1.5 text-sm font-semibold">Correo
          <input type="email" value={correo} onChange={(e) => setCorreo(e.target.value)} autoComplete="email"
            placeholder="El correo con el que reservaste" className={campo} required />
        </label>
        {captchaDisponible && <Captcha onToken={setCaptcha} reinicio={reinicioCaptcha} />}
        <button type="submit" disabled={enviando || (captchaDisponible && !captcha)} className={boton}>
          {enviando ? "Enviando…" : "Enviar enlace"}
        </button>
      </form>
      <p className="m-0 text-[13px] text-slate-600 bg-arena rounded-2xl px-4 py-3 leading-relaxed">
        Si entras con Google, no necesitas contraseña: usa «Continuar con Google» en <Link to="/ingresar" className="font-bold text-huerto">Mi cuenta</Link>.
        ¿Ya no tienes acceso a ese correo? Acércate a recepción.
      </p>
    </Tarjeta>
  );
}

/** /restablecer?token=…: el enlace del correo. El huesped elige su nueva contraseña. */
export function RestablecerWeb() {
  const [params] = useSearchParams();
  const token = params.get("token") ?? "";
  const [vigente, setVigente] = useState<boolean | null>(token ? null : false);
  const [clave, setClave] = useState("");
  const [repetir, setRepetir] = useState("");
  const [ver, setVer] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState("");
  const [listo, setListo] = useState(false);

  useEffect(() => {
    if (!token) return;
    let activo = true;
    recuperacionApi.enlaceVigente(token).then((v) => activo && setVigente(v)).catch(() => activo && setVigente(false));
    return () => {
      activo = false;
    };
  }, [token]);

  const problema = (): string | null => {
    if (clave.length < 8) return "Usa al menos 8 caracteres.";
    if (!/[A-Za-zÁÉÍÓÚáéíóúÑñ]/.test(clave) || !/\d/.test(clave)) return "Combina letras y números.";
    if (clave !== repetir) return "Las dos contraseñas no coinciden.";
    return null;
  };

  const guardar = async (e: FormEvent) => {
    e.preventDefault();
    const p = problema();
    if (p) {
      setError(p);
      return;
    }
    setError("");
    setGuardando(true);
    try {
      await recuperacionApi.restablecer(token, clave);
      // La clave cambio y el servidor cerro todas las sesiones: se descarta la que hubiera en este navegador.
      try {
        localStorage.removeItem("token");
        localStorage.removeItem("user");
      } catch {
        /* sin almacenamiento: nada que limpiar */
      }
      setListo(true);
    } catch (err) {
      setError(mensajeDeError(err, "No pudimos guardar tu contraseña. Inténtalo de nuevo."));
    } finally {
      setGuardando(false);
    }
  };

  if (listo) {
    return (
      <Tarjeta titulo="Contraseña actualizada" bajada="Cerramos las sesiones que tenías abiertas por seguridad.">
        <div role="status" className="flex gap-3 items-center bg-huerto-suave text-emerald-900 rounded-2xl px-4 py-4 text-[15px]">
          <CheckCircle2 size={22} /> Ya puedes entrar con tu nueva contraseña.
        </div>
        {/* Recarga completa: la sesion vieja ya no existe en el servidor. */}
        <a href="/ingresar" className={`${boton} flex items-center justify-center`}>Ingresar</a>
      </Tarjeta>
    );
  }

  if (vigente === null) {
    return (
      <Tarjeta titulo="Crear nueva contraseña" bajada="Revisando tu enlace…">
        <div className="h-24 rounded-2xl bg-slate-100 animate-pulse" />
      </Tarjeta>
    );
  }

  if (!vigente) {
    return (
      <Tarjeta titulo="Este enlace ya no sirve" bajada="Venció (dura 30 minutos), ya se usó o pediste uno más nuevo.">
        <Link to="/recuperar" className={`${boton} flex items-center justify-center`}>Pedir un enlace nuevo</Link>
      </Tarjeta>
    );
  }

  return (
    <Tarjeta titulo="Crear nueva contraseña" bajada="Elige una contraseña que no uses en otros sitios.">
      {error && <div role="alert" className="bg-red-100 text-red-800 text-sm font-semibold rounded-xl px-4 py-3">{error}</div>}
      <form onSubmit={guardar} className="flex flex-col gap-4" aria-label="Crear nueva contraseña">
        <label className="flex flex-col gap-1.5 text-sm font-semibold">Nueva contraseña
          <span className="relative">
            <input type={ver ? "text" : "password"} value={clave} onChange={(e) => setClave(e.target.value)} autoComplete="new-password"
              className={`${campo} pr-12`} required />
            <button type="button" onClick={() => setVer((v) => !v)} aria-label={ver ? "Ocultar contraseña" : "Mostrar contraseña"}
              className="absolute inset-y-0 right-0 w-12 flex items-center justify-center text-slate-500 hover:text-slate-800">
              {ver ? <EyeOff size={18} /> : <Eye size={18} />}
            </button>
          </span>
          <span className="text-[12px] font-normal text-slate-500">Mínimo 8 caracteres, con letras y números.</span>
        </label>
        <label className="flex flex-col gap-1.5 text-sm font-semibold">Repite la contraseña
          <input type={ver ? "text" : "password"} value={repetir} onChange={(e) => setRepetir(e.target.value)} autoComplete="new-password" className={campo} required />
        </label>
        <button type="submit" disabled={guardando} className={boton}>{guardando ? "Guardando…" : "Guardar contraseña"}</button>
      </form>
    </Tarjeta>
  );
}

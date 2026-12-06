import { useCallback, useEffect, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { Ban, Check, Clock, LifeBuoy, Plus, ThumbsDown, X } from "lucide-react";
import {
  AlertBanner, Button, EmptyState, FilterPills, FormField, FormModal, Input, KpiCard, LoadingState, Select, Textarea,
} from "../components/ui";
import { useAuth } from "../context/AuthContext";
import { mensajeDeError } from "../api/errores";
import {
  DONDE_SE_EJECUTA, ESTILO_ESTADO, ESTILO_PRIORIDAD, ETIQUETA_TIPO, mesaAyudaApi,
  type EstadoSolicitudInterna, type NuevaSolicitudInterna, type PrioridadSolicitud,
  type ResumenMesaAyuda, type SolicitudInterna, type TipoSolicitudInterna,
} from "../api/mesaAyuda";

const TIPOS = Object.keys(ETIQUETA_TIPO) as TipoSolicitudInterna[];
const PRIORIDADES: PrioridadSolicitud[] = ["BAJA", "MEDIA", "ALTA"];

const FILTROS = [
  { label: "Todas", value: "" },
  { label: "Pendientes", value: "PENDIENTE" },
  { label: "Aprobadas", value: "APROBADA" },
  { label: "Atendidas", value: "ATENDIDA" },
  { label: "Rechazadas", value: "RECHAZADA" },
];

const fecha = (iso?: string | null) => (iso ? iso.slice(0, 16).replace("T", " ") : "—");
const nombre = (p?: { nombres: string; apellidos: string } | null) =>
  p ? `${p.nombres} ${p.apellidos}`.trim() : "—";

const VACIO: NuevaSolicitudInterna = {
  tipo: "CORRECCION_COBRO", prioridad: "MEDIA", asunto: "", justificacion: "", referencia: "", monto: "",
};

function NuevaSolicitudModal({ inicial, onCerrar, onHecho, onError }: {
  inicial?: Partial<NuevaSolicitudInterna>;
  onCerrar: () => void;
  onHecho: (codigo: string) => void;
  onError: (mensaje: string) => void;
}) {
  const [form, setForm] = useState<NuevaSolicitudInterna>({ ...VACIO, ...inicial });
  const [guardando, setGuardando] = useState(false);
  const cambiar = (campo: keyof NuevaSolicitudInterna, valor: string) =>
    setForm((f) => ({ ...f, [campo]: valor }));

  const enviar = async () => {
    if (!form.asunto.trim() || !form.justificacion.trim()) {
      onError("El asunto y la justificación son obligatorios.");
      return;
    }
    setGuardando(true);
    try {
      const creada = await mesaAyudaApi.registrar({
        ...form,
        asunto: form.asunto.trim(),
        justificacion: form.justificacion.trim(),
        referencia: form.referencia?.trim() || undefined,
        monto: form.monto?.trim() || undefined,
      });
      onHecho(creada.codigo);
    } catch (e) {
      onError(mensajeDeError(e, "No se pudo registrar la solicitud."));
    } finally {
      setGuardando(false);
    }
  };

  return (
    <FormModal open title="Nueva solicitud" subtitle="Pide una autorización al administrador"
      submitLabel="Enviar solicitud" loading={guardando} onClose={onCerrar} onSubmit={enviar} size="md">
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <FormField label="Tipo" required>
          <Select value={form.tipo} onChange={(e) => cambiar("tipo", e.target.value)} aria-label="Tipo de solicitud">
            {TIPOS.map((t) => <option key={t} value={t}>{ETIQUETA_TIPO[t]}</option>)}
          </Select>
        </FormField>
        <FormField label="Prioridad" required>
          <Select value={form.prioridad} onChange={(e) => cambiar("prioridad", e.target.value)} aria-label="Prioridad">
            {PRIORIDADES.map((p) => <option key={p} value={p}>{p}</option>)}
          </Select>
        </FormField>
      </div>
      <FormField label="Asunto" required>
        <Input value={form.asunto} onChange={(e) => cambiar("asunto", e.target.value)} maxLength={120}
          aria-label="Asunto" placeholder="Ej.: monto mal registrado en la 205" />
      </FormField>
      <FormField label="Justificación" required hint="Lo que leerá el administrador para decidir.">
        <Textarea rows={3} value={form.justificacion} onChange={(e) => cambiar("justificacion", e.target.value)}
          aria-label="Justificación" placeholder="Ej.: se tecleó S/ 150 donde eran S/ 15; el comprobante lo confirma." />
      </FormField>
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
        <FormField label="Referencia" hint="A qué se refiere.">
          <Input value={form.referencia ?? ""} onChange={(e) => cambiar("referencia", e.target.value)} maxLength={80}
            aria-label="Referencia" placeholder="Ej.: Pago #4, Habitación 205" />
        </FormField>
        <FormField label="Monto" hint="Solo si es de dinero.">
          <Input type="number" min="0" step="0.01" value={form.monto ?? ""}
            onChange={(e) => cambiar("monto", e.target.value)} aria-label="Monto" placeholder="0.00" />
        </FormField>
      </div>
      <p className="text-xs text-slate-500">
        Enviar esto <strong>no ejecuta nada</strong>: pide permiso. Si el administrador aprueba, la operación se hace
        en su módulo (un cobro se anula en Pagos, una merma en Inventario).
      </p>
    </FormModal>
  );
}

function DecidirModal({ solicitud, aprobar, onCerrar, onHecho, onError }: {
  solicitud: SolicitudInterna;
  aprobar: boolean;
  onCerrar: () => void;
  onHecho: (mensaje: string) => void;
  onError: (mensaje: string) => void;
}) {
  const [comentario, setComentario] = useState("");
  const [guardando, setGuardando] = useState(false);

  const confirmar = async () => {
    if (!aprobar && !comentario.trim()) {
      onError("Explica por qué se rechaza la solicitud.");
      return;
    }
    setGuardando(true);
    try {
      if (aprobar) {
        await mesaAyudaApi.aprobar(solicitud.idSolicitudInterna, comentario.trim() || undefined);
        onHecho(`${solicitud.codigo} aprobada. Ejecuta la operación en ${DONDE_SE_EJECUTA[solicitud.tipo]}.`);
      } else {
        await mesaAyudaApi.rechazar(solicitud.idSolicitudInterna, comentario.trim());
        onHecho(`${solicitud.codigo} rechazada.`);
      }
    } catch (e) {
      onError(mensajeDeError(e, "No se pudo registrar la decisión."));
    } finally {
      setGuardando(false);
    }
  };

  return (
    <FormModal open title={aprobar ? "Aprobar solicitud" : "Rechazar solicitud"}
      subtitle={`${solicitud.codigo} — ${solicitud.asunto}`}
      submitLabel={aprobar ? "Aprobar" : "Rechazar"} loading={guardando}
      onClose={onCerrar} onSubmit={confirmar} size="sm">
      <div className="bg-slate-50 rounded-xl p-3 text-xs text-slate-600 space-y-1">
        <p><span className="font-semibold text-slate-700">Pide:</span> {nombre(solicitud.empleadoSolicita)}</p>
        <p><span className="font-semibold text-slate-700">Justificación:</span> {solicitud.justificacion}</p>
        {solicitud.referencia && (
          <p><span className="font-semibold text-slate-700">Referencia:</span> {solicitud.referencia}</p>
        )}
        {solicitud.monto != null && (
          <p><span className="font-semibold text-slate-700">Monto:</span> S/ {Number(solicitud.monto).toFixed(2)}</p>
        )}
      </div>
      <FormField label="Comentario" required={!aprobar}>
        <Textarea rows={2} value={comentario} onChange={(e) => setComentario(e.target.value)}
          aria-label="Comentario de la decisión"
          placeholder={aprobar ? "Ej.: verificado contra el comprobante" : "Ej.: el cobro estaba bien"} />
      </FormField>
      {aprobar && (
        <p className="text-xs text-slate-500">
          Aprobar <strong>autoriza, no ejecuta</strong>. Después tendrás que hacerlo en{" "}
          <strong>{DONDE_SE_EJECUTA[solicitud.tipo]}</strong> y volver aquí a cerrar el ticket.
        </p>
      )}
    </FormModal>
  );
}

/**
 * Mesa de ayuda interna: lo que el personal pide y el administrador autoriza.
 *
 * No sustituye a Solicitudes (el canal del huesped) ni a los incidentes del servicio, que se
 * gestionan en GitHub Issues. Aqui solo entra lo que un trabajador no puede hacer con su rol.
 */
export function MesaAyudaView() {
  const { user } = useAuth();
  const esAdmin = user?.role === "ADMINISTRADOR";
  const ubicacion = useLocation();
  const navegar = useNavigate();
  const [solicitudes, setSolicitudes] = useState<SolicitudInterna[]>([]);
  const [resumen, setResumen] = useState<ResumenMesaAyuda | null>(null);
  const [filtro, setFiltro] = useState("");
  const [soloMias, setSoloMias] = useState(false);
  const [cargando, setCargando] = useState(true);
  const [mensaje, setMensaje] = useState<{ tipo: "success" | "error"; texto: string } | null>(null);
  const [nueva, setNueva] = useState(false);
  // Pagos manda aqui al cajero con el pago ya escrito (ver pedirCorreccion en PagosView).
  const [prefill, setPrefill] = useState<Partial<NuevaSolicitudInterna> | undefined>();
  const [decidir, setDecidir] = useState<{ solicitud: SolicitudInterna; aprobar: boolean } | null>(null);

  const cargar = useCallback(async () => {
    setCargando(true);
    try {
      const [lista, res] = await Promise.all([
        mesaAyudaApi.listar({ estado: (filtro || undefined) as EstadoSolicitudInterna | undefined, soloMias }),
        mesaAyudaApi.resumen(),
      ]);
      setSolicitudes(lista);
      setResumen(res);
    } catch (e) {
      setMensaje({ tipo: "error", texto: mensajeDeError(e, "No se pudo cargar la mesa de ayuda.") });
    } finally {
      setCargando(false);
    }
  }, [filtro, soloMias]);

  useEffect(() => { void cargar(); }, [cargar]);

  // Si se llego desde Pagos, abre el formulario con el pago ya puesto y limpia el estado de la
  // navegacion para que recargar la pagina no lo vuelva a abrir.
  useEffect(() => {
    const traido = (ubicacion.state as { prefill?: Partial<NuevaSolicitudInterna> } | null)?.prefill;
    if (traido) {
      setPrefill(traido);
      setNueva(true);
      navegar(ubicacion.pathname, { replace: true, state: null });
    }
  }, [ubicacion, navegar]);

  const tras = async (texto: string) => {
    setMensaje({ tipo: "success", texto });
    await cargar();
  };

  const atender = async (s: SolicitudInterna) => {
    try {
      await mesaAyudaApi.atender(s.idSolicitudInterna);
      await tras(`${s.codigo} cerrada: la operación ya se ejecutó.`);
    } catch (e) {
      setMensaje({ tipo: "error", texto: mensajeDeError(e, "No se pudo cerrar la solicitud.") });
    }
  };

  const cancelar = async (s: SolicitudInterna) => {
    try {
      await mesaAyudaApi.cancelar(s.idSolicitudInterna);
      await tras(`${s.codigo} retirada.`);
    } catch (e) {
      setMensaje({ tipo: "error", texto: mensajeDeError(e, "No se pudo retirar la solicitud.") });
    }
  };

  // El id de empleado lo da el servidor: el userId de la sesion es el id de usuario, que es otro.
  const esMia = (s: SolicitudInterna) =>
    resumen?.miIdEmpleado != null && s.empleadoSolicita?.idEmpleado === resumen.miIdEmpleado;

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 flex items-center gap-2">
            <LifeBuoy size={20} className="text-huerto" /> Mesa de ayuda
          </h1>
          <p className="text-xs text-slate-500 mt-1 max-w-2xl">
            Peticiones del personal que necesitan autorización. {esAdmin
              ? "Aprobar aquí autoriza la operación; ejecutarla sigue siendo un paso aparte, en su módulo."
              : "Lo que pidas lo decide el administrador."}
          </p>
        </div>
        <Button icon={<Plus size={14} />} onClick={() => setNueva(true)}>Nueva solicitud</Button>
      </div>

      {mensaje && <AlertBanner type={mensaje.tipo} message={mensaje.texto} />}

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
        <KpiCard title="Pendientes de decidir" value={resumen?.pendientes ?? "—"} color="amber"
          icon={<Clock size={16} />} subtitle={esAdmin ? "Esperan tu respuesta" : "Tuyas, sin responder"} />
        <KpiCard title="Aprobadas sin ejecutar" value={resumen?.aprobadasSinEjecutar ?? "—"} color="blue"
          icon={<Check size={16} />} subtitle="Autorizadas, operación pendiente" />
        <KpiCard title="Tiempo medio de respuesta"
          value={resumen?.minutosMediosDeRespuesta != null ? `${resumen.minutosMediosDeRespuesta} min` : "—"}
          color="slate" icon={<LifeBuoy size={16} />} subtitle="Desde que se pide hasta que se decide" />
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <FilterPills options={FILTROS} active={filtro} onSelect={setFiltro} />
        {esAdmin && (
          <label className="flex items-center gap-1.5 text-xs font-semibold text-slate-600 cursor-pointer">
            <input type="checkbox" checked={soloMias} onChange={(e) => setSoloMias(e.target.checked)}
              className="rounded border-slate-300" />
            Solo las mías
          </label>
        )}
      </div>

      <div className="bg-white rounded-2xl border border-[#EFE6D6] overflow-hidden">
        {cargando ? (
          <LoadingState message="Cargando solicitudes..." />
        ) : solicitudes.length === 0 ? (
          <EmptyState title="Sin solicitudes" icon={<LifeBuoy size={28} className="text-slate-300" />}
            description="Cuando alguien pida una autorización, aparecerá aquí." />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="bg-slate-50 border-b border-slate-200 text-[12px] text-slate-500 font-bold uppercase">
                  <th className="p-3">Código</th>
                  <th className="p-3">Asunto</th>
                  <th className="p-3">Tipo</th>
                  <th className="p-3">Pide</th>
                  <th className="p-3">Estado</th>
                  <th className="p-3">Fechas</th>
                  <th className="p-3" />
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {solicitudes.map((s) => (
                  <tr key={s.idSolicitudInterna} className="hover:bg-slate-50 align-top">
                    <td className="p-3">
                      <p className="font-mono font-bold text-slate-800">{s.codigo}</p>
                      <span className={`text-[11px] px-1.5 py-0.5 rounded font-bold ${ESTILO_PRIORIDAD[s.prioridad]}`}>
                        {s.prioridad}
                      </span>
                    </td>
                    <td className="p-3 max-w-xs">
                      <p className="font-semibold text-slate-800">{s.asunto}</p>
                      <p className="text-[12px] text-slate-500">{s.justificacion}</p>
                      {(s.referencia || s.monto != null) && (
                        <p className="text-[12px] text-slate-400 mt-0.5">
                          {s.referencia}{s.referencia && s.monto != null ? " · " : ""}
                          {s.monto != null ? `S/ ${Number(s.monto).toFixed(2)}` : ""}
                        </p>
                      )}
                      {s.comentarioResolucion && (
                        <p className="text-[12px] text-slate-600 mt-1 italic">“{s.comentarioResolucion}”</p>
                      )}
                    </td>
                    <td className="p-3">
                      <p className="text-slate-700">{ETIQUETA_TIPO[s.tipo]}</p>
                      {s.estado === "APROBADA" && (
                        <p className="text-[12px] text-blue-700 font-semibold mt-0.5">→ {DONDE_SE_EJECUTA[s.tipo]}</p>
                      )}
                    </td>
                    <td className="p-3 text-slate-600">
                      {nombre(s.empleadoSolicita)}
                      {s.empleadoResuelve && (
                        <p className="text-[12px] text-slate-400">Decidió {nombre(s.empleadoResuelve)}</p>
                      )}
                    </td>
                    <td className="p-3">
                      <span className={`text-[11px] px-1.5 py-0.5 rounded font-bold ${ESTILO_ESTADO[s.estado]}`}>
                        {s.estado}
                      </span>
                    </td>
                    <td className="p-3 text-slate-400 text-[12px]">
                      Pedida {fecha(s.fechaSolicitud)}
                      {s.fechaResolucion && <><br />Decidida {fecha(s.fechaResolucion)}</>}
                      {s.fechaCierre && <><br />Cerrada {fecha(s.fechaCierre)}</>}
                    </td>
                    <td className="p-3">
                      <div className="flex flex-col items-end gap-1.5">
                        {esAdmin && s.estado === "PENDIENTE" && (
                          <>
                            <button onClick={() => setDecidir({ solicitud: s, aprobar: true })}
                              aria-label={`Aprobar ${s.codigo}`}
                              className="text-[12px] font-semibold text-emerald-700 hover:text-emerald-900 inline-flex items-center gap-1">
                              <Check size={11} /> Aprobar
                            </button>
                            <button onClick={() => setDecidir({ solicitud: s, aprobar: false })}
                              aria-label={`Rechazar ${s.codigo}`}
                              className="text-[12px] font-semibold text-red-700 hover:text-red-900 inline-flex items-center gap-1">
                              <ThumbsDown size={11} /> Rechazar
                            </button>
                          </>
                        )}
                        {esAdmin && s.estado === "APROBADA" && (
                          <button onClick={() => void atender(s)} aria-label={`Cerrar ${s.codigo}`}
                            className="text-[12px] font-semibold text-slate-700 hover:text-slate-900 inline-flex items-center gap-1">
                            <X size={11} /> Ya ejecutada
                          </button>
                        )}
                        {s.estado === "PENDIENTE" && esMia(s) && (
                          <button onClick={() => void cancelar(s)} aria-label={`Retirar ${s.codigo}`}
                            className="text-[12px] font-semibold text-slate-500 hover:text-slate-800 inline-flex items-center gap-1">
                            <Ban size={11} /> Retirar
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {nueva && (
        <NuevaSolicitudModal inicial={prefill} onCerrar={() => { setNueva(false); setPrefill(undefined); }}
          onError={(texto) => setMensaje({ tipo: "error", texto })}
          onHecho={async (codigo) => {
            setNueva(false);
            setPrefill(undefined);
            await tras(`Solicitud ${codigo} enviada.`);
          }} />
      )}
      {decidir && (
        <DecidirModal solicitud={decidir.solicitud} aprobar={decidir.aprobar} onCerrar={() => setDecidir(null)}
          onError={(texto) => setMensaje({ tipo: "error", texto })}
          onHecho={async (texto) => { setDecidir(null); await tras(texto); }} />
      )}
    </div>
  );
}

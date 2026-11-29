import { useState, useEffect, useCallback } from "react";
import { Activity, AlertTriangle, CheckCircle2, RefreshCw, History, Gauge } from "lucide-react";
import {
  monitoreoApi,
  type Chequeo,
  type EstadoChequeo,
  type EstadoMonitoreo,
  type EventoMonitoreo,
  type IndicadoresServicio,
} from "../api/monitoreo";
import { AlertBanner, KpiCard, LoadingState } from "../components/ui";

const REFRESCO_MS = 30000;

const COLOR: Record<EstadoChequeo, { chip: string; barra: string; texto: string }> = {
  NORMAL: { chip: "bg-emerald-100 text-emerald-800", barra: "bg-emerald-600", texto: "text-emerald-700" },
  ADVERTENCIA: { chip: "bg-amber-100 text-amber-800", barra: "bg-amber-500", texto: "text-amber-700" },
  CRITICO: { chip: "bg-red-100 text-red-800", barra: "bg-red-600", texto: "text-red-700" },
};

const TITULAR: Record<EstadoChequeo, string> = {
  NORMAL: "Todo en orden",
  ADVERTENCIA: "Hay algo que vigilar",
  CRITICO: "Atención inmediata",
};

function fecha(valor: string | null) {
  if (!valor) return "—";
  return valor.slice(0, 16).replace("T", " ");
}

/** Cuánto del umbral crítico lleva consumido la métrica, para la barra de progreso. */
function avance(c: Chequeo) {
  if (!isFinite(c.umbralCritico) || c.umbralCritico <= 0) return 0;
  return Math.min(100, (c.valor / c.umbralCritico) * 100);
}

function duracion(desde: string, hasta: string | null) {
  const fin = hasta ? new Date(hasta).getTime() : Date.now();
  const min = Math.max(0, Math.round((fin - new Date(desde).getTime()) / 60000));
  if (min < 60) return `${min} min`;
  return `${Math.floor(min / 60)} h ${min % 60} min`;
}

export function MonitoreoView() {
  const [estado, setEstado] = useState<EstadoMonitoreo | null>(null);
  const [indicadores, setIndicadores] = useState<IndicadoresServicio | null>(null);
  const [eventos, setEventos] = useState<EventoMonitoreo[]>([]);
  const [cargando, setCargando] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [actualizado, setActualizado] = useState<Date | null>(null);

  const cargar = useCallback(async () => {
    try {
      const [e, i, h] = await Promise.all([
        monitoreoApi.estado(),
        monitoreoApi.indicadores(),
        monitoreoApi.eventos(),
      ]);
      setEstado(e);
      setIndicadores(i);
      setEventos(h);
      setActualizado(new Date());
      setError(null);
    } catch {
      setError("No se pudo leer el estado del servicio.");
    } finally {
      setCargando(false);
    }
  }, []);

  useEffect(() => {
    cargar();
    const id = setInterval(cargar, REFRESCO_MS);
    return () => clearInterval(id);
  }, [cargar]);

  const general = estado?.estadoGeneral ?? "NORMAL";

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-[11px] text-slate-500 font-bold uppercase tracking-[0.12em]">
            Administración › Monitoreo
          </p>
          <h1 className="text-slate-900 mt-0.5">Monitoreo del servicio</h1>
          <p className="text-slate-600 text-[13px] mt-0.5">
            Salud técnica del sistema. Cada métrica se compara con su umbral y, al cruzarlo, se
            abre un evento que queda registrado hasta que el servicio se recupera.
          </p>
        </div>
        <div className="flex items-center gap-2">
          {actualizado && (
            <span className="text-[12px] text-slate-500">
              Actualizado {actualizado.toLocaleTimeString("es-PE", { hour: "2-digit", minute: "2-digit", second: "2-digit" })}
            </span>
          )}
          <button
            onClick={cargar}
            title="Actualizar ahora"
            className="bg-white border border-[#EFE6D6] text-slate-700 p-2 rounded-xl hover:bg-slate-50"
          >
            <RefreshCw size={15} />
          </button>
        </div>
      </div>

      {error && <AlertBanner type="error" message={error} />}

      {cargando ? (
        <LoadingState />
      ) : (
        <>
          <div
            className={`rounded-2xl border px-4 py-4 flex items-center gap-3 ${
              general === "NORMAL"
                ? "bg-emerald-50 border-emerald-300"
                : general === "ADVERTENCIA"
                ? "bg-amber-50 border-amber-300"
                : "bg-red-50 border-red-300"
            }`}
          >
            {general === "NORMAL" ? (
              <CheckCircle2 size={22} className="text-emerald-700" />
            ) : (
              <AlertTriangle size={22} className={COLOR[general].texto} />
            )}
            <div>
              <p className={`font-bold ${COLOR[general].texto}`}>{TITULAR[general]}</p>
              <p className="text-[13px] text-slate-700">
                {estado && estado.eventosAbiertos.length > 0
                  ? `${estado.eventosAbiertos.length} evento(s) abierto(s) sin resolver.`
                  : "Ninguna métrica por encima de su umbral."}
              </p>
            </div>
          </div>

          {indicadores && (
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
              <KpiCard
                title="Disponibilidad"
                value={`${indicadores.disponibilidadPorcentaje}%`}
                subtitle={`Últimos ${indicadores.ventanaDias} días · ${indicadores.minutosIndisponible} min caído`}
                icon={<Gauge size={18} />}
                color={indicadores.disponibilidadPorcentaje >= 99 ? "emerald" : "amber"}
              />
              <KpiCard
                title="MTTD"
                value={indicadores.mttdMinutos === null ? "Sin datos" : `${indicadores.mttdMinutos} min`}
                subtitle="Tiempo medio en detectar"
                icon={<Activity size={18} />}
                color="blue"
              />
              <KpiCard
                title="MTTR"
                value={indicadores.mttrMinutos === null ? "Sin datos" : `${indicadores.mttrMinutos} min`}
                subtitle="Tiempo medio en recuperar"
                icon={<RefreshCw size={18} />}
                color="blue"
              />
              <KpiCard
                title="Eventos"
                value={indicadores.totalEventos}
                subtitle={`${indicadores.eventosCriticos} críticos · ${indicadores.eventosAbiertos} abiertos`}
                icon={<History size={18} />}
                color={indicadores.eventosAbiertos > 0 ? "red" : "slate"}
              />
            </div>
          )}

          <div className="bg-white rounded-2xl border border-[#EFE6D6] overflow-hidden">
            <div className="px-4 py-3 border-b border-[#EFE6D6]">
              <h2 className="font-bold text-slate-800 text-[14px]">Métricas vigiladas</h2>
            </div>
            <div className="divide-y divide-[#F3ECDF]">
              {(estado?.chequeos ?? []).map((c) => {
                const informativa = !isFinite(c.umbralCritico) || c.umbralCritico > 1e12;
                return (
                  <div key={c.clave} className="px-4 py-3">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="flex items-center gap-2 flex-wrap">
                          <span className="font-semibold text-slate-900">{c.nombre}</span>
                          {informativa ? (
                            <span className="text-[11px] px-1.5 py-0.5 rounded font-bold bg-slate-100 text-slate-600">
                              INFORMATIVA
                            </span>
                          ) : (
                            <span className={`text-[11px] px-1.5 py-0.5 rounded font-bold ${COLOR[c.estado].chip}`}>
                              {c.estado}
                            </span>
                          )}
                        </div>
                        <p className="text-[12px] text-slate-600 mt-0.5">{c.descripcion}</p>
                        <p className="text-[12px] text-slate-500 mt-0.5">{c.detalle}</p>
                      </div>
                      <div className="text-right shrink-0">
                        <p className="text-[20px] font-bold text-slate-900 tabular-nums leading-tight">
                          {c.valor}
                          <span className="text-[12px] font-semibold text-slate-500 ml-1">{c.unidad}</span>
                        </p>
                        {!informativa && (
                          <p className="text-[11px] text-slate-500">
                            avisa {c.umbralAdvertencia} · crítico {c.umbralCritico}
                          </p>
                        )}
                      </div>
                    </div>

                    {!informativa && (
                      <>
                        <div className="h-1.5 bg-slate-100 rounded-full mt-2 overflow-hidden">
                          <div
                            className={`h-full rounded-full ${COLOR[c.estado].barra}`}
                            style={{ width: `${avance(c)}%` }}
                          />
                        </div>
                        {c.estado !== "NORMAL" && (
                          <p className="text-[12px] text-slate-700 mt-2 bg-slate-50 rounded-lg px-2 py-1.5">
                            <strong>Qué hacer:</strong> {c.accion}
                          </p>
                        )}
                      </>
                    )}
                  </div>
                );
              })}
            </div>
          </div>

          <div className="bg-white rounded-2xl border border-[#EFE6D6] overflow-hidden">
            <div className="px-4 py-3 border-b border-[#EFE6D6] flex items-center gap-2">
              <History size={15} className="text-slate-500" />
              <h2 className="font-bold text-slate-800 text-[14px]">Historial de eventos</h2>
            </div>
            {eventos.length === 0 ? (
              <p className="px-4 py-8 text-center text-slate-500 text-[13px]">
                Todavía no se ha registrado ningún evento. Los indicadores se calcularán en cuanto
                ocurra el primero.
              </p>
            ) : (
              <table className="w-full text-left text-[13px] border-collapse">
                <thead>
                  <tr className="bg-slate-50 border-b border-[#EFE6D6] text-[11px] text-slate-600 font-bold uppercase">
                    <th className="px-4 py-2">Métrica</th>
                    <th className="px-4 py-2">Severidad</th>
                    <th className="px-4 py-2">Detectado</th>
                    <th className="px-4 py-2">Resuelto</th>
                    <th className="px-4 py-2">Duración</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#F3ECDF]">
                  {eventos.map((e) => (
                    <tr key={e.idEvento} className="hover:bg-slate-50">
                      <td className="px-4 py-2">
                        <p className="font-semibold text-slate-800">{e.metrica}</p>
                        <p className="text-[12px] text-slate-500">{e.mensaje}</p>
                      </td>
                      <td className="px-4 py-2">
                        <span
                          className={`text-[11px] px-1.5 py-0.5 rounded font-bold ${
                            COLOR[e.severidad as EstadoChequeo].chip
                          }`}
                        >
                          {e.severidad}
                        </span>
                      </td>
                      <td className="px-4 py-2 text-slate-600">{fecha(e.detectadoEn)}</td>
                      <td className="px-4 py-2 text-slate-600">
                        {e.resueltoEn ? (
                          fecha(e.resueltoEn)
                        ) : (
                          <span className="text-red-700 font-semibold">Abierto</span>
                        )}
                      </td>
                      <td className="px-4 py-2 text-slate-600">{duracion(e.detectadoEn, e.resueltoEn)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        </>
      )}
    </div>
  );
}

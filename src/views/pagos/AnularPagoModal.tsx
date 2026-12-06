import { useState } from "react";
import { FormField, FormModal, Textarea } from "../../components/ui";
import { pagosApi } from "../../api/pagos";
import { mensajeDeError } from "../../api/errores";
import { ETIQUETA } from "../reportes/formatos";

const soles = (n: number) => `S/ ${Number(n ?? 0).toFixed(2)}`;

export interface PagoAAnular {
  idPago: number;
  monto: number;
  metodoPago: string;
  concepto: string;
}

/**
 * Corrige un cobro mal registrado. Lo ejecuta el administrador, no el cajero que se equivoco:
 * asi la constancia no dice que lo corrigio quien fallo. El servidor lo niega si el turno de caja
 * ya cerro o si la estadia ya hizo el check-out.
 */
export function AnularPagoModal({ pago, onCerrar, onHecho, onError }: {
  pago: PagoAAnular;
  onCerrar: () => void;
  onHecho: () => void;
  onError: (mensaje: string) => void;
}) {
  const [motivo, setMotivo] = useState("");
  const [guardando, setGuardando] = useState(false);

  const confirmar = async () => {
    if (!motivo.trim()) {
      onError("Explica por qué se anula el pago.");
      return;
    }
    setGuardando(true);
    try {
      await pagosApi.anular(pago.idPago, motivo.trim());
      onHecho();
    } catch (e) {
      onError(mensajeDeError(e, "No se pudo anular el pago."));
    } finally {
      setGuardando(false);
    }
  };

  return (
    <FormModal open title="Anular pago"
      subtitle={`${soles(pago.monto)} — ${ETIQUETA[pago.metodoPago] ?? pago.metodoPago} · ${pago.concepto?.replace(/_/g, " ")}`}
      submitLabel="Anular pago" loading={guardando} onClose={onCerrar} onSubmit={confirmar} size="sm">
      <FormField label="Motivo" required>
        <Textarea rows={2} value={motivo} onChange={(e) => setMotivo(e.target.value)} aria-label="Motivo de la anulación"
          placeholder="Ej.: se tecleó 150 donde eran 15; cobro duplicado" />
      </FormField>
      <p className="text-xs text-slate-500">
        El pago sale de la cuenta del huésped (el saldo vuelve a subir) y queda la constancia de cuánto era, quién lo
        registró, quién lo anuló y por qué. Solo se puede mientras el turno de caja siga abierto.
      </p>
    </FormModal>
  );
}

-- V37: mesa de ayuda interna -- solicitudes del PERSONAL que necesitan una autorizacion.
--
-- Que problema resuelve. Hasta aqui, cuando un cajero se equivocaba al registrar un cobro, el
-- camino era verbal: buscaba al administrador y se lo pedia de palabra. La correccion si queda
-- registrada (V36 deja la constancia en pago_anulado), pero la PETICION no: nada guardaba quien
-- la pidio, cuando, con que justificacion, ni cuanto tardo en atenderse. Sin eso no hay forma de
-- medir el servicio ni de auditar una peticion que nunca llego a ejecutarse.
--
-- Que NO es. Esto no sustituye a solicitud_servicio (V16), que es el canal del HUESPED, ni a la
-- mesa de ayuda de incidentes del servicio (GitHub Issues). La frontera es clara y a proposito:
--   - El huesped pide algo previsto del hotel  -> solicitud_servicio.
--   - Algo del sistema se rompe                -> incidente en GitHub Issues.
--   - Un trabajador pide permiso para una      -> AQUI.
--     operacion que su rol no le permite
--
-- Por que no se guarda aqui la operacion en si. Una solicitud aprobada NO ejecuta nada: el
-- administrador sigue anulando el pago por POST /api/v1/pagos/{id}/anular, con sus propias
-- guardas (turno abierto, estadia en curso). Esta tabla guarda la peticion y la decision; la
-- operacion vive donde siempre vivio. Si fuera al reves habria dos verdades sobre un mismo cobro.

CREATE TYPE tipo_solicitud_interna_enum AS ENUM (
    'CORRECCION_COBRO',      -- se registro un monto equivocado y hay que anular el pago
    'DEVOLUCION_DINERO',     -- reembolso al huesped (aun no implementado como operacion)
    'MERMA_INVENTARIO',      -- dar de baja producto roto o vencido
    'BLOQUEO_HABITACION',    -- sacar de servicio una habitacion por averia grave
    'ACCESO_O_PERMISO',      -- alta de usuario, cambio de rol, desbloqueo
    'OTRO'
);

CREATE TYPE estado_solicitud_interna_enum AS ENUM (
    'PENDIENTE',   -- registrada, esperando decision del administrador
    'APROBADA',    -- autorizada; falta ejecutar la operacion
    'RECHAZADA',   -- denegada, con motivo obligatorio
    'ATENDIDA',    -- aprobada Y ya ejecutada: el ciclo se cerro
    'CANCELADA'    -- la retiro quien la pidio, antes de que se decidiera
);

CREATE TYPE prioridad_solicitud_enum AS ENUM ('BAJA', 'MEDIA', 'ALTA');

CREATE TABLE solicitud_interna (
    id_solicitud_interna SERIAL PRIMARY KEY,
    tipo tipo_solicitud_interna_enum NOT NULL,
    prioridad prioridad_solicitud_enum NOT NULL DEFAULT 'MEDIA',
    asunto VARCHAR(120) NOT NULL,
    justificacion TEXT NOT NULL,
    -- A que se refiere, en texto: "Pago #4", "Habitacion 205", "Botella de pisco". No es una FK
    -- porque cada tipo apunta a una tabla distinta y una peticion puede nacer de algo que todavia
    -- no existe.
    referencia VARCHAR(80),
    monto NUMERIC(10,2) CHECK (monto IS NULL OR monto >= 0),
    estado estado_solicitud_interna_enum NOT NULL DEFAULT 'PENDIENTE',
    id_empleado_solicita INT NOT NULL REFERENCES empleado(id_empleado),
    id_empleado_resuelve INT REFERENCES empleado(id_empleado),
    comentario_resolucion VARCHAR(300),
    fecha_solicitud TIMESTAMP NOT NULL DEFAULT NOW(),
    fecha_resolucion TIMESTAMP,
    fecha_cierre TIMESTAMP,

    -- Lo decidido lleva SIEMPRE quien lo decidio y cuando. Es la linea que hace auditable la
    -- tabla: sin esto, un UPDATE descuidado podria dejar una solicitud aprobada por nadie.
    CONSTRAINT chk_solicitud_interna_resuelta CHECK (
        estado IN ('PENDIENTE', 'CANCELADA')
        OR (id_empleado_resuelve IS NOT NULL AND fecha_resolucion IS NOT NULL)
    ),
    -- Negar algo exige explicarlo.
    CONSTRAINT chk_solicitud_interna_rechazo CHECK (
        estado <> 'RECHAZADA' OR comentario_resolucion IS NOT NULL
    ),
    -- Nadie se autoriza a si mismo: es la segregacion de funciones que pide la practica.
    CONSTRAINT chk_solicitud_interna_no_autoaprueba CHECK (
        id_empleado_resuelve IS NULL OR id_empleado_resuelve <> id_empleado_solicita
    )
);

-- El codigo visible del ticket (MDA-000012). Columna generada: la calcula la base a partir del
-- id, asi que es unica por construccion y no hay que inventar un contador ni arriesgar que dos
-- peticiones simultaneas se lleven el mismo numero.
ALTER TABLE solicitud_interna
    ADD COLUMN codigo VARCHAR(16)
    GENERATED ALWAYS AS ('MDA-' || lpad(id_solicitud_interna::text, 6, '0')) STORED;

CREATE INDEX idx_solicitud_interna_estado ON solicitud_interna (estado, fecha_solicitud DESC);
CREATE INDEX idx_solicitud_interna_solicita ON solicitud_interna (id_empleado_solicita, fecha_solicitud DESC);

COMMENT ON TABLE solicitud_interna IS
    'Mesa de ayuda interna: peticiones del personal que requieren autorizacion del administrador. '
    'La operacion autorizada se ejecuta en su propio modulo, no aqui.';

-- V36: constancia de un pago anulado.
--
-- Por que: un pago mal registrado (el cajero teclea 150 donde eran 15) no se podia corregir de
-- ninguna forma. La tabla pago solo recibia INSERT: no habia UPDATE, ni DELETE, ni endpoint, ni
-- para el administrador. El descuadre aparecia al cerrar la caja y el admin lo resolvia en la
-- bitacora, pero eso cuadra el cajon, NO el folio del huesped: el cliente seguia con el monto
-- equivocado en su cuenta y en su comprobante.
--
-- Como: igual que consumo_anulado (V26). El pago se borra de la tabla pago --asi todas las sumas
-- del saldo dejan de contarlo sin tocar ni una consulta-- y aqui queda la constancia completa de
-- lo que era, en que turno entro, quien lo registro, quien lo anulo y por que.
--
-- El id_turno_caja se guarda a proposito: la anulacion solo se permite mientras ese turno sigue
-- ABIERTO, de modo que un arqueo ya cerrado nunca cambia por detras. Queda registrado para poder
-- demostrarlo despues.

CREATE TABLE pago_anulado (
    id_anulacion SERIAL PRIMARY KEY,
    id_pago_original INT NOT NULL,
    id_reserva INT REFERENCES reserva(id_reserva),
    id_estadia INT REFERENCES estadia(id_estadia),
    monto NUMERIC(10,2) NOT NULL,
    metodo_pago metodo_pago_enum NOT NULL,
    concepto concepto_pago_enum NOT NULL,
    num_transaccion_comprobante VARCHAR(100),
    fecha_pago_original TIMESTAMP,
    id_turno_caja INT REFERENCES turno_caja(id_turno_caja),
    id_empleado_registra INT REFERENCES empleado(id_empleado),
    id_empleado_anula INT REFERENCES empleado(id_empleado),
    motivo VARCHAR(200) NOT NULL,
    fecha_anulacion TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_pago_anulado_referencia CHECK (id_reserva IS NOT NULL OR id_estadia IS NOT NULL)
);

CREATE INDEX idx_pago_anulado_estadia ON pago_anulado (id_estadia, fecha_anulacion);
CREATE INDEX idx_pago_anulado_reserva ON pago_anulado (id_reserva, fecha_anulacion);
CREATE INDEX idx_pago_anulado_turno ON pago_anulado (id_turno_caja);

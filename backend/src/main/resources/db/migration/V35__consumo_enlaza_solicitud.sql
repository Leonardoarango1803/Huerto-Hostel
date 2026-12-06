-- V35: enlazar el consumo del folio con la solicitud del huesped que lo origino.
--
-- Por que: hasta ahora, cargar una solicitud cobrable al folio creaba un consumo suelto. Nada
-- guardaba que esa solicitud YA se habia cobrado, con dos consecuencias reales:
--
--   1. Se podia cargar dos veces la misma solicitud y cobrarle al huesped el mismo pedido dos
--      veces. No habia guarda ni en el codigo ni en la base.
--   2. El aviso del check-out contaba las solicitudes cobrables SIN ATENDER, que no es lo mismo
--      que SIN COBRAR. En cuanto alguien marcaba ATENDIDA, la solicitud desaparecia del aviso
--      aunque su monto nunca hubiera llegado al folio: justo el caso en que el hostel pierde
--      dinero sin enterarse. Ocurrio de verdad el 05/12/2026 con la solicitud 3 de la estadia 59
--      (Sandwich Mixto, 12.00): atendida, cobrable y nunca cargada.
--
-- El indice unico parcial es la parte importante: aunque alguien pulse el boton dos veces o
-- lleguen dos peticiones a la vez, la base impide el segundo cobro. La guarda del servicio da el
-- mensaje claro; esta la hace imposible.

ALTER TABLE consumo_estadia
    ADD COLUMN id_solicitud INT REFERENCES solicitud_servicio(id_solicitud);

CREATE UNIQUE INDEX uq_consumo_por_solicitud
    ON consumo_estadia(id_solicitud)
    WHERE id_solicitud IS NOT NULL;

COMMENT ON COLUMN consumo_estadia.id_solicitud IS
    'Solicitud del huesped que origino este consumo. NULL si se cargo directamente o por comanda.';

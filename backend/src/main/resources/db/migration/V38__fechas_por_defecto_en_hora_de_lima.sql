-- V38: que el DEFAULT de las fechas nuevas use la hora de Lima, no la del servidor.
--
-- El problema, visto en una prueba del 05/12/2026. El servidor de Postgres (Supabase) corre en
-- UTC, asi que NOW() devuelve 00:04 cuando en Lima son las 19:04. La aplicacion, en cambio,
-- escribe LocalDateTime.now(), que es hora de Lima, igual que todo lo demas del proyecto (los
-- @Scheduled llevan zone = "America/Lima"). Las columnas son TIMESTAMP sin zona, asi que nadie
-- convierte nada: se guarda el numero tal cual venga.
--
-- Mientras la aplicacion escriba siempre la fecha --que es lo que hace-- las dos tablas quedan
-- coherentes y el DEFAULT no llega a usarse. Pero en cuanto una fila entra por otro camino (una
-- semilla, un arreglo a mano, una carga masiva) se cuela cinco horas adelantada. En
-- solicitud_interna eso no es cosmetico: el indicador de tiempo medio de respuesta resta dos
-- fechas, y con una fila asi dio -299.3 minutos. Un promedio negativo.
--
-- La red de seguridad se queda, pero midiendo el mismo reloj que la aplicacion.
--
-- Nota: las tablas anteriores (pago, consumo_estadia, solicitud_servicio, turno_caja...) tienen
-- el mismo DEFAULT NOW() y por tanto la misma trampa. No se tocan aqui a proposito: son tablas
-- con datos reales y el cambio merece decidirse aparte, no colarse en esta migracion.

ALTER TABLE solicitud_interna
    ALTER COLUMN fecha_solicitud SET DEFAULT (NOW() AT TIME ZONE 'America/Lima');

ALTER TABLE pago_anulado
    ALTER COLUMN fecha_anulacion SET DEFAULT (NOW() AT TIME ZONE 'America/Lima');

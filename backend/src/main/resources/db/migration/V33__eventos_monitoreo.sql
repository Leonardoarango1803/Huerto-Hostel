-- V33: Eventos de monitoreo del servicio (Lab 15 - Monitoreo y Gestion de Eventos).
--
-- Cada fila es un evento abierto cuando una metrica cruzo su umbral y cerrado cuando volvio
-- a la normalidad. Guardar el historial es lo que permite calcular indicadores REALES en vez
-- de estimados: MTTD (deteccion), MTTR (recuperacion) y disponibilidad del servicio.
--
-- inicio_estimado = momento de la revision ANTERIOR. La falla ocurrio en algun punto entre esa
-- revision y la que la detecto; tomar el extremo pesimista evita inflar la calidad del MTTD.

CREATE TYPE severidad_evento_enum AS ENUM ('ADVERTENCIA', 'CRITICO');

CREATE TABLE evento_monitoreo (
    id_evento SERIAL PRIMARY KEY,
    metrica VARCHAR(40) NOT NULL,
    severidad severidad_evento_enum NOT NULL,
    valor NUMERIC(12,2),
    umbral NUMERIC(12,2),
    mensaje VARCHAR(300) NOT NULL,
    inicio_estimado TIMESTAMP NOT NULL,
    detectado_en TIMESTAMP NOT NULL,
    resuelto_en TIMESTAMP,
    CONSTRAINT chk_evento_monitoreo_fechas CHECK (resuelto_en IS NULL OR resuelto_en >= detectado_en)
);

-- Buscar el evento abierto de una metrica es la consulta de cada revision.
CREATE INDEX idx_evento_monitoreo_abierto ON evento_monitoreo(metrica, resuelto_en);
CREATE INDEX idx_evento_monitoreo_fecha ON evento_monitoreo(detectado_en DESC);

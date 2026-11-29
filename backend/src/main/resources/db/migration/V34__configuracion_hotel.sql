-- V34: Datos del hotel editables desde el portal.
--
-- Antes vivian como variables de entorno (app.hotel.*), de modo que corregir un telefono exigia
-- entrar a Render y volver a desplegar. El RUC o la direccion de un hostel son informacion del
-- negocio, no configuracion de despliegue: su sitio es la base de datos.
--
-- Fila unica: el CHECK sobre id_configuracion impide que alguien inserte una segunda.

CREATE TABLE configuracion_hotel (
    id_configuracion SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id_configuracion = 1),
    nombre VARCHAR(100) NOT NULL,
    ruc VARCHAR(11),
    direccion VARCHAR(150),
    telefono VARCHAR(20),
    correo VARCHAR(100),
    mensaje_pie VARCHAR(150),
    fecha_actualizacion TIMESTAMP NOT NULL DEFAULT NOW()
);

-- Se siembra con los mismos valores por defecto que tenia el codigo, para que el comprobante
-- siga saliendo igual hasta que alguien complete los datos desde Configuracion.
INSERT INTO configuracion_hotel (id_configuracion, nombre, mensaje_pie)
VALUES (1, 'El Huerto Hostel', 'Gracias por su visita');

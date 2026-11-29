-- V32: Recuperar la contrasena por correo (huespedes del portal).
-- Se guarda solo el HASH SHA-256 del token que viaja en el enlace: quien lea la base no puede usar un enlace vigente.
-- Un enlace vale 30 minutos y un solo uso; pedir otro anula los anteriores (usado_en se llena sin cambiar la clave).

CREATE TABLE token_recuperacion (
    id_token     SERIAL PRIMARY KEY,
    id_usuario   INT NOT NULL REFERENCES usuario(id_usuario) ON DELETE CASCADE,
    token_hash   VARCHAR(64) NOT NULL UNIQUE,
    creado_en    TIMESTAMP NOT NULL,
    expira_en    TIMESTAMP NOT NULL,
    usado_en     TIMESTAMP,
    ip           VARCHAR(64)
);

CREATE INDEX ix_token_recuperacion_usuario ON token_recuperacion (id_usuario) WHERE usado_en IS NULL;

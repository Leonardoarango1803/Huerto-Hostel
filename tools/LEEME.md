# Herramientas de respaldo

`Respaldo.java` genera un respaldo de los **datos** del hostel en sentencias `INSERT`, y
`ProbarRespaldo.java` comprueba que ese archivo restaura de verdad.

El **esquema** no se respalda: lo reconstruyen las migraciones Flyway `V1`–`V33`.

## Por qué no se usa `pg_dump` ni la CLI de Supabase

En el equipo de desarrollo no hay `pg_dump` ni `psql`, y `npx supabase db dump` **exige Docker**
(falla con `DockerRunError` si no está corriendo). Estas dos herramientas solo necesitan Java y el
driver JDBC de PostgreSQL, que ya están instalados porque el backend los usa.

Si en el futuro se instala `pg_dump`, es preferible: maneja casos que esto no cubre (tipos
binarios, vistas materializadas). Para este esquema y este volumen, el respaldo en `INSERT` es
suficiente y tiene una ventaja: se puede pegar en el editor SQL de Supabase sin instalar nada.

## Uso

Desde `backend/`, con Git Bash:

```bash
DRIVER=$(find "$HOME/.m2/repository/org/postgresql/postgresql" -name "postgresql-*.jar" \
  ! -name "*sources*" ! -name "*javadoc*" | head -1)
set -a && . ./.env && set +a

# 1) Generar el respaldo (fuera del repositorio)
java -cp "$DRIVER" ../tools/Respaldo.java \
  "C:/Users/leonardo/Documents/Integrador2/respaldos-huerto-hostel/respaldo-$(date +%F).sql"

# 2) Comprobar que restaura (lo aplica y deshace: no toca produccion)
java -cp "$DRIVER" ../tools/ProbarRespaldo.java \
  "C:/Users/leonardo/Documents/Integrador2/respaldos-huerto-hostel/respaldo-$(date +%F).sql"
```

## Avisos

- El archivo generado **contiene datos personales de huéspedes**. Guárdalo fuera del repositorio
  y no lo compartas por canales públicos. `.gitignore` ya bloquea `respaldo-*.sql`, `backups/`,
  `*.sql.backup` y `*.dump` por si acaso.
- Una copia que vive solo en la misma cuenta de Supabase no es un respaldo: al borrar un proyecto
  se borran también sus copias. Súbela a un almacenamiento aparte.
- `ProbarRespaldo` ejecuta el vaciado y la carga dentro de una transacción y hace `ROLLBACK`. Es
  seguro, pero conviene correrlo cuando el sistema no esté en uso.

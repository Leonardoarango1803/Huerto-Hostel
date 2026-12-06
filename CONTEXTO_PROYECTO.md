# El Huerto Hostel — PMS

**Sistema de gestión hotelera académico** — Integrador II, Universidad Tecnológica del Perú (UTP)

Propósito: administrar el ciclo operativo completo de un hostel — reservas, check-in, estadías, consumos de productos, pagos parciales y check-out — con control de acceso por rol (ADMINISTRADOR / RECEPCIONISTA).

---

## Stack técnico

### Backend
| Componente | Tecnología |
|---|---|
| Framework | Spring Boot 3.3.5 |
| Lenguaje | Java 25 (configurado en pom.xml) |
| Build | Maven 3 |
| ORM | Spring Data JPA / Hibernate 6 |
| Seguridad | Spring Security 6 + JWT (jjwt 0.12.6) |
| Hashing | BCrypt factor 12 |
| Migraciones | Flyway (flyway-core + flyway-database-postgresql) |
| Documentación API | springdoc-openapi 2.6.0 (Swagger UI) |
| Driver BD | org.postgresql |

### Frontend
| Componente | Tecnología |
|---|---|
| Framework | React 19 |
| Lenguaje | TypeScript |
| Bundler | Vite |
| Estilos | Tailwind CSS |
| Router | React Router DOM 7 |
| HTTP | Axios con interceptores JWT |

### Base de datos
| Item | Valor |
|---|---|
| Motor | PostgreSQL 17.11 |
| Host | Supabase (pooler) |
| Endpoint | `aws-1-sa-east-1.pooler.supabase.com:5432` |
| Base de datos | `postgres` |
| Usuario | en `backend/.env` (no versionado) |

### Arquitectura de capas

```
[React SPA — Vite/TS]
       |
   Axios + interceptor JWT (Bearer token)
       |
[Spring Boot REST API — puerto 8091]
   └── SecurityConfig (STATELESS, CORS)
   └── JwtAuthFilter (OncePerRequestFilter)
   └── @RestController → @Service → JpaRepository
       |
[PostgreSQL — Supabase]
   └── Esquema aplicado por Flyway (V1-V7)
```

---

## Estructura del repositorio

```
Huerto-Hostel/          ← raíz del monorepo (frontend)
├── src/                ← código fuente React
│   ├── api/            ← axiosConfig.ts (interceptores JWT) + un módulo por área
│   ├── auth/           ← permisos.ts (qué módulo ve cada rol; fuente única)
│   ├── context/        ← AuthContext.tsx (sesión), CajaContext.tsx
│   ├── components/
│   │   ├── ui/         ← Button, FormModal, KpiCard, AlertBanner, ...
│   │   ├── layout/     ← Sidebar (menú por rol), LogoHuerto
│   │   └── ProtectedRoute.tsx
│   └── views/          ← 22 vistas del portal administrativo
│       └── web/        ← web pública y portal del huésped
├── backend/            ← proyecto Spring Boot (Maven)
│   ├── pom.xml
│   └── src/
│       ├── main/java/pe/edu/utp/huertohostel/
│       │   ├── config/        ← SecurityConfig, CorsConfig, RelojConfig
│       │   ├── security/      ← JwtService, JwtAuthFilter, Roles (matriz de accesos)
│       │   ├── entity/        ← 31 @Entity + enums
│       │   ├── repository/    ← JpaRepository por entidad
│       │   ├── service/       ← 35 servicios de negocio
│       │   ├── controller/    ← 29 @RestController
│       │   ├── dto/
│       │   └── exception/     ← GlobalExceptionHandler
│       ├── test/              ← 31 clases, 424 pruebas
│       └── main/resources/
│           ├── application.yml
│           └── db/migration/  ← V1 … V38
├── docs/               ← anexos del informe (monitoreo, continuidad, incidentes, gestión)
├── tools/              ← Respaldo.java y ProbarRespaldo.java
├── .github/workflows/  ← ci.yml (pruebas backend + build frontend)
├── CONTEXTO_PROYECTO.md
├── render.yaml         ← despliegue del backend en Render (Docker)
├── vercel.json         ← SPA routing + CSP
├── package.json
├── vite.config.ts
└── tsconfig.json
```

---

## Esquema de base de datos — 34 tablas

> El núcleo son las 17 tablas de `V2`, descritas abajo. Desde entonces se añadieron 17 más
> (comandas, inventario, limpieza, incidencias, caja, solicitudes, auditoría, monitoreo,
> anulación de pagos, mesa de ayuda interna…) mediante las migraciones `V10`–`V38`. Regla en vigor: **los cambios son aditivos**, no se renombran ni se
> eliminan las tablas existentes.

### ENUMs PostgreSQL nativos (V1__create_enums.sql)

| Tipo | Valores |
|---|---|
| `tipo_usuario_enum` | EMPLEADO, CLIENTE |
| `estado_operativo_hab_enum` | DISPONIBLE, OCUPADA, PENDIENTE_LIMPIEZA, EN_LIMPIEZA, MANTENIMIENTO |
| `canal_reserva_enum` | ONLINE, PRESENCIAL |
| `estado_reserva_enum` | PENDIENTE_ADELANTO, CONFIRMADA, CANCELADA, COMPLETADA |
| `estado_estadia_enum` | EN_CURSO, FINALIZADA |
| `unidad_medida_enum` | GR, ML, UND |
| `categoria_producto_enum` | COCINA, BAR, DIRECTO |
| `area_destino_enum` | COCINA, BAR |
| `estado_comanda_enum` | PENDIENTE, EN_PREPARACION, PREPARADA, ENTREGADA, CANCELADA |
| `metodo_pago_enum` | EFECTIVO, TARJETA_POS, PASARELA_ONLINE, TRANSFERENCIA |
| `concepto_pago_enum` | ADELANTO_RESERVA, PAGO_PARCIAL_ESTADIA, LIQUIDACION_CHECKOUT |
| `estado_equipaje_enum` | PENDIENTE, ASIGNADA, EN_ATENCION, ATENDIDA, CANCELADA |

### Tablas por grupo de dependencia (V2__create_schema.sql)

```
Grupo A — Sin dependencias:
  rol, area, turno, cliente, tipo_habitacion

Grupo B — Dependen de A:
  empleado (→ rol, area, turno)
  habitacion (→ tipo_habitacion)
  insumo, producto

Grupo C — Dependen de B:
  usuario (→ empleado | cliente, constraint exclusivo)
  receta_detalle (→ producto, insumo, PK compuesta)
  reserva (→ cliente, habitacion)

Grupo D — Dependen de C:
  estadia (→ reserva 1:1 UNIQUE, habitacion)

Grupo E — Dependen de D:
  comanda (→ estadia, empleado)
  solicitud_equipaje (→ estadia, empleado)
  consumo_estadia (→ estadia, comanda, producto)
  pago (→ reserva?, estadia?, empleado — al menos uno de los dos)
```

**Nota clave sobre `usuario`:** el sistema soporta dos tipos de usuario con constraint exclusivo:
- `EMPLEADO`: `id_empleado IS NOT NULL AND id_cliente IS NULL`
- `CLIENTE`: `id_cliente IS NOT NULL AND id_empleado IS NULL`

**Nota clave sobre `pago`:** es inmutable. Solo se insertan pagos; errores se corrigen con un pago de ajuste. Puede referenciar `id_reserva` (adelantos pre check-in) y/o `id_estadia` (pagos durante estadía o al checkout).

---

## Migraciones Flyway

| Script | Descripción |
|---|---|
| `V1__create_enums.sql` | 12 tipos ENUM nativos de PostgreSQL |
| `V2__create_schema.sql` | 17 tablas con FKs, constraints y checks |
| `V3__seed_catalogos.sql` | Roles (ADMINISTRADOR, RECEPCIONISTA), áreas, turnos (Mañana/Tarde/Noche) |
| `V4__seed_admin.sql` | Empleado administrador + usuario `admin` con hash BCrypt |
| `V5__seed_habitaciones.sql` | Tipos de habitación + habitaciones de ejemplo por piso |
| `V6__seed_productos.sql` | Catálogo: productos de cocina, bar y venta directa |
| `V7__fix_seeds.sql` | Corrige hash BCrypt del admin + inserta usuario `recep1` (con guardas NOT EXISTS) |

### V8 en adelante

| Script | Descripción |
|---|---|
| `V8` | add reservado estado hab |
| `V9` | add en curso to estado reserva enum |
| `V10` | add venta directa area destino |
| `V11` | create detalle comanda |
| `V12` | create movimiento inventario |
| `V13` | create tarea limpieza |
| `V14` | create incidencia mantenimiento |
| `V15` | create turno caja |
| `V16` | create solicitud servicio |
| `V17` | turno caja unico |
| `V18` | inventario completo |
| `V19` | reportes tiempos e indices |
| `V20` | caja cierre guiado |
| `V21` | caja arqueo parcial |
| `V22` | usuarios acceso y auditoria |
| `V23` | renombrar turno manana |
| `V24` | tarea limpieza post mantenimiento |
| `V25` | incidencias bloqueo estados tipos |
| `V26` | consumos control y anulacion |
| `V27` | checkout devolucion y salida forzada |
| `V28` | acceso google y origen cliente |
| `V29` | reserva sin cruce de fechas |
| `V30` | documento cliente hasta primera reserva |
| `V31` | metodo pago yape plin |
| `V32` | token recuperacion clave |
| `V33` | eventos monitoreo |
| `V34` | configuracion hotel |
| `V35` | consumo enlaza solicitud |
| `V36` | pago anulado |
| `V37` | mesa de ayuda |
| `V38` | fechas por defecto en hora de lima |

> Las migraciones aplicadas **no deben modificarse**. Si se requieren cambios, crear el siguiente
> script (`V39__...`). Un tipo ENUM se amplía en su **propia** migración, separada de cualquier uso
> del valor nuevo: PostgreSQL no permite usarlo en la misma transacción que lo creó.

---

## Endpoints API

Base URL local: `http://localhost:8091/api/v1`

Swagger UI: `http://localhost:8091/swagger-ui/index.html`

### Autenticación

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| POST | `/auth/login` | Público | Retorna JWT. Body: `{"username":"...","password":"..."}` |

**Respuesta login:**
```json
{
  "token": "eyJ...",
  "username": "admin",
  "rol": "ADMINISTRADOR",
  "idUsuario": 1
}
```

### Habitaciones

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| GET | `/habitaciones` | ADMIN, RECEP, CLIENTE | Lista todas las habitaciones |
| GET | `/habitaciones/{id}` | ADMIN, RECEP, CLIENTE | Detalle de una habitación |
| PATCH | `/habitaciones/{id}/estado` | ADMIN, RECEP | Cambia estado operativo. Body: `{"estado":"DISPONIBLE"}` |
| GET | `/habitaciones/resumen` | ADMIN, RECEP | Conteo por estado operativo |

### Clientes (Huéspedes)

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| GET | `/clientes` | ADMIN, RECEP | Lista todos los clientes |
| GET | `/clientes/{id}` | ADMIN, RECEP | Detalle de un cliente |
| GET | `/clientes/buscar?documento=X` | ADMIN, RECEP | Busca cliente por número de documento |
| POST | `/clientes` | ADMIN, RECEP | Registra nuevo cliente |
| PUT | `/clientes/{id}` | ADMIN, RECEP | Actualiza datos del cliente |

### Reservas

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| GET | `/reservas` | ADMIN, RECEP | Lista todas las reservas |
| GET | `/reservas/{id}` | ADMIN, RECEP | Detalle de una reserva |
| POST | `/reservas` | ADMIN, RECEP | Registra nueva reserva |
| POST | `/reservas/{id}/checkin` | RECEP | Realiza check-in → crea estadia EN_CURSO |
| GET | `/reservas/{id}/pagos` | ADMIN, RECEP | Lista pagos asociados a una reserva |

### Estadías

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| GET | `/estadias` | ADMIN, RECEP | Lista estadías (filtrable: `?estado=EN_CURSO`) |
| GET | `/estadias/{id}` | ADMIN, RECEP | Detalle de una estadía |
| GET | `/estadias/{id}/consumos` | ADMIN, RECEP | Lista consumos de la estadía |
| POST | `/estadias/{id}/consumos` | RECEP | Registra consumo de producto |
| GET | `/estadias/{id}/saldo` | ADMIN, RECEP | Calcula saldo pendiente |
| POST | `/estadias/{id}/checkout` | RECEP | Realiza check-out (body opcional: pago de liquidación) |

**Fórmula de saldo:**
```
saldo = monto_alojamiento_total + SUM(consumos) − SUM(pagos vinculados a reserva o estadía)
```

### Pagos

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| POST | `/pagos` | RECEP | Registra pago presencial |

**Body ejemplo:**
```json
{
  "idReserva": 1,
  "idEstadia": 1,
  "monto": 150.00,
  "metodoPago": "EFECTIVO",
  "concepto": "PAGO_PARCIAL_ESTADIA",
  "numTransaccionComprobante": ""
}
```

### Productos

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| GET | `/productos` | ADMIN, RECEP, CLIENTE | Lista todos los productos activos |
| GET | `/productos/{id}` | ADMIN, RECEP, CLIENTE | Detalle de un producto |

### Dashboard

| Método | Endpoint | Rol | Descripción |
|---|---|---|---|
| GET | `/dashboard/resumen` | ADMIN | KPIs: habitaciones por estado, total reservas, total clientes |

---

## Rutas del frontend

Todas las vistas están conectadas a la API real. Qué módulo ve cada rol se decide en un único
sitio, `src/auth/permisos.ts`, que usan a la vez el menú, las rutas y los botones.

| Ruta | Vista | Quién entra |
|---|---|---|
| `/login` · `/ingresar` | LoginView · IngresarWeb | Público |
| `/dashboard` | DashboardView | Todo el personal (cada rol ve su panel) |
| `/reservas` · `/checkin` · `/checkout` | Reservas, CheckIn, Checkout | Recepción (el cajero consulta y cobra) |
| `/huespedes` · `/habitaciones` | Huespedes, Habitaciones | Recepción |
| `/consumos` · `/comandas` · `/solicitudes` | Consumos, Comandas (KDS), Solicitudes | Recepción, cocina, bar, housekeeping |
| `/caja` · `/pagos` | Caja, Pagos | Administrador, recepcionista, cajero |
| `/limpieza` · `/incidencias` | Limpieza, Incidencias | Housekeeping y recepción |
| `/inventario` | InventarioView | Administrador, cocina, bar (housekeeping ve solo sus insumos) |
| `/servicios` · `/usuarios` · `/turnos` · `/reportes` · `/configuracion` · `/monitoreo` | Administración | Administrador |
| `/portal` | PortalWeb | Huésped (CLIENTE) |
| `/` · `/hospedaje` · `/reservar` | Web pública | Público |

La autorización real la impone el backend (`@PreAuthorize` con las constantes de `security/Roles.java`),
y `MatrizPermisosTest` falla si un endpoint cambia de acceso —o aparece uno nuevo— sin actualizar la
matriz acordada. El frontend solo evita ofrecer botones que terminarían en 403.

---

## Seguridad JWT

| Parámetro | Valor |
|---|---|
| Algoritmo | HS256 |
| Expiración | 8 horas (28 800 000 ms) |
| Claims | `sub` (username), `rol`, `id_usuario` |
| Almacenamiento FE | `localStorage` |
| Header HTTP | `Authorization: Bearer <token>` |

El `JwtAuthFilter` valida el token en cada request, carga el `SecurityContext` y permite que `@PreAuthorize` evalúe el rol. Si el token expira o es inválido, Spring Security retorna 401 y el interceptor de Axios redirige a `/login`.

---

## Guía de desarrollo local

### Requisitos
- Java 21+ (o 25 si disponible)
- Maven 3.9+
- Node.js 20+
- npm

### Iniciar el backend

```bash
cd backend
mvn spring-boot:run
```

El backend arranca en `http://localhost:8091`. En el primer inicio, Flyway ejecuta V1-V7 automáticamente.

### Iniciar el frontend

```bash
npm install
npm run dev
```

El frontend arranca en `http://localhost:5173`.

### Variables de entorno

El backend no tiene credenciales por defecto. Para desarrollo local van en `backend/.env` (ignorado por git,
plantilla en `backend/.env.example`); en producción, en el dashboard de Render.

| Variable | Dónde | Notas |
|---|---|---|
| `DATABASE_URL` | Render / `backend/.env` | Sí |
| `DATABASE_USERNAME` | Render / `backend/.env` | Sí |
| `DATABASE_PASSWORD` | Render / `backend/.env` | Sí |
| `JWT_SECRET` | Render / `backend/.env` | Sí, 256 bits aleatorios |
| `DECOLECTA_API_KEY` | Render / `backend/.env` | Sí |
| `FRONTEND_URL` | Render | Sí en prod: las dos URLs de Vercel separadas por coma |
| `PORT` | Render lo asigna | Local: `8091` |
| `GOOGLE_CLIENT_ID` | Render / `backend/.env` | No: sin él, "Continuar con Google" queda apagado |
| `TURNSTILE_SECRET` | Render / `backend/.env` | No: sin ella, el captcha del personal queda apagado |
| `WEB_URL` | Render / `backend/.env` | Sí en prod: la URL de la web pública (base de los enlaces del correo) |
| `BREVO_API_KEY` | Render / `backend/.env` | No: sin ella no sale ningún correo (queda un WARN en el log) |
| `MAIL_FROM` | Render / `backend/.env` | Igual que la anterior: remitente verificado en Brevo |
| `MAIL_FROM_NAME` | `render.yaml` | Ya tiene valor fijo: `El Huerto Hostel` |

El frontend usa:

| Variable | Default |
|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8091` (configurable en `.env.local`) |
| `VITE_SITIO` | sin definir = web y admin juntos (solo para desarrollar). En Vercel: `web` o `admin` |
| `VITE_URL_WEB` | opcional: dirección de la web pública, para enlazarla desde el login del admin |
| `VITE_GOOGLE_CLIENT_ID` | solo web: el mismo ID de cliente de Google que `GOOGLE_CLIENT_ID` |
| `VITE_TURNSTILE_SITE_KEY` | web y admin: la clave PÚBLICA de Cloudflare Turnstile (la misma en los dos) |

---

## Usuarios de prueba

| Username | Rol |
|---|---|
| `admin` | ADMINISTRADOR |
| `recep1` | RECEPCIONISTA |

**Las contraseñas no se publican aquí.** Las de las migraciones `V4` y `V7` eran de ejemplo y ya
se cambiaron; pedírselas al responsable del proyecto. Este archivo está en GitHub: cualquier
credencial que se escriba aquí queda en el historial del repositorio aunque luego se borre.

Los hashes BCrypt (factor 12) están en V4 y V7. **No modificar las migraciones ya aplicadas.**

---

## Despliegue en producción

### Backend → Render (Docker)

El backend se construye con `backend/Dockerfile` (Maven + JRE 21), no con el runtime Java de Render.
Configuración del servicio (Settings → Build & Deploy):

- Runtime: **Docker**
- Root Directory: vacío (raíz del repo)
- Dockerfile Path: `./backend/Dockerfile`
- Docker Build Context Directory: `./backend`

`render.yaml` describe lo mismo para un Blueprint; si el servicio ya existe, se configura a mano.

Variables de entorno: las de la tabla de arriba, y `FRONTEND_URL` con las DOS direcciones de Vercel
separadas por coma, sin `/` al final (ej: `https://huerto-hostel.vercel.app,https://huerto-hostel-admin.vercel.app`).

### Frontend → Vercel: dos proyectos, un solo repositorio

El mismo repositorio se publica como dos sitios. Lo que cambia entre ellos es solo `VITE_SITIO`
(ver `src/sitio.ts`): cada uno se compila con sus pantallas y nada del otro.

| | Web pública | Portal administrativo |
|---|---|---|
| Proyecto de Vercel (ej.) | `huerto-hostel` | `huerto-hostel-admin` |
| Qué tiene | Inicio, habitaciones, reservar, "Mi cuenta" (portal del huésped) | Login del personal y los módulos |
| Quién entra | Visitantes y huéspedes | Solo el personal |
| `VITE_SITIO` | `web` | `admin` |
| `VITE_API_BASE_URL` | `https://<nombre>.onrender.com` | la misma |
| `VITE_URL_WEB` | — | opcional: la dirección de la web |
| `VITE_GOOGLE_CLIENT_ID` | el ID de cliente de Google | — |
| `VITE_TURNSTILE_SITE_KEY` | — | la clave pública de Turnstile |

Para cada proyecto: *Add New → Project*, importar el mismo repositorio, framework Vite, poner sus
variables (en *Production* y *Preview*) y desplegar. El proyecto que ya existe puede quedar como la web
pública: solo agrégale `VITE_SITIO=web` y vuelve a desplegar.

- La web no enlaza al admin: al personal se le pasa la dirección del portal directamente. El admin
  lleva `noindex` para que no aparezca en Google.
- `vercel.json` (compartido) trae el ruteo SPA y las cabeceras de seguridad. Su
  `Content-Security-Policy` solo deja llamar a `https://*.onrender.com`: si el backend se muda a otro
  dominio, agrégalo en `connect-src`.

### Acceso seguro (backend)

- Login con `sitio`: el admin rechaza cuentas de huésped y la web rechaza cuentas del personal (403).
- 5 intentos fallidos en 15 min bloquean la cuenta 15 min; 30 desde la misma IP bloquean esa IP (429).
  Restablecer la clave desbloquea la cuenta. Los bloqueos quedan en la bitácora de Usuarios.
- En el admin la sesión se cierra tras 30 min sin uso (salvo cocina y bar, que dejan su tablero de
  comandas a la vista). La sesión dura como máximo 8 h.

### Huéspedes: cuenta, reserva web y Google

- El huésped **no necesita que el admin lo registre**: su cuenta del portal se crea sola con su primera
  reserva web (paga el adelanto en el mismo paso). Recepción sigue pudiendo darle acceso desde Huéspedes
  → Portal (por ejemplo, a quien llegó sin reservar por la web).
- **Continuar con Google** (solo huéspedes, solo en la web): en el login entra si ya tiene cuenta
  (se liga por su correo); si no, la web le pide reservar y la cuenta nace con esa reserva, con su nombre y
  correo de Google y sin contraseña. El personal nunca entra con Google.
- En Huéspedes hay una sola lista con etiquetas **Origen** (Recepción / Web / Google) y **Cuenta web**,
  y un filtro por origen; en Reservas, un filtro por canal (En línea / Mostrador).

Para encender Google (gratis):
1. https://console.cloud.google.com → crear proyecto → *APIs y servicios → Pantalla de consentimiento
   OAuth* (tipo Externo, nombre "El Huerto Hostel", correo de soporte).
2. *Credenciales → Crear credenciales → ID de cliente de OAuth* → tipo **Aplicación web**. En
   *Orígenes autorizados de JavaScript*: la URL de la web en Vercel y `http://localhost:5173` (y 5175).
3. Copiar el ID (`...apps.googleusercontent.com`) en `GOOGLE_CLIENT_ID` (Render y `backend/.env`) y en
  `VITE_GOOGLE_CLIENT_ID` (proyecto web de Vercel y `.env.local`). No es secreto, pero sin los orígenes
  autorizados no funciona en otras webs.

- Con Google y sin cuenta, el login lleva a **/registro**: la persona completa su documento (Google no lo
  tiene) y queda con su cuenta y la sesión abierta, sin reservar todavía. También puede ir directo a reservar.
- En Google Cloud, los *Orígenes autorizados de JavaScript* deben incluir cada dirección desde la que se abre la
  web: `http://localhost`, `http://localhost:5173`, `http://localhost:5175` y la URL de Vercel. Si falta, la
  consola muestra *"The given origin is not allowed for the given client ID"* (el cambio tarda unos minutos).

### Desarrollo local: los dos sitios por separado

| Comando | Puerto | Qué abre |
|---|---|---|
| `npm run dev` | 5173 | Web y admin juntos (por eso el login muestra captcha **y** Google) |
| `npm run dev:web` | 5175 | Solo la web pública y el portal del huésped |
| `npm run dev:admin` | 5174 | Solo el portal administrativo |

Los tres usan tu `.env.development.local` (backend, Google y captcha). El backend debe aceptar esos
orígenes: `FRONTEND_URL=http://localhost:5173,http://localhost:5174,http://localhost:5175` en `backend/.env`.

### Captcha del personal (Cloudflare Turnstile)

- Se pide en el login del portal administrativo y para cualquier cuenta del personal (aunque intente
  entrar por la web). Los huéspedes no lo ven. Se suma al bloqueo por intentos fallidos.
- Si Cloudflare no responde, el login se deja pasar (queda un aviso en el log) para que recepción no se
  quede sin entrar; el bloqueo por intentos sigue activo.
- Para encenderlo: https://dash.cloudflare.com → *Turnstile → Add widget* (modo *Managed*), dominio del
  admin en Vercel y `localhost`. La **clave del sitio** va en `VITE_TURNSTILE_SITE_KEY` (Vercel admin) y la
  **clave secreta** en `TURNSTILE_SECRET` (Render y `backend/.env`). Nunca subas la secreta al repositorio.
- Claves de prueba de Cloudflare para desarrollar: sitio `1x00000000000000000000AA` y secreta
  `1x0000000000000000000000000000000AA` (siempre aprueban).
- `vercel.json` ya permite los scripts de Google (`accounts.google.com`) y de Cloudflare
  (`challenges.cloudflare.com`) en su Content-Security-Policy.

### Flyway en producción

Las migraciones V1-V7 se ejecutan automáticamente al iniciar Spring Boot. Verifica en los logs:
```
Successfully applied 7 migrations to schema "public"
```

---

## Componentes reutilizables (`src/components/ui/`)

Librería completa creada en 2026-10-07:

| Componente | Propósito |
|---|---|
| `Button.tsx` | Botones con variants (primary/secondary/danger/ghost/success), tamaños, loading |
| `Badge.tsx` | Badges de estado + helpers `estadoReservaToVariant`, `estadoHabToVariant`, `estadoEstadiaToVariant` |
| `SearchBar.tsx` | Input de búsqueda con ícono y botón limpiar |
| `FilterPills.tsx` | Pills de filtro activo/inactivo |
| `KpiCard.tsx` | Tarjetas de métricas con ícono y color |
| `LoadingState.tsx` | Skeleton loader animado |
| `EmptyState.tsx` | Estado vacío con acción opcional |
| `AlertBanner.tsx` | Mensajes success/error/warning/info descartables |
| `ConfirmModal.tsx` | Modal de confirmación para acciones destructivas |
| `FormModal.tsx` | Modal base con header/body/footer reutilizable |
| `FormField.tsx` | Label + Input/Select/Textarea con manejo de errores |
| `SaldoPanel.tsx` | Panel alojamiento + consumos − pagos = saldo |
| `index.ts` | Barrel export de todos los componentes |

## Módulos de API (`src/api/`)

| Archivo | Endpoints que encapsula |
|---|---|
| `axiosConfig.ts` | Instancia Axios + interceptores JWT |
| `types.ts` | Interfaces TypeScript: Cliente, Reserva, Estadia, Habitacion, etc. |
| `reservas.ts` | listar, obtener, crear, cambiarEstado, listarPagos |
| `clientes.ts` | listar, obtener, buscarPorDocumento, crear, actualizar, estadisticas |
| `estadias.ts` | listar, obtener, saldo, consumos, checkout, resumenCheckout |
| `habitaciones.ts` | listar (con ?estado=), obtener, cambiarEstado, resumen |
| `caja.ts` | estado, abrir, arqueo, cerrar, bitácora, historial · y `pasarelaApi` |
| `comandas.ts` · `inventario.ts` | Tablero KDS · insumos, recetas y movimientos |
| `limpieza.ts` · `incidencias.ts` · `equipaje.ts` | Operación de housekeeping y mantenimiento |
| `portal.ts` | Autoservicio del huésped y bandeja del personal |
| `publico.ts` | Web sin sesión: tipos, disponibilidad y reserva |
| `monitoreo.ts` | Estado del servicio, eventos e indicadores |
| `reportes.ts` · `usuarios.ts` · `turnos.ts` · `consumos.ts` · `comprobante.ts` · `recuperacion.ts` · `decolecta.ts` · `errores.ts` | Resto de módulos |

## Monitoreo del servicio

| Ruta | Acceso | Para qué |
|---|---|---|
| `GET /actuator/health` | **Público** | Salud resumida (`UP`/`DOWN`), sin detalles. La consulta el monitor externo de disponibilidad |
| `GET /actuator/metrics`, `/actuator/info` | ADMINISTRADOR | Métricas del proceso |
| `GET /api/v1/monitoreo/estado` | ADMINISTRADOR | Métricas con su umbral y estado (NORMAL / ADVERTENCIA / CRÍTICO) |
| `GET /api/v1/monitoreo/eventos` | ADMINISTRADOR | Historial de eventos abiertos y cerrados |
| `GET /api/v1/monitoreo/indicadores` | ADMINISTRADOR | Disponibilidad, MTTD y MTTR medidos |

`MonitoreoService` revisa cada 5 minutos (`app.monitoreo.revision-cron`) seis métricas —latencia de
la base, pool de Hikari, memoria, retraso del job de liberación, errores 5xx y tiempo encendido— y
**abre o cierra eventos solo** en la tabla `evento_monitoreo` (V33). Los umbrales se configuran con
variables `MON_*`. Panel en **Administración › Monitoreo** (`/monitoreo`).

---

## Documentación académica — fuera del repositorio

Los informes de los avances y los anexos del curso **no se versionan aquí**: este repositorio es
código. Viven en `../documentacion-avances/`, junto al repo:

```
Integrador2/
├── Huerto-Hostel/              ← este repositorio
├── documentacion-avances/      ← informes y anexos del curso
│   ├── SEgundo AVANCE/
│   ├── Tercer avance/
│   └── Entregables-Tercer-Avance/   ← planes de monitoreo, continuidad, incidentes y gestión
└── respaldos-huerto-hostel/    ← copias de la base (datos personales)
```

`.gitignore` bloquea `docs/` y cualquier carpeta cuyo nombre contenga «avance», para que no
vuelvan a entrar por descuido.

> `SEgundo AVANCE/` estuvo versionada entre el 3 y el 29 de noviembre: sigue en el **historial**
> de GitHub aunque ya no esté en el árbol de trabajo. Sacarla del historial exigiría reescribirlo
> y forzar el push; como son documentos del curso y no credenciales, se dejó así.

## Herramientas (`tools/`)

`Respaldo.java` genera el respaldo de datos en sentencias `INSERT` y `ProbarRespaldo.java` comprueba
que restaura (lo aplica dentro de una transacción y hace `ROLLBACK`). Ver `tools/LEEME.md`.

> `npx supabase db dump` **no sirve en este equipo**: la CLI ejecuta `pg_dump` dentro de un
> contenedor y falla si Docker no está corriendo. Tampoco hay `pg_dump` ni `psql` instalados.

**Los respaldos se guardan fuera del repositorio**: contienen datos personales de huéspedes.
`.gitignore` bloquea `respaldo-*.sql`, `backups/`, `*.sql.backup` y `*.dump` por si acaso.

---

## Trabajo pendiente

### Bloqueante para la demostración

| Tarea | Nota |
|---|---|
| Confirmar «Continuar con Google» en el sitio publicado | Si no aparece el boton o falla al pulsarlo, faltan los origenes autorizados en Google Cloud: el dominio de Vercel y `localhost:5173`/`:5175`. No se pudo verificar de forma automatica (Google tampoco se deja manejar por un navegador automatizado) |
| Entrar al sistema la semana previa | Supabase pausa el proyecto tras 7 dias sin actividad **en la base**. El workflow «Mantener activo» consulta cada 10 min de 07:00 a 00:00 un endpoint que toca la base, asi que esto esta cubierto de sobra |

### Verificado en producción el 01/12/2026

`BREVO_API_KEY`, `MAIL_FROM` y `WEB_URL` ya están cargadas en Render, y el circuito completo de
recuperar contraseña se probó de punta a punta: pedir el enlace, recibir el correo, cambiar la
contraseña y entrar con la nueva. También se comprobó que `/actuator/health` responde `UP` y es
público, y que monitoreo, configuración y `/actuator/metrics` devuelven 403 a quien no es
administrador.

Que el backend arranque con `ddl-auto: validate` prueba de paso que `V32`, `V33` y `V34` se
aplicaron bien: si una entidad no cuadrara con su tabla, el servicio no levantaría.

> Los datos del hotel (RUC, dirección, teléfono) **ya no son variables de entorno**: desde la
> migración `V34` viven en la tabla `configuracion_hotel` y se editan en **Administración →
> Configuración → Datos del hotel**. Falta cargar los reales: hoy están los valores sembrados.

### Operación y despliegue

| Tarea | Nota |
|---|---|
| ~~Buscar si hay OTRO servicio gratuito en el workspace de Render~~ **(resuelto el 01/12/2026)** | **Incidente confirmado: el backend estuvo caído del 25/11 al 01/12** (6 días) por agotarse las 750 horas gratuitas; el contador se reinicia el día 1. El workflow «Mantener activo» lo detectó: sus corridas del 29 y 30/11 fallaron en 154 s exactos (los 5 intentos de `curl` rebotaron al instante, que es lo que devuelve Render con el servicio suspendido) y la del 01/12 ya pasó. **Pero la cuenta no cuadra con un solo servicio:** del 1 al 25 de noviembre solo transcurren 576 horas de reloj, así que una instancia encendida 24/7 no puede gastar 750 h en ese plazo; harían falta ~1,3 instancias. Confirmado: había un segundo proyecto en el workspace y se eliminó el 01/12. Esquema definitivo desde el 02/12/2026: UptimeRobot **apagado** (su minimo de 5 min mantenia el servicio despierto 24/7) y el workflow «Mantener activo» cada 10 min **solo de 07:00 a 00:00** de Lima, mas cuatro comprobaciones diarias que avisan por correo. Consumo: 17 h/dia x 31 = ~527 h + ~11 h de vigilancia nocturna = **~540 h de 750 (72 %) como techo**. Medido el 02/12/2026: GitHub solo ejecuto 4 de las 12 corridas programadas entre el 29/11 y el 01/12, con retrasos de hasta 2 h, asi que el consumo real sera menor y la cobertura diurna tampoco esta garantizada. **Se acepta asi** (decision del 02/12/2026): el cupo no se vuelve a agotar, Supabase no se pausa y una caida se avisa por correo; algun arranque en frio de dia es un coste asumido. **No crear otro servicio gratuito en este workspace**: el margen ya no lo admite. Por lo mismo se dejo `healthCheckPath` comentado en `render.yaml` |
| Rehacer el cálculo de disponibilidad de noviembre | Con 6 días caídos de 30, la disponibilidad real del mes fue del **80 %**, no la que estime el Plan de Monitoreo. Conviene que el informe use el dato real y explique la causa |
| Subir el respaldo a un almacenamiento fuera de Supabase | Al borrar un proyecto, el proveedor elimina también sus copias |
| Restauración completa cronometrada en una base nueva | Es lo único que mide el RTO de verdad (Supabase Free permite 2 proyectos y se usa 1) |
| Separar la base de desarrollo de la de producción | Hoy comparten instancia: probar en local escribe en producción |

### Pendiente de decidir

| Tarea | Nota |
|---|---|
| Reservas por hora | No está en los 36 RF: es alcance nuevo. Si no entra, declararlo fuera de alcance en el informe |

### Documentación

Los cuatro anexos **no viven en el repositorio** (se excluyen a propósito, ver `.gitignore`), sino en
`Documents\Integrador2\documentacion-avances\Entregables-Tercer-Avance\`. Falta completar en ellos:
nombres de los responsables, capturas de pantalla y las preguntas de reflexión individuales.

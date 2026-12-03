# ADR-0010: Usuarios con JWT, donde cada persona solo ve y mueve lo suyo

- **Estado:** Aceptado
- **Fecha:** 2026-12-03

## Contexto

El criterio de la Fase 5 es "cualquier persona puede crear cuenta". Hoy:

- Todos usan el mismo `API_TOKEN`. Quien lo tiene ve y mueve todo (ADR-0008).
- Ni las cuentas ni los asientos tienen dueño.
- Las claves de idempotencia son globales y no vencen. El ADR-0008 pide hacerlas por usuario y decidir su expiración antes de abrir la aplicación.
- Producción tiene cuentas y asientos de prueba sin dueño, y los asientos no admiten cambios ni borrados.
- Render da 0,1 de CPU y bloquea los puertos SMTP 25, 465 y 587 (ADR-0005).

## Decisión

**Dueño.** Las cuentas y los asientos guardan `owner_id`.

- El dueño sale del token, nunca del JSON.
- Los puertos del libro piden un `OwnerId` al buscar.
- Un asiento solo puede usar cuentas de su dueño, y un reverso tiene el dueño del original. La base también lo exige.
- El dueño de una cuenta o de un asiento no cambia.
- Algo ajeno responde 404, igual que algo que no existe.

**Datos actuales.** La migración V4 los asigna a un usuario histórico bloqueado, sin contraseña válida. Usa `ADD COLUMN ... DEFAULT`, que no actualiza fila por fila ni dispara los *triggers*, y luego quita el valor por defecto.

**Claves de idempotencia.** Son únicas por `(owner_id, key)` y vencen a los 30 días. Al reclamar una clave se borran las vencidas de ese usuario, sin tareas programadas.

**Contraseñas.** Se guardan con bcrypt, costo 10. Deben tener al menos 12 caracteres y como máximo 72 bytes, que es el límite de bcrypt. El correo se guarda en minúsculas y es único. El inicio de sesión responde igual si falla el correo o la contraseña, y gasta un bcrypt en ambos casos.

**Sesiones.** Usaremos Spring Security, sin sesión en el servidor.

- *Access token:* JWT firmado con HS256, dura 15 minutos. El secreto llega en `JWT_SECRET`, de al menos 32 bytes. Sin él la aplicación no arranca.
- *Refresh token:* 256 bits aleatorios, dura 30 días. La base guarda solo su SHA-256.
- Cada renovación entrega un refresh nuevo e invalida el anterior. Si llega uno ya usado, se cierra toda esa sesión, porque pudo ser robado.

**Rutas nuevas.** Son públicas y no exigen `Idempotency-Key`:

| Ruta | Qué hace |
|---|---|
| `POST /api/v1/auth/register` | Crea el usuario |
| `POST /api/v1/auth/login` | Entrega los dos tokens |
| `POST /api/v1/auth/refresh` | Renueva los tokens |
| `POST /api/v1/auth/logout` | Cierra la sesión del refresh recibido |

**Límites.** Registro e inicio de sesión tienen un máximo de intentos, guardado en memoria. Al pasarlo responden 429. Se permiten 10 intentos de entrar por correo y 200 en total cada 15 minutos, y 20 registros por hora en total. No se usa la IP: detrás de un proxy, el cliente puede falsificarla.

**Salida de `API_TOKEN`.** `ApiTokenFilter` y la variable desaparecen. El resto de `/api/` exige el JWT.

## Alternativas consideradas

- **Dueño solo en la cuenta:** para autorizar un asiento habría que revisar las cuentas de todas sus líneas.
- **Revisar el dueño solo en los controladores:** un olvido expone datos ajenos.
- **Responder 403 a lo ajeno:** confirma que existe.
- **Argon2:** resiste mejor los ataques, pero gasta mucha memoria y el servicio solo tiene 512 MB.
- **Refresh también como JWT:** no se puede revocar sin guardarlo de todos modos.
- **RS256:** útil cuando otros servicios verifican tokens. Aquí solo hay uno.
- **Dejar `owner_id` vacío en los datos viejos:** todas las consultas tendrían que tratar ese caso.
- **Recrear la base:** pierde datos, y va contra la regla de no borrar el libro.

## Consecuencias

- No hay transferencias entre personas. Permitirlas exige otro ADR.
- Sin envío de correos no se verifica el correo ni se recupera una contraseña olvidada.
- Cerrar sesión no invalida el access token: sigue sirviendo hasta 15 minutos.
- bcrypt será lento con 0,1 de CPU. Hay que medirlo en Render.
- Los límites en memoria se reinician con el servicio.
- Alguien puede gastar a propósito los intentos de un correo, o los de todos, y bloquear la entrada unos minutos.
- Un reintento después de 30 días puede duplicar una operación.
- `JWT_SECRET` debe existir en Render **antes** de desplegar. Cambiarlo invalida los access tokens vigentes.
- El token actual deja de funcionar. Todavía no hay clientes que dependan de él.
- Los datos de prueba dejan de ser visibles en la API.

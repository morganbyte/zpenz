# ADR-0014: Página web con React y TypeScript en Render

- **Estado:** Aceptado
- **Fecha:** 2026-12-03

## Contexto

La Fase 9 pide una página en TypeScript, publicada y conectada a la API.

- Debe ser gratis y no cobrar por accidente (ADR-0005).
- Render publica gratis páginas formadas por archivos fijos. Comparten con la API los límites de tráfico y de minutos de compilación.
- La API acepta peticiones del navegador solo desde las direcciones autorizadas (CORS).
- La API entrega dos claves: una dura 15 minutos; la otra, 30 días, y sirve para renovar la sesión. Cada renovación cambia las dos. Usar dos veces la misma clave de renovación cierra la sesión.
- La API puede tardar 2 o 3 minutos en despertar.

## Decisión

**Herramientas.** React, TypeScript y Vite, en la carpeta `frontend/`.

**Publicación.** Un sitio estático en Render, definido en `render.yaml`. Se publica solo cuando el CI de `main` pasa.

**Pantallas.** Crear usuario, entrar, ver cuentas y saldos, crear una cuenta, ver sus movimientos, transferir, reversar y ver la actividad.

**API.** Los tipos se generan desde `docs/api/openapi.yaml`. El CI falla si están desactualizados.

**Dinero.** Los montos se manejan como texto, sin convertirlos a `number`.

**Repeticiones.** Si falla la conexión, se reintenta con la misma `Idempotency-Key`, para no duplicar una operación.

**Sesión.** La clave corta vive en memoria. La de renovación, en `sessionStorage`: se conserva al recargar y se borra al cerrar la pestaña. Solo hay una renovación a la vez.

**Seguridad.** La página envía una regla CSP que solo permite sus propios archivos y conectarse a la API. La API autoriza solo la dirección exacta de la página.

**Despertar.** Mientras la API arranca, la página lo explica y ofrece reintentar.

## Alternativas consideradas

- **Angular:** completo, pero más grande de lo que necesitan estas pantallas.
- **TypeScript sin React:** menos dependencias, pero más código propio para mantener la pantalla al día.
- **Servir la página desde Spring Boot:** evita CORS, pero la página también se dormiría.
- **Vercel o Cloudflare Pages:** exigen otra cuenta.
- **Clave de renovación en una cookie `HttpOnly`:** el código de la página no puede leerla, pero la API y la página están en sitios distintos. Los navegadores pueden bloquear esa cookie y habría que agregar protección CSRF.

## Consecuencias

- Si alguien logra ejecutar código en la página, podría leer las claves. La CSP y no usar HTML sin revisar reducen ese riesgo.
- Hay que entrar de nuevo al cerrar la pestaña.
- El CI necesita Node y tarda más.
- La página y la API comparten los límites de Render.
- La fase se cierra cuando una persona pueda crear un usuario, abrir una cuenta y transferir desde la página publicada.

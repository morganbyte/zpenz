# ADR-0013: Métricas enviadas por OTLP a Grafana Cloud

- **Estado:** Aceptado
- **Fecha:** 2026-12-03

## Contexto

La Fase 8 pide un panel de Grafana con datos reales de la aplicación. Debe ser gratis y no cobrar por accidente (ADR-0005).

- Render duerme la aplicación tras 15 minutos sin tráfico. Neon da 100 CU-hora al mes.
- Si alguien consulta la aplicación cada minuto, no se duerme. Mientras está despierta, Render revisa `/actuator/health`, que consulta la base. Con 0,25 CU, un mes de 744 horas gastaría unas 186 CU-hora: más que el cupo.
- Render borra el disco en cada reinicio, así que no sirve para guardar el historial.
- Según su página de precios, Grafana Cloud Free no pide tarjeta, permite 10 000 series al mes y guarda 14 días. Una serie es una medida con una combinación de etiquetas, como ruta y código de respuesta.
- Su personal dice en el foro que, al pasar el límite, se descartan las series nuevas. **No se confirmó en la documentación oficial.**
- Micrometer, que ya está en el proyecto, puede enviar métricas con OTLP, un formato abierto.

## Decisión

**Servicio.** Usaremos Grafana Cloud Free. Si pide tarjeta, no se crea la cuenta y se revisa este ADR.

**Envío.** La aplicación envía sus métricas cada minuto con OTLP. Nadie la consulta desde fuera. `/actuator/prometheus` sigue cerrado.

**Qué se mide.** Peticiones, errores y tiempo de respuesta por ruta; memoria y CPU; conexiones a la base; operaciones del libro; eventos enviados y fallidos.

**Privacidad.** Sin correos, nombres, montos ni identificadores de personas o cuentas. Las rutas se guardan como plantilla: `/accounts/{id}`.

**Límite.** Solo se envía una lista de métricas elegidas. Una prueba verifica que no salga nada más.

**Si Grafana falla.** La aplicación sigue funcionando. Sin la dirección o el token, no envía métricas y arranca igual.

**Secretos.** La dirección y el token se guardan en Render. El token solo puede escribir métricas.

**Panel.** Se guarda como archivo JSON en el repositorio.

## Alternativas consideradas

- **Grafana Cloud consulta la aplicación cada minuto:** la mantendría despierta y gastaría el cupo de Neon.
- **Prometheus y Grafana en Render:** más servicios que se duermen y pierden su historial.
- **Grafana y Prometheus en local:** pueden leer producción, pero solo recogen datos con el computador encendido, exigen abrir una ruta protegida y mantienen despiertas la aplicación y la base.
- **Un agente aparte, como Alloy:** otro programa en una máquina de 512 MB.

## Consecuencias

- Cuando la aplicación duerme, el panel muestra huecos. No significa que haya fallado.
- El historial dura 14 días.
- Si la aplicación se detiene de golpe, se pierden las métricas del último minuto.
- Hay una dependencia, un secreto y un servicio externo más. Hay que medir la memoria.
- Se usa Micrometer sin un servidor Prometheus propio.
- La fase se cierra cuando el panel muestre datos de producción.

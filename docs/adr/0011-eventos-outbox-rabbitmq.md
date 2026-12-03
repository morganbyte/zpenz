# ADR-0011: Eventos con outbox en PostgreSQL y RabbitMQ en CloudAMQP

- **Estado:** Aceptado
- **Fecha:** 2026-12-03

## Contexto

La Fase 6 pide "eventos con outbox + RabbitMQ", con un broker en la nube. Otros programas deben poder enterarse de lo que pasa en el libro.

- Guardar en PostgreSQL y avisar a RabbitMQ no se pueden confirmar juntos. Si la aplicación se cae entre los dos pasos, se pierde un aviso o se anuncia algo que no ocurrió.
- El servicio debe ser gratuito y no cobrar por accidente (ADR-0005).
- Render duerme la aplicación tras 15 minutos sin tráfico. Neon duerme la base tras 5 minutos y da 100 CU-hora al mes: consultar la base cada pocos segundos gastaría ese cupo.
- CloudAMQP tiene un plan gratuito, Little Lemur. Su página indica 1 millón de mensajes al mes, 20 conexiones, 100 colas, 10 000 mensajes en espera y colas sin uso por 28 días como máximo. Su FAQ dice que una instancia sin uso durante dos meses se borra, que hay TLS y que AWS US East 1 admite instancias compartidas.
- Según la búsqueda en su sitio, no pide tarjeta. **No se pudo confirmar textualmente**, ni qué hace el plan gratuito al pasar el límite mensual. Se comprueba al crear la cuenta.

## Decisión

**Broker.** Usaremos CloudAMQP Little Lemur, por `amqps`, en AWS US East 1. Si pide tarjeta, no se crea la cuenta y se revisa este ADR. El plan B es LavinMQ, que usa el mismo protocolo (AMQP 0-9-1). En local y en las pruebas se usa RabbitMQ en Docker.

**Outbox.** Cada operación guarda su evento en la tabla `outbox`, en la misma transacción que el libro. Los dos quedan guardados o ninguno.

**Eventos.** `account.created`, `entry.posted` y `entry.reversed`. Una transferencia produce `entry.posted`. Repetir una petición con la misma clave no crea otro evento.

**Contenido.** El identificador del evento, su tipo, su fecha y los identificadores del dueño y del recurso. Sin montos, correos, nombres ni descripciones: el broker es de un tercero.

**Envío.** Después de confirmar, al arrancar y, solo si hay pendientes, con reintentos cada vez más espaciados. Sin nada pendiente no se consulta la base. Un evento se marca enviado cuando RabbitMQ confirma que lo recibió.

**Entrega.** Un evento puede llegar más de una vez o en otro orden. Quien lo recibe descarta los repetidos por su identificador.

**Consumidor.** La misma aplicación lee la cola y guarda una lista de actividad por persona, visible en `GET /api/v1/activity`. Un mensaje que falla varias veces pasa a una cola de fallidos.

**Si RabbitMQ falla.** El libro sigue funcionando y los eventos esperan en la base. RabbitMQ no cuenta para `/actuator/health`. La aplicación arranca aunque no responda o falte `RABBITMQ_URL`.

**Limpieza.** Los eventos enviados y la actividad se borran a los 30 días. Los pendientes nunca se borran solos.

**Aislamiento.** El dominio solo conoce un puerto para guardar eventos. Cambiar a AWS SQS en la Fase 10 toca solo los adaptadores de mensajería.

## Alternativas consideradas

- **Avisar a RabbitMQ justo después de guardar:** si la aplicación se cae en medio, el aviso se pierde.
- **Revisar la tabla cada pocos segundos:** mantiene despierta a Neon y gasta su cupo.
- **Debezium:** lee los cambios de la base, pero exige otro servicio encendido.
- **Amazon MQ:** su prueba gratuita es por tiempo limitado y exige una cuenta de AWS.
- **RabbitMQ en otro servicio de Render:** suma un servicio que también se duerme y cuyo disco se borra.
- **LavinMQ desde el inicio:** es open source y más liviano, pero se alojaría en la misma CloudAMQP. RabbitMQ es más conocido y está en la hoja de ruta.
- **Enviar los montos:** comodidad a cambio de entregar datos financieros a un tercero.
- **Publicar sin consumidor:** la cola se llenaría y no se probaría el recorrido completo.

## Consecuencias

- Los avisos pueden tardar, sobre todo si la aplicación está dormida.
- Hay una dependencia, un secreto (`RABBITMQ_URL`) y un servicio externo más.
- El consumidor necesita consultar la base o la API para conocer los montos.
- Spring AMQP usa más memoria. Hay que medirla contra los 512 MB de Render.
- La cuenta de CloudAMQP se borra tras dos meses sin uso. Los eventos no enviados siguen en PostgreSQL.
- `GET /api/v1/activity` es una ruta nueva en el contrato.

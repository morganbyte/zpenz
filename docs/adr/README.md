# Registro de decisiones de arquitectura (ADR)

Un ADR documenta **una** decisión importante: el contexto en que se tomó, qué se decidió y qué consecuencias trae. Se escriben para quien llegue después (incluido el yo del futuro) y pregunte "¿por qué está hecho así?".

Reglas:

- Un ADR aceptado **no se edita**. Si la decisión cambia, se escribe uno nuevo que lo reemplaza y el viejo pasa a estado `Reemplazado por ADR-XXXX`. Igual que los asientos contables de zpenz: no se borra, se reversa.
- Se numeran en orden y nunca se reutiliza un número.
- Para crear uno nuevo, copia [template.md](template.md).

| # | Decisión | Estado |
|---|---|---|
| [0001](0001-registrar-decisiones-de-arquitectura.md) | Registrar decisiones de arquitectura con ADRs | Aceptado |
| [0002](0002-clean-architecture-imperativa.md) | Clean Architecture con el scaffold de Bancolombia en modo imperativo | Aceptado |
| [0003](0003-spring-boot-4.md) | Spring Boot 4 en lugar de Spring Boot 3 | Aceptado |
| [0004](0004-dinero-bigdecimal-numeric.md) | Representar el dinero con `BigDecimal` y `NUMERIC(19,2)`, solo COP | Aceptado |
| [0005](0005-despliegue-gratuito-aws-al-final.md) | Desplegar en planes gratuitos permanentes y dejar AWS para una demostración final | Aceptado |
| [0006](0006-modelo-contable-doble-partida.md) | Modelo contable de doble partida con saldo calculado | Aceptado |
| [0007](0007-persistencia-jdbcclient-flyway.md) | Persistir el libro con SQL explícito (`JdbcClient`) y Flyway, con las reglas también en la base | Aceptado |
| [0008](0008-transferencias-atomicas-idempotentes-concurrentes.md) | Transferencias con bloqueo de la cuenta de origen, `Idempotency-Key` guardada en la misma transacción y un token temporal | Aceptado |
| [0009](0009-api-rest-v1-openapi.md) | API REST `v1` documentada con springdoc desde el código, con el contrato guardado en el repositorio | Aceptado |
| [0010](0010-usuarios-jwt-y-propiedad.md) | Usuarios con JWT, donde cada persona solo ve y mueve lo suyo | Aceptado |
| [0011](0011-eventos-outbox-rabbitmq.md) | Eventos con outbox en PostgreSQL y RabbitMQ en CloudAMQP | Aceptado |
| [0012](0012-calidad-sonarcloud-cobertura.md) | Calidad con SonarQube Cloud y cobertura mínima en el CI | Aceptado |
| [0013](0013-metricas-otlp-grafana-cloud.md) | Métricas enviadas por OTLP a Grafana Cloud | Aceptado |
| [0014](0014-frontend-react-render.md) | Página web con React y TypeScript en Render | Aceptado |

# zpenz

Plataforma de finanzas personales construida por dentro como un **core bancario**.

No es otra app de gastos. Aquí no existe un campo `saldo` que se edita: el saldo se **calcula a partir de asientos contables de doble partida**, nada se borra (se reversa) y dos operaciones simultáneas no se pisan.

> **Estado:** Fase 8 terminada (v0.9.0): panel de Grafana con métricas de producción. API y Swagger UI en https://zpenz.onrender.com/swagger-ui.html. Siguiente: Fase 9, frontend en TypeScript.

## Principios

1. **Doble partida.** Todo movimiento es un asiento cuyas líneas suman cero: débitos = créditos.
2. **Inmutabilidad.** Los asientos no se editan ni se borran. Un error se corrige con un asiento de reverso.
3. **Atomicidad e idempotencia.** Una transferencia se registra completa o no se registra; reintentarla con la misma `Idempotency-Key` no la duplica.
4. **Concurrencia segura.** Dos operaciones simultáneas sobre la misma cuenta no producen saldos inconsistentes.
5. **Pocas tecnologías, bien aplicadas.** Cada decisión relevante queda escrita en un [ADR](docs/adr/).

## Stack

| Capa | Tecnología |
|---|---|
| Lenguaje | Java 21 (LTS) |
| Framework | Spring Boot 4 ([ADR-0003](docs/adr/0003-spring-boot-4.md)) |
| Arquitectura | [Scaffold Clean Architecture de Bancolombia](https://bancolombia.github.io/scaffold-clean-architecture/), Gradle multimódulo, modo imperativo ([ADR-0002](docs/adr/0002-clean-architecture-imperativa.md)) |
| Base de datos | PostgreSQL + Flyway (Neon, plan Free) |
| Seguridad | Spring Security + JWT (access y refresh) |
| Mensajería | RabbitMQ (AWS SQS en la demostración final) |
| Pruebas | JUnit 5, Mockito, Testcontainers, JaCoCo, ArchUnit |
| Documentación de API | OpenAPI / Swagger |
| Calidad | GitHub Actions + SonarCloud |
| Contenedores | Docker + Docker Compose |
| Despliegue | Render (plan gratuito) durante las fases 0 a 9; AWS en plan Free para la demostración final ([ADR-0005](docs/adr/0005-despliegue-gratuito-aws-al-final.md)) |
| Observabilidad | Actuator + Micrometer + Grafana Cloud |
| Frontend | React + TypeScript + Vite ([ADR-0014](docs/adr/0014-frontend-react-render.md)) |

## Estructura del proyecto

```
domain/
  model/              Entidades, reglas de negocio y puertos (interfaces). Sin Spring.
  usecase/            Casos de uso: orquestan el dominio a través de los puertos.
infrastructure/
  driven-adapters/    Implementaciones de los puertos (Postgres, RabbitMQ...).
  entry-points/       Por donde entra el mundo (API REST).
  helpers/            Utilidades compartidas por los adaptadores.
applications/
  app-service/        Ensambla los módulos y arranca la app (único main).
deployment/           Dockerfile.
frontend/             Página web (React + TypeScript).
docs/adr/             Registro de decisiones de arquitectura.
```

Las dependencias apuntan **hacia adentro**: `domain` no conoce a Spring, a la base de datos ni a HTTP. ArchUnit verifica esa regla en las pruebas.

## Requisitos

- JDK 21 (recomendado: Temurin vía [SDKMAN](https://sdkman.io/))
- Docker

No hace falta instalar Gradle: el proyecto trae el wrapper (`./gradlew`).

## Cómo compilar y probar

```bash
./gradlew build          # compila, corre pruebas y genera reporte de cobertura
./gradlew coverageCheck  # exige la cobertura mínima de todo el proyecto
```

El reporte de cobertura de JaCoCo queda en `build/reports/`. Las pruebas de persistencia levantan PostgreSQL con Testcontainers, así que Docker debe estar corriendo.

## Cómo correr en local

```bash
./gradlew :app-service:bootTestRun     # levanta PostgreSQL, RabbitMQ y la aplicación
curl localhost:8080/actuator/health    # {"status":"UP", ...}
```

No hace falta instalar PostgreSQL ni RabbitMQ. Los datos se pierden al detener la aplicación. Para usar la API, regístrese e inicie sesión (ver abajo).

### Página web

Necesita Node 22.12 o superior. Con la API corriendo, en otra terminal:

```bash
cd frontend
npm ci
npm run dev    # http://localhost:5173
npm test
```

Si cambia el contrato de la API, `npm run types` actualiza los tipos de la página.

## Cómo correr con Docker

La aplicación necesita PostgreSQL ([ADR-0007](docs/adr/0007-persistencia-jdbcclient-flyway.md)). Flyway crea las tablas al arrancar.

```bash
docker network create zpenz
docker run -d --name db --network zpenz -e POSTGRES_DB=zpenz -e POSTGRES_USER=zpenz -e POSTGRES_PASSWORD=zpenz postgres:17-alpine
docker build -f deployment/Dockerfile -t zpenz .
docker run --rm --network zpenz -p 8080:8080 \
  -e DB_URL=jdbc:postgresql://db:5432/zpenz -e DB_USERNAME=zpenz -e DB_PASSWORD=zpenz \
  -e JWT_SECRET=$(openssl rand -hex 32) zpenz
curl localhost:8080/actuator/health   # {"status":"UP", ...}
```

La imagen compila el proyecto por dentro, así que no hace falta correr `./gradlew build` antes. El puerto se puede cambiar con la variable `PORT`.

| Variable | Para qué |
|---|---|
| `DB_URL` | URL JDBC de PostgreSQL. Debe empezar por `jdbc:postgresql://`. |
| `DB_USERNAME`, `DB_PASSWORD` | Credenciales de la base. |
| `JWT_SECRET` | Secreto que firma los tokens, de al menos 32 bytes ([ADR-0010](docs/adr/0010-usuarios-jwt-y-propiedad.md)). Sin él la aplicación no arranca. |
| `RABBITMQ_URL` | Dirección de RabbitMQ, `amqps://...` ([ADR-0011](docs/adr/0011-eventos-outbox-rabbitmq.md)). Sin ella los eventos esperan en la base. |
| `GRAFANA_OTLP_URL`, `GRAFANA_INSTANCE_ID`, `GRAFANA_TOKEN` | Envío de métricas a Grafana Cloud ([ADR-0013](docs/adr/0013-metricas-otlp-grafana-cloud.md)). Si falta alguno, no se envían. |
| `CORS_ALLOWED_ORIGINS` | Dirección exacta de la página web ([ADR-0014](docs/adr/0014-frontend-react-render.md)). Por defecto, `http://localhost:5173`. |
| `PORT` | Puerto HTTP (por defecto 8080). |
| `RENDER_GIT_COMMIT` | Commit que muestra `/actuator/info`. Render la define sola. |

## Cómo usar la API

La documentación interactiva está en **[/swagger-ui.html](https://zpenz.onrender.com/swagger-ui.html)** y el contrato OpenAPI en [`docs/api/openapi.yaml`](docs/api/openapi.yaml) ([ADR-0009](docs/adr/0009-api-rest-v1-openapi.md)). Swagger UI es público; para probar la API, regístrese, inicie sesión y pegue el `accessToken` en *Authorize*.

Reglas de la API v1:

- Todas las rutas están bajo `/api/v1` y exigen `Authorization: Bearer <accessToken>`, menos las de `/api/v1/auth`.
- Cada persona solo ve y mueve lo suyo. Lo ajeno responde 404.
- El `accessToken` dura 15 minutos. Se renueva en `/api/v1/auth/refresh` con el `refreshToken`, que sirve una sola vez.
- Todo `POST` exige `Idempotency-Key`, menos los de `/api/v1/auth`. Repetir la petición con la misma clave devuelve el mismo recurso con `Idempotent-Replayed: true`; otra petición con la misma clave responde 422.
- Los montos son **texto** con hasta dos decimales (`"70000.50"`). Un número JSON se rechaza.
- Los errores siguen *Problem Details* (RFC 9457) con un campo `code` estable, por ejemplo `insufficient-funds`.

```bash
API=http://localhost:8080/api/v1

# Registrarse e iniciar sesión. La respuesta trae accessToken y refreshToken.
curl -s -H 'Content-Type: application/json' $API/auth/register -d '{"email":"ana@example.com","password":"una clave bien larga"}'
curl -s -H 'Content-Type: application/json' $API/auth/login -d '{"email":"ana@example.com","password":"una clave bien larga"}'
AUTH="Authorization: Bearer <accessToken>"

# Cuentas: ASSET, LIABILITY, EQUITY, INCOME o EXPENSE.
curl -s -H "$AUTH" -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" $API/accounts \
  -d '{"name":"Cuenta de ahorros","type":"ASSET"}'

# Transferencia: no puede dejar en negativo una cuenta de activo.
curl -s -H "$AUTH" -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" $API/transfers \
  -d '{"from":"<origen>","to":"<destino>","amount":"70000.00","date":"2026-11-28","description":"Retiro"}'

curl -s -H "$AUTH" $API/accounts                          # cuentas con su saldo
curl -s -H "$AUTH" "$API/accounts/<id>/entries?limit=20"  # asientos, del más reciente al más antiguo
curl -s -H "$AUTH" $API/activity                          # actividad de los últimos 30 días
```

Si un cambio de código altera la API, `OpenApiContractTest` falla hasta que se regenere el contrato:

```bash
UPDATE_OPENAPI=true ./gradlew :app-service:test --tests '*OpenApiContractTest' --rerun
```

## Despliegue

La aplicación corre en el plan gratuito de Render ([ADR-0005](docs/adr/0005-despliegue-gratuito-aws-al-final.md)). El servicio se define en [`render.yaml`](render.yaml) y se despliega solo cuando el CI de `main` pasa.

- **Nunca registres un método de pago en Render.** Sin tarjeta, al agotar los límites gratuitos Render suspende el servicio. Con tarjeta, cobra el excedente.
- El servicio gratuito se duerme tras 15 minutos sin tráfico. La primera petición después de una pausa puede tardar entre 2 y 3 minutos.
- `JWT_SECRET` también se configura en el panel de Render, **antes** de desplegar. Genéralo con `openssl rand -hex 32` y guárdalo en tu gestor de contraseñas.
- La base es PostgreSQL 17 en el plan gratuito de Neon. `DB_URL`, `DB_USERNAME` y `DB_PASSWORD` se configuran en el panel de Render, nunca en el repositorio. `DB_URL` usa el endpoint **directo** de Neon (sin `-pooler` en el host) con `?sslmode=require`.
- RabbitMQ está en el plan gratuito de CloudAMQP. `RABBITMQ_URL` se configura en el panel de Render. Nunca registres una tarjeta allí.
- Las métricas llegan a Grafana Cloud, plan gratuito. `GRAFANA_OTLP_URL`, `GRAFANA_INSTANCE_ID` y `GRAFANA_TOKEN` se configuran en el panel de Render. El token solo necesita `metrics:write`. El panel se importa desde [`docs/grafana/zpenz.json`](docs/grafana/zpenz.json). Nunca registres una tarjeta allí.
- `/actuator/health` incluye la base: si Neon no responde, el servicio aparece caído.
- `/actuator/info` muestra el commit desplegado, para verificar cada despliegue.

## Hoja de ruta

**Regla de avance:** no se empieza una fase sin que la anterior esté **desplegada**, con **pruebas en verde** y este **README actualizado**. Si una fase se alarga, se corre el cronograma; la regla no se salta.

| Fase | Contenido | Hecho cuando | Estado |
|---|---|---|---|
| 0 | Esqueleto: scaffold, Docker, CI, despliegue en Render | `/actuator/health` responde en una URL pública | ✅ Hecho |
| 1 | Motor contable en Java puro | Pruebas del dominio en CI, versión desplegada | ✅ Hecho |
| 2 | Persistencia con Flyway | Migraciones aplicadas en Neon | ✅ Hecho |
| 3 | Transferencias atómicas, idempotentes y concurrentes | Endpoint funcionando en la nube | ✅ Hecho |
| 4 | API REST + OpenAPI | Swagger accesible | ✅ Hecho |
| 5 | Registro e inicio de sesión con JWT | Cualquier persona puede crear cuenta | ✅ Hecho |
| 6 | Eventos con outbox + RabbitMQ | Broker en la nube | ✅ Hecho |
| 7 | SonarCloud y cobertura | Quality gate en verde | ✅ Hecho |
| 8 | Observabilidad | Panel de Grafana con métricas reales | ✅ Hecho |
| 9 | Frontend en TypeScript | Desplegado y conectado a la API | 🚧 Siguiente |
| 10 | Demostración en AWS (plan Free, sin costo) | La aplicación completa corre en AWS, se documenta y se desmonta | ⏳ |

## Decisiones de arquitectura

Ver [docs/adr/](docs/adr/README.md).

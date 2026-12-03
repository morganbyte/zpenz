# ADR-0012: Calidad con SonarQube Cloud y cobertura mínima en el CI

- **Estado:** Aceptado
- **Fecha:** 2026-12-03

## Contexto

El criterio de la Fase 7 es "quality gate en verde". SonarCloud ahora se llama SonarQube Cloud.

- El repositorio es público y no tiene licencia.
- El plan gratuito cubre proyectos públicos sin límite, analiza `main` y los PR hacia `main`, y no pide tarjeta, según su sitio. No permite crear reglas propias de aprobación.
- El plan OSS es más completo, pero exige una licencia open source.
- La regla incluida, "Sonar way", mira el código nuevo: sin errores ni vulnerabilidades nuevas, 80 % de cobertura y como máximo 3 % de código repetido. Se calcula desde el segundo análisis.
- El 2026-12-03 la cobertura total es 96,0 % de líneas y 86,9 % de ramas. Por módulo parece menor (21 % en `api-rest`), porque sus pruebas están en `app-service`. Por eso cuenta el reporte unido.

## Decisión

- Usaremos el plan gratuito de SonarQube Cloud con la regla "Sonar way".
- El CI envía el análisis con el reporte unido de JaCoCo y espera el resultado. Si la regla falla, el CI falla y Render no despliega.
- Gradle exige, sin depender de Sonar, 90 % de líneas y 80 % de ramas en total.
- El token se guarda como secreto `SONAR_TOKEN` en GitHub. Los PR de otros repositorios no reciben el secreto: solo corren las pruebas y la cobertura.
- Los problemas que Sonar encuentre en el código actual se corrigen o se explican uno por uno.

## Alternativas consideradas

- **Plan OSS:** exige elegir una licencia, una decisión aparte.
- **Solo JaCoCo:** mide cobertura, pero no busca errores ni vulnerabilidades.
- **SonarQube propio:** exige mantener un servidor encendido.
- **Avisar sin bloquear:** un problema nuevo podría publicarse.

## Consecuencias

- Si SonarQube Cloud se cae, no se puede desplegar hasta que vuelva o se quite el paso.
- El CI tarda más y depende de un servicio externo.
- El código, que ya es público, se envía a Sonar.
- El primer análisis no tiene resultado. La fase se cierra con el segundo o uno posterior en verde.

---
description: Crea el plan técnico SDD (plan.md) y su trazabilidad RF → componente → prueba a partir de una spec aprobada.
agent: plan
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Plan**.

Parámetro recibido:
- Carpeta de la spec: `specs/$1/` (`$1` debe ser `NNN-nombre`).

Lee `AGENTS.md`, `MEMORY.md`, `docs/constitution.md`, `specs/$1/spec.md` y revisa el código existente solo si es necesario para diseñar la solución. Si no consta la aprobación explícita de la spec en la conversación, detente y pide esa aprobación antes de planificar. Si `specs/$1/plan.md` ya existe y el usuario no pidió explícitamente revisarlo o actualizarlo, no lo sobrescribas.

Crea `specs/$1/plan.md` con la plantilla exacta de `plan.md` de la skill, adaptada a Java 21, Spring Boot, Spring Data JPA, SQL Server/H2, JUnit 5/Mockito/AssertJ y `./mvnw test`. Debe incluir como mínimo:
- alcance, supuestos y decisiones previas;
- arquitectura y archivos exactos a crear/modificar, con su cobertura RF/RNF;
- modelo de datos, restricciones de integridad y migración SQL Server idempotente si hay cambios de esquema;
- concurrencia, transacciones, bloqueos, orden de validaciones e idempotencia;
- contrato REST, DTOs `record` con `@Valid` y catálogo uniforme de errores;
- decisiones técnicas con alternativa descartada;
- estrategia de pruebas unitarias, MVC, persistencia, integración, concurrencia, DST y rendimiento según aplique;
- matriz de trazabilidad **RF → componente/endpoint → prueba(s)** y matriz RNF;
- orden de implementación, riesgos y verificación.

Respeta `docs/constitution.md` (UTC, `409 Conflict`, tests obligatorios, mínimo alcance, sin secretos). No escribas código ni `tasks.md`. Si propones una dependencia nueva o un cambio de esquema, destácalo como punto que requiere aprobación explícita antes de implementar. Al terminar, presenta el resumen y **detente** pidiendo aprobación explícita del plan.

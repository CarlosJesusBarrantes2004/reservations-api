---
description: Valida una spec SDD completa: suite de tests, constitución, alcance, cobertura, client/ y MEMORY.md.
agent: build
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Validación**.

Parámetro recibido:
- Carpeta de la spec: `specs/$1/` (`$1` debe ser `NNN-nombre`).

Lee `AGENTS.md`, `MEMORY.md`, `docs/constitution.md`, `specs/$1/spec.md`, `specs/$1/plan.md` y `specs/$1/tasks.md`. No implementes tareas nuevas, no cambies alcance/contrato/esquema ni inicies la fase de cambio.

Verifica y reúne evidencia de:
- todas las tareas `Tn` tienen su checkbox en `- [x] Completada`;
- suite completa en verde ejecutada desde `server/`: `./mvnw test`, sin tests rojos ni omitidos inesperados;
- cumplimiento de `docs/constitution.md`: UTC (`Instant`/`OffsetDateTime` + `Clock` inyectable), colisiones siempre `409 Conflict`, `@Transactional` con bloqueo de BD/`@Version` y restricción única, DTOs `record` con `@Valid`, entidades JPA nunca expuestas, errores uniformes sin datos del ocupante, reservas nunca eliminadas físicamente, sin secretos ni `System.out.println`;
- `client/` intacto salvo que la spec aprobada incluyera cambios de frontend (`git status` y `git diff --name-only -- client`);
- sin dependencias nuevas sin aprobación en `server/pom.xml` ni `client/package.json`;
- cobertura de todos los RF, RNF, casos límite y criterios de finalización de `spec.md` mediante la matriz de trazabilidad y las pruebas;
- `MEMORY.md` actualizado (≤50 líneas, sin datos sensibles) y migraciones/archivos dentro de la spec activa;
- estado de git limpio salvo artefactos esperados, commits por tarea en Conventional Commits en inglés y sin `git push`.

Si algún punto falla, informa las fallas con evidencia concreta, no marques el checklist de cierre y detente pidiendo correcciones. Si todo está en verde, marca `- [x]` solo en los puntos verificados del checklist de cierre final de `specs/$1/tasks.md`, actualiza `MEMORY.md` si corresponde y presenta un informe breve con el resultado. No hagas commit en esta fase salvo que el usuario lo pida explícitamente. **Detente** sin iniciar cambios ni nuevas tareas.

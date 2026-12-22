---
description: Desglosa un plan SDD aprobado en tareas atómicas verificables (tasks.md).
agent: plan
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Tareas**.

Parámetro recibido:
- Carpeta de la spec: `specs/$1/` (`$1` debe ser `NNN-nombre`).

Lee `AGENTS.md`, `MEMORY.md`, `docs/constitution.md`, `specs/$1/spec.md` y `specs/$1/plan.md`. Si no consta la aprobación explícita del plan en la conversación, detente y pide esa aprobación antes de crear las tareas. Si `specs/$1/tasks.md` ya existe y el usuario no pidió explícitamente revisarlo o actualizarlo, no lo sobrescribas.

Crea únicamente `specs/$1/tasks.md` con la plantilla exacta de `tasks.md` de la skill:
- tareas secuenciales y atómicas `T1`, `T2`, ... en el orden del plan;
- cada tarea con su checkbox `- [ ] Completada`, archivos exactos a crear/modificar, RF/CA y RNF que cubre, y comando exacto de verificación `./mvnw test -Dtest=...` (ejecutado desde `server/`);
- tests primero y tareas específicas de concurrencia/DST/rendimiento/migración cuando la spec lo requiera;
- nota inicial sobre marcar `- [x]` antes del commit de cada tarea y checklist de cierre final.

No escribas código, no modifiques `spec.md` ni `plan.md`, y no implementes ninguna tarea. Al terminar, muestra el resumen de tareas y **detente** pidiendo aprobación explícita de `tasks.md` antes de iniciar la implementación.

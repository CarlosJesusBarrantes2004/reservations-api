---
description: Muestra el estado actual de una spec SDD y sus tareas sin modificar archivos.
agent: plan
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Estado** (solo lectura).

Parámetro recibido:
- Carpeta de la spec: `specs/$1/` (`$1` debe ser `NNN-nombre`).

Lee `AGENTS.md`, `MEMORY.md`, `docs/constitution.md` y los artefactos existentes de `specs/$1/` (`spec.md`, `plan.md`, `tasks.md`). No modifiques ningún archivo ni ejecutes tareas de implementación.

Inspecciona y reporta:
- archivos presentes y fase SDD inferida (Spec, Clarificación, Plan, Tareas, Implementación, Validación o Cambio);
- listado de tareas `Tn` con su estado (`- [x] Completada` / `- [ ] Completada`), total completadas, próxima tarea pendiente y estado del checklist de cierre final;
- si existe trazabilidad RF → componente → prueba en `plan.md` y si cada tarea tiene archivos, cobertura y comando de verificación;
- estado de git relevante en modo lectura (`git status --short` y últimos commits que afectan a `specs/$1/`), sin hacer cambios;
- bloqueos, riesgos, aprobaciones pendientes o incoherencias detectadas.

Presenta un resumen claro con el siguiente paso recomendado (sin ejecutarlo) y **detente** a la espera de instrucciones del usuario.

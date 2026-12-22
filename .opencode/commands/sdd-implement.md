---
description: Implementa una única tarea Tn de una spec SDD con tests primero, verificación en verde, commit y parada.
agent: build
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Implementación**, y su regla obligatoria de una tarea a la vez.

Parámetros recibidos:
- Carpeta de la spec: `specs/$1/` (`$1` debe ser `NNN-nombre`).
- Tarea solicitada: `$2` (debe tener formato `Tn`, por ejemplo `T1`).

Lee `AGENTS.md`, `MEMORY.md`, `docs/constitution.md`, `specs/$1/spec.md`, `specs/$1/plan.md` y `specs/$1/tasks.md`. Verifica que la tarea `$2` exista, que su checkbox esté pendiente (`- [ ] Completada`) y que las tareas anteriores estén completas; si no se cumple, detente y reporta el bloqueo.

Implementa **únicamente `$2`**:
1. Escribe primero los tests que cubren los RF/CA/RNF de la tarea y confirma el rojo esperado cuando aplique.
2. Implementa el cambio mínimo necesario respetando la constitución y `AGENTS.md`. No amplíes el alcance; si necesitas una dependencia nueva, un cambio de esquema no aprobado, modificar `client/` sin autorización de la spec o crear archivos fuera de la spec activa, pregunta antes de continuar.
3. Ejecuta desde `server/` el comando exacto de verificación indicado en la tarea (`./mvnw test -Dtest=...`) y corrige hasta que quede en verde. No marques la tarea ni hagas commit con tests en rojo.
4. Revisa `git status` y el diff: solo deben aparecer archivos de esta tarea; sin secretos ni `System.out.println`.
5. Marca `$2` como `- [x] Completada` en `specs/$1/tasks.md`.
6. Actualiza `MEMORY.md` solo si aporta una decisión o aprendizaje (máximo ~50 líneas, sin datos sensibles).
7. Haz `git add` solo de los archivos de esta tarea, incluidos `tasks.md` y `MEMORY.md` si cambiaron, y commit con Conventional Commits en inglés. No hagas `git push`.

Al terminar, informa archivos modificados, comando de verificación y resultado, hash del commit y cualquier observación o bloqueo, y **detente**. No implementes la siguiente tarea hasta que el usuario lo solicite.

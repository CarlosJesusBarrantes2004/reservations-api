---
description: Clarifica ambigüedades, casos límite y decisiones pendientes de una spec SDD antes de planificar.
agent: plan
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Clarificación**.

Parámetro recibido:
- Carpeta de la spec: `specs/$1/` (`$1` debe ser `NNN-nombre`). Si no existe `specs/$1/spec.md`, detente e informa.

Lee `AGENTS.md`, `MEMORY.md`, `docs/constitution.md` y `specs/$1/spec.md`. No modifiques `plan.md`, `tasks.md`, código ni `client/`.

Analiza la spec en busca de ambigüedades, contradicciones, límites no definidos, precedencia de errores, idempotencia, concurrencia, zonas horarias, datos personales, rendimiento y criterios de finalización no verificables. Formula preguntas concretas y agrupadas por impacto, indicando cuando aplique una opción recomendada y sus consecuencias. Espera las respuestas del usuario sin asumirlas.

Cuando el usuario responda, actualiza `specs/$1/spec.md` preservando lo ya aprobado y sin añadir alcance no acordado. Mantén los requisitos y criterios de aceptación en EARS en español. Al terminar, muestra los cambios realizados, las decisiones resueltas y las dudas que sigan abiertas; pide aprobación explícita de la spec clarificada y **detente** sin avanzar a la fase de plan.

---
description: Crea la especificación SDD (spec.md) para una carpeta NNN-nombre a partir de una idea inicial.
agent: plan
---

Carga y sigue la skill SDD `sdd` (`.agents/skills/sdd/SKILL.md`), fase **Spec**.

Parámetros recibidos:
- Carpeta destino: `specs/$1/` (`$1` debe tener formato `NNN-nombre`; si no lo tiene, detente y pide corrección).
- Idea inicial: $ARGUMENTS (si repite la carpeta al inicio, úsala solo como contexto de la idea).

Antes de escribir, lee `AGENTS.md`, `MEMORY.md` y `docs/constitution.md`; revisa las specs existentes solo como referencia de formato. No modifiques código, `client/` ni specs existentes. Si `specs/$1/spec.md` ya existe, no lo sobrescribas: informa y pide instrucciones.

Crea únicamente `specs/$1/spec.md` usando la plantilla exacta de `spec.md` de la skill:
- contexto, usuarios, historias de usuario y requisitos funcionales;
- criterios de aceptación en EARS en español, verificables y sin decisiones técnicas;
- requisitos no funcionales medibles, casos límite, fuera de alcance y criterios de finalización.

Al terminar, muestra un resumen breve, los supuestos y las dudas abiertas para la fase de clarificación, y **detente**. No avances a clarificación, plan, tareas ni implementación sin aprobación explícita del usuario.

# Code organization and conventions

The [architecture overview](../design/architecture.md) describes system layers and design patterns. This guide focuses on source placement and implementation conventions.

## Package boundaries

Java packages mirror paths under `src/`; do not create a second `src/main/java` tree.

| Responsibility | Location |
| --- | --- |
| Swing views and event wiring | `src/presentation/` |
| Use cases and coordination | `src/business/application/` |
| Domain objects and rules | `src/business/domain/` |
| Repository and service contracts | `src/business/interfaces/` |
| Persistence models and adapters | `src/data/` |
| Tests | `tests/`, mirroring production package paths |

Dependency direction:

```text
presentation -> business.application -> business.domain
                         |                   ^
                         v                   |
                 business.interfaces <--- data
```

- Application code coordinates use cases through business interfaces.
- Domain code stays independent of Swing, JDBC, and JPA.
- Data adapters implement business contracts. They keep persistence entities inside the data layer and return domain objects or materialized read models.
- The launcher/composition root may reference concrete data implementations to wire the application.

## Conventions

Use lower-case package names, `UpperCamelCase` types, and `lowerCamelCase` methods and variables. Keep feature rules in domain and use-case code, not Swing handlers or persistence entities.

Spotless applies the pinned Google Java Format version to Java files in `src/` and `tests/`. `.editorconfig` provides matching editor defaults.

Create and update Swing components on the event-dispatch thread. Keep blocking database work off that thread. Record shared design decisions in [`docs/design/`](../design/).

---

## Related documentation

[Documentation index](../README.md) · [Architecture overview](../design/architecture.md) · [Development workflow](./workflow.md) · [Project README](../../README.md)

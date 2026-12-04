# Dependencies and packaging

## Dependency changes

Declare dependency versions in [`gradle/libs.versions.toml`](../../gradle/libs.versions.toml). For intentional dependency changes, regenerate and review lock state with:

```sh
./gradlew dependencies --write-locks
```

Commit dependency declarations and the resulting lockfile changes together. Do not edit lockfiles by hand.

## Local outputs and build inputs

Commit source, tests, runtime resources, build scripts, wrapper files, dependency lockfiles, and shared documentation. Keep compiled classes, reports, distributions, generated JPA descriptors, Gradle caches, local databases, IDE output, development environments, and submission archives out of version control. The Wrapper JAR and lockfiles are intentional versioned build inputs; `.gitignore` covers local outputs but does not untrack existing files.

## Application distributions

| Command | Output |
| --- | --- |
| `./gradlew installDist` | Unpacked app in `build/install/flight-reservation-system/` |
| `./gradlew distZip` | Versioned application ZIP in `build/distributions/` |
| `./gradlew sourceZip` | Source ZIP in `build/distributions/` |

Application distributions require Java 21 on the target machine. A graphical desktop is required to launch the Swing app. After `installDist`, run `build/install/flight-reservation-system/bin/flight-reservation-system` on macOS/Linux or `build\install\flight-reservation-system\bin\flight-reservation-system.bat` in Windows PowerShell.

The source ZIP contains source, tests, runtime resources, maintained documentation, and Gradle build inputs. It excludes generated application binaries and local planning notes; recipients build it locally with the Wrapper.

---

## Related documentation

[Documentation index](../README.md) · [Development workflow](./workflow.md) · [Code organization](./code-organization.md) · [Project README](../../README.md)

# AGENTS.md

Instructions for coding agents working on this repository.

Read [`CONTRIBUTING.md`](CONTRIBUTING.md) first, including its
[LLM-assisted development](CONTRIBUTING.md#llm-assisted-development) rules. You assist a human who
leads the change and must be able to explain every line of it.

## Project

Caupain checks for dependency updates in Gradle version catalogs. It is written in Kotlin, mostly
Kotlin Multiplatform.

| Path             | Content                                             |
|------------------|-----------------------------------------------------|
| `core`           | Published library holding the update check logic    |
| `cli`            | Command line tool (native and JVM)                  |
| `cli-config`     | Configuration file handling                         |
| `gradle-plugin`  | Published Gradle plugin                             |
| `github-action`  | GitHub Action                                       |
| `tools`          | Internal shared utilities                           |
| `buildSrc`       | Build logic                                         |
| `website`        | Documentation site                                  |

## Commands

JDK 17 is used on CI.

| Command                                 | Purpose                                          |
|-----------------------------------------|--------------------------------------------------|
| `./gradlew check`                       | Tests, Detekt, API, dependency and CLI docs checks |
| `./gradlew :<module>:jvmTest`           | JVM tests of `core`, `cli` or `cli-config`       |
| `./gradlew :gradle-plugin:test`         | Gradle plugin tests                              |
| `./gradlew :github-action:jsNodeTest`   | GitHub Action tests                              |

`./gradlew check` must pass before a change is proposed. If you could not run it, or if it fails,
say so.

## Rules

### Code

- Follow the existing patterns and reuse existing helpers before adding new ones.
- Code must pass Detekt, configured in [`code-quality`](code-quality). Fix the findings instead of
  suppressing them or changing the configuration.
- Source files start with the MIT license header. Copy it from an existing file into new ones.
- Code shared between platforms must work on all targets (JVM, JS, macOS, Linux, Windows).
- Add or update tests for every behavior change.

### Public API

`core` and `gradle-plugin` are published, and their public API is tracked in their `api` folders.

- `core` uses explicit API mode. Keep new declarations `internal` unless they must be public.
- Document every public declaration.
- Do not break binary compatibility.
- Run `./gradlew updateKotlinAbi` only for an intended API change, and point it out to the human for
  review.

### Generated and baseline files

Do not edit these by hand, and do not regenerate them only to make a check pass. A diff in one of them
must be explained.

| Files                                        | Regenerate with                    |
|----------------------------------------------|------------------------------------|
| `*/api/*.api`                                | `./gradlew updateKotlinAbi`        |
| `*/dependencies/*.txt`                       | `./gradlew dependencyGuardBaseline` |
| `cli/completions/*`, usage in `cli/README.md` | `./gradlew :cli:updateCliDocs`     |

### Dependencies

Do not add a dependency without the human's agreement. Versions are declared in the version catalog
in the `gradle` folder.

### Documentation

- Update the README of the module when its behavior or configuration changes.
- Add user-facing changes to the `Unreleased` section of [`CHANGELOG.md`](CHANGELOG.md).
- Do not change the project version, it is handled by the release process.

## Commits and pull requests

- Discuss the change with the maintainers first, as described in the contributing guide.
- Use [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `docs:`,
  `ci:`, `build:`, `chore:`).
- Fill in the [pull request template](.github/PULL_REQUEST_TEMPLATE.md), including the LLM usage
  disclosure. Do not tick a checklist item that is not true.
- Do not commit, push or open a pull request unless the human asks you to.

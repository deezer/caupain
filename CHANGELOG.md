# Changelog

## Unreleased

### Added

### Changed

### Deprecated

### Removed

### Fixed

### Security

## 1.13.0 - 2026-12-31

### Added

- Support for local Maven repositories (#117)

### Changed

- Available versions resolver now take sensible defaults (#113) 
- Multiplatforms libs for `core` are now published using the KAR format. This means consumer must use
KGP >= 2.5.0 to be able to use them. This has been done to limit size according to Central repository
limits (#121)

### Fixed

- Version range parsing (#112)

## 1.12.0 - 2026-12-14

### Added

- PowerShell completion (#106)
- Expose version catalog parser and available versions resolver from core for external consumers (#107)

### Changed

- ZSH completion now uses native ZSH functions 

### Fixed

- Linux ARM artifact is now present in the release links

## 1.11.2 - 2026-12-04

### Fixed

- Shell completions (#105)

## 1.11.1 - 2026-12-04

### Fixed

- Submodules Maven publication

## 1.11.0 - 2026-12-03

### Added

- GitHub Action to check for dependency updates from a workflow, with a report in the job 
summary (#103).
- Display up-to-date dependencies when required (#102)

### Changed

- In-place replacement now also updates Gradle wrapper properties (#98)

### Fixed

- Gradle plugin now handles isolated projects and degrades gracefully when the configuration cache
cannot be used (#101)

## 1.10.1 - 2026-08-05

### Fixed

- Avoid shadowing when plugin and library have the same key (#96)

## 1.10.0 - 2026-08-04

### Added

- Feature to filter selected versions in the configuration with a Maven-like pattern (#85)
- Include options in configuration (#86)
- CLI flag `--do-not-check-self-updates` and TOML option to skip the GitHub self-update check (#89)
- Gradle plugin `doNotCheckSelfUpdates` option to skip self-update check (#89)
- Possibility to avoid checking self-updates (#90, thanks to [@zavijavasoft](https://github.com/zavijavasoft))

### Changed

- Disabled configuration cache for dependency check task to avoid configuration cache issues (#93)

### Removed

- Intel-based macOS builds are no longer published, as they are not supported by the latest Kotlin
version. If you need to use Caupain on an Intel-based Mac, you can still use on of the previous 
versions.

### Fixed

- Check when cache cannot be created and display the correct error message
- Add back executable flags on Linux executables after unzipping the distribution (#92)

## 1.9.1 - 2026-03-17

### Fixed

- Parsing error in CLI configuration (#81)

## 1.9.0 - 2026-03-15

### Added

- New Guava version policy (#79)

### Changed

- Multiple policies can now be applied at the same time (#79)

### Fixed

- Avoid GitHub API rate limiting by avoiding concurrent requests when quertying GitHub releases. As
a consequence, GitHub release checks will be slower, so the check for releases notes is now disabled 
by default, and will have to be enabled explicitly in the configuration or the command-line options.
- Properly parse properties in POM files for version resolution (#75)
- Silence unwanted Ktor logging (#78)

## 1.8.1 - 2026-01-19

### Fixed

- Properly create directories for output files
- Update XML parser to avoid some parsing issues for specific POM files

## 1.8.0 - 2026-01-13

### Added

- Possibility to output formatted results directly to standard output in CLI (#72)

### Changed

- Removed base formatter class from core library, to allow formatters to write to any sink.

### Fixed

- Avoid crashing on too much requests (#73)

## 1.7.1 - 2025-12-02

### Fixed

- Fix handling of `outputType` in CLI configuration

## 1.7.0 - 2025-11-27

### Added

- Add option to verify .pom availability (#67, thanks to [@bacecek](https://github.com/bacecek))
- Add possibility to specify multiple output types in CLI

### Changed

- Use `stability-level` as default policy for update. The previous "accept-all" policy can be used by
using the `always` policy name. (#61)
- CLI options are now used in priority over configuration file. **This is a breaking change**.

### Fixed

- Ignored dependences are now sorted correctly (#66)

## 1.6.1 - 2025-09-22

### Fixed

- Handle cache issues correctly (#57).

## 1.6.0 - 2025-09-12

### Added

- Add release note URL resolver if dependency has a GitHub project (#53)
- JS version for core library (#54)

### Changed

- Updated to Kotlin 2.2.20

## 1.5.1 - 2025-08-11

### Fixed

- Fix version replacer issue when temporary file system is on another volumes (#51)

## 1.5.0 - 2025-08-10

### Added

- Possibility to replace versions directly in the catalog file (#49)

### Changed

- Updated Gradle to 9.0.0. **Important:** the Caupain Gradle plugin now requires Gradle 9.0.0 as its minimum version.

## 1.4.1 - 2025-07-30

### Fixed

- Compatibility issue with Gradle < 9.0 (#46)
- Ignored dependencies switch not taken into account in Gradle plugin (#47)

## 1.4.0 - 2025-07-18

### Added

- Add possibility to display updates for ignored dependencies (#42)

### Changed

- Use https://github.com/bishiboosh/properties-serializer for Gradle wrapper properties parsing
- Error on unknown policy in configuration (#41)

## 1.3.0 - 2025-06-17

### Changed

- Enhance repository configuration (#37)
- Enhance Gradle updates configuration (#38)
- Removed gradle versions url configuration, which was only used by tests

## 1.2.1 - 2025-06-06

### Added

- Explanation on the update policies, (#31, thanks to [@sschuberth](https://github.com/sschuberth))

### Fixed

- Format output when no updates are available
- CA certificate path for Linux ARM64 (#31)

## 1.2.0 - 2025-06-04

### Added

- Option to see the list of available policies in CLI (#23)
- Versions references block in output (#25)
- Self-update check (#28)

### Changed

- Gradle plugin now pulls default repositories from project build files in addition to setting files (#22)
- `Repository` is now an interface, and some creation methods have been moved to a specific Java namespace
- Formatter input has changed. This is a breaking change, but should only affect you if you used a custom formatter.

## 1.1.1 - 2025-05-25

### Added

- ARM64 support for Linux in CLI

### Fixed

- Version parsing for versions with long numbers (#17, thanks to [@chenxiaolong](https://github.com/chenxiaolong))

## 1.1.0 - 2025-05-21

### Added

- Dark mode handling for HTML formatter
- Component filtering for repositories (#12)
- Mutiple version catalog files handling (#13)
- Allow `?` character for matches in glob patterns

### Changed

- Updated style rules
- Removed usage of data classes in the core lib

## 1.0.1 - 2025-05-15

### Fixed

- Fix an issues with credentials in the Gradle Plugin (#9)

## 1.0.0 - 2025-05-12

### Added

- First official release !

### Changed

- Library exclusions can now use globs

### Fixed

- Handle correctly IO errors and retry version update checks

## 0.2.0 - 2025-05-07

### Added

- Possibility to ignore directly in the TOML file via inline comment
- Shell completion scripts

### Changed

- Use default cache dir from system in CLI 
- Enhance configuration for formatters in Gradle plugin and allow for custom formatter
- Add dependency information in policy

### Fixed

- Handle info for snapshot versions correctly
- Markdown table formatting

## 0.1.0 - 2025-04-25

### Added

- First version of the tool !

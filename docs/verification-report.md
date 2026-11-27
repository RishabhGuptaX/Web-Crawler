# Verification Report — 1.2.0

## Checks completed in the authoring environment

- Parsed `pom.xml` as XML successfully.
- Compiled all 43 production and 23 test Java source files with `javac --release 17` against temporary API signatures for the external dependencies (Jsoup, Jackson, crawler-commons, SLF4J and JUnit).
- Ran 36 selected dependency-independent unit tests with a lightweight assertion runner: **36 passed, 0 failed**. Coverage includes CLI options, Bloom filter/exact deduplication, BFS frontier, graph model, CSV escaping/formula injection, dashboard JSON/XSS escaping, keyword search, fingerprints, domain scope, host rate limiting, public-address validation, text retention, URL normalization, HTML snapshot write/update/budget and built-in profile combination.
- Ran additional JDK smoke checks for HTML snapshot overwrite behavior, built-in profile combination, and generation of the profile, monitoring, extraction and audit pages.
- Checked all four generated workflow pages use the warm ivory/gold palette.
- Checked the client-side Extraction Studio recipe builder JavaScript with `node --check`.
- Executed CLI `--help` and `--list-profiles` paths successfully.
- Verified the ZIP archive integrity after packaging.

## Checks not completed

Maven is not installed in the authoring environment and Maven Central dependencies were not available from this runtime. Therefore:

- `mvn clean test` was **not executed**.
- `mvn package` / Shade packaging was **not executed**.
- JUnit tests that exercise real Jackson JSON mapping, Jsoup selector parsing, SQLite JDBC, crawler-commons and local HTTP integration were not run against their actual dependency JARs.

Temporary API signatures prove Java syntax and type consistency against those signatures, not binary compatibility or runtime behavior of downloaded dependencies. The lightweight runner is not Maven Surefire/JUnit.

## Required final validation on a Maven-enabled machine

Run from the project root:

```bash
mvn clean test
mvn package
java -jar target/advanced-web-crawler-1.2.0.jar --help
java -jar target/advanced-web-crawler-1.2.0.jar --list-profiles
```

Then run a small local authorized test website with `--profile monitor,extract,audit` and verify the generated CSV/JSON/HTML reports. Do not claim a full Maven build until those commands pass.

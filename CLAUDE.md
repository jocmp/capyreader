# CLAUDE.md

## Build and Development

- `./gradlew assembleFreeDebug` will compile the debug version of the app
- For fast feedback, run single tests i.e. `./gradlew :capy:test --tests com.jocmp.capy.persistence.ArticleRecordsTest` replacing the module - `:capy` - and Java package accordingly. Note `:capy` is a JVM module (use `:capy:test`); Android modules like `:app` use the variant task `testFreeDebugUnitTest`
- `make test` will run all tests via Gradle. Unit tests only run against the `free` flavor of `:app`; the `gplay` flavor shares the same test sources, so `make test` and CI skip `:app:testGplayDebugUnitTest` with `-x`. AGP 9.5+ requires the unit test variant for Compose Preview, so it cannot be disabled in `beforeVariants`.

## Project Architecture

Capy Reader is an RSS reader for Android split into several gradle modules

### Key Gradle Modules

- capy: Core application for account and feed management
- feedbinclient: Feedbin HTTP client
- readerclient: Google Reader API HTTP client
- feedfinder: Feed discovery helper
- rssparser: Feed parsing helper based on JSoup
- mallet: Flattens article HTML into a list of renderable elements for the native reader
- mercuryparser: Full content extraction, a Kotlin port of Mercury Parser with per-site custom extractors

### Key Architectural Patterns
- **Account System**: Pluggable account delegates for different sync services
- **Feed Management**: Hierarchical folder/feed organization with OPML import/export using SQLite
- **Article Rendering**: Native Compose reader over a flattened element list (see `technotes/Native Reader.md`)

## Technotes

`technotes/` is a collection of design and background notes, and it is where written output from this kind of work belongs — architecture decisions, hard-won constraints, API background. Put it there rather than in a scratch file or a comment block. Check it before researching something that looks like it has history.

## Adding a Full Content Extractor

Write the seven standard tests in `<Host>ExtractorTest` before the extractor, one test each, and watch them fail: is selected properly, title, author, date published, dek, lead image url, and content (first 13 words). Custom tests come on top of these. The template is in `technotes/Full Content Extractors.md`.

## Code Style

- When naming accessors, prefer "savedSearches" over `getSavedSearches` unless there's a parameter, in which case use "get"
- Prefer explicit named parameters when passing arguments to Jetpack Compose functions over positional arguments.
- Prefer `orEmpty()` instead of `?: ""`
- Prefer functional iteration (map, forEach) as opposed to for-loops

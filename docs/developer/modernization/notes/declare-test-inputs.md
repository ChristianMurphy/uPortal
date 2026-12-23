# Files that tests read are inputs of the test task

Branch `build/declare-test-inputs`, based on `feat/uportal-6` at 29f02cbd4a.

## Cause

Some tests in uPortal-webapp open source files by path. Gradle knew only the classpath, so after a
change to such a file `:uPortal-webapp:test` was up to date and kept the old result. CI starts
with a clean checkout and no build cache, so it always ran the tests.

## The tests

The search covered the test code of all modules for file access. A trace of the files that the
whole `:uPortal-webapp:test` run opened (581 tests) gave the same list. Only uPortal-webapp has
such tests.

| Files | Tests |
| --- | --- |
| `WEB-INF/web.xml`, `portlet.xml`, `flows` and the contexts there | `FrameworkPortletClassesTest`, `SpringXmlContextsTest`, `ReplacedSessionFilterMappingTest`, `MultipartConfigTest`, `PrecompressedSkinFilesTest` |
| JSPs and tags | none on this base. `RemovedLibraryFeaturesTest` and `MarketplacePageScriptsTest` arrive with landing 28 |
| `src/main` Java and XML of each module, and the sample code under `docs` | `CacheConfigurationCoverageTest`, `HibernateCacheRegionsTest` |
| `skin.xml` and `common_skin.xml` | `CopiedResourceServerClassesTest` |
| The generated `*.aggr.min.*` and skin CSS, and their `.gz` copies | `PrecompressedSkinFilesTest` |

These files are on the test classpath too, so Gradle already tracks them: the golden files, the
ArchUnit store, the test contexts and the two `common-types-4.0.xsd` (`FnameSchemaTest`). No test
reads `.github` or `config`. The web component tests run in `vpTest`, which already declares the
message files of the other modules.

## Change

`uPortal-webapp/build.gradle` declares three inputs of `test`, with relative path sensitivity:
`webInf`, `mainSources` and `precompressedSkin`. The images, SCSS files and scripts of the skins
aren't inputs.

`mainSources` makes a change to a comment in a Java file of any module start the webapp's tests.
`CacheConfigurationCoverageTest` and `HibernateCacheRegionsTest` read the source text, so this is
correct.

## Evidence

One run of `:uPortal-webapp:test` with two test classes after each edit:

| Edit | Before | After |
| --- | --- | --- |
| none | up to date | up to date |
| `WEB-INF/jsp/Marketplace/portlet/view.jsp` | up to date | runs |
| `WEB-INF/web.xml` | up to date | runs |
| `DbMigrate.java` in uPortal-db-migrate | up to date | runs |
| `docs/UPGRADING-6.0.md` | up to date | up to date |
| `src/main/webapp/500.html` | up to date | up to date |
| `uPortal-db-migrate/build.gradle` | up to date | up to date |

An up-to-date `test` task takes 0.2 to 0.6 s instead of 0.1 to 0.2 s, on a loaded machine. The
configuration cache gives the same result as before. Gradle discards the entry because of the
`autoLintGradle` task.

## Left

After an edit of `defaultSkin.scss`, `compressSkinFiles` is up to date in the next build and runs
in the one after it. A rule added there was in the CSS but not in its `.gz` copy until the second
build. So the copy is one build behind, and Tomcat sends that copy to browsers that accept gzip.
The likely cause is that the tasks that write the CSS don't declare their outputs, so Gradle
compares the state from before they ran. A clean build is right. `test` has the same delay for
`precompressedSkin`. This branch doesn't change the skin tasks.

## Proposed LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I? | Tests | `:uPortal-webapp:test` was up to date after a change to a JSP, `web.xml` or another module's sources, although tests read these files | **Fixed** (`build/declare-test-inputs`): the files are inputs of the task |
| MOD-I? | Build | After an SCSS edit without `clean`, the `.gz` copy of the skin's CSS is from the build before | **Open.** Declare the outputs of `npm_run_compile-scss`, `npm_run_compile-rtl-css` and `aggregateRespondrSkins` |

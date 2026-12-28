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
aren't inputs, but the CSS made from the SCSS files is.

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

## The skin's `.gz` was one build behind

Branch `fix/skin-gz-one-build-behind`, in uPortal and uPortal-start.

After an edit of `defaultSkin.scss`, `compressSkinFiles` was up to date in the next build and ran in
the one after it. The new rule was in the CSS but not in its `.gz` copy, which Tomcat sends to
browsers that accept gzip. Clean builds were right. `prepareSkinResources` declared the whole
generated folder as its output, and the tasks after it wrote CSS there without declaring it. Gradle
kept its record of the folder from before they ran.

Each skin task now declares its inputs and the files that it writes. The tasks also remove old files:

* `prepareSkinResources` syncs the skin's sources instead of copying them, so the copy of a deleted
  source goes too. It leaves the files that the later tasks write.
* `aggregateRespondrSkins` deletes the aggregated files before it writes them. Their names have a
  hash of the content, so each edit left the old file in the war.

One build of the war and of two test classes after each edit. "Current" means that each `.gz`
unzips to its file and that the war has the same files as the generated folder. No old aggregated
file is left:

| Edit | Result |
| --- | --- |
| none | all skin tasks, `war` and `test` are up to date |
| `defaultSkin.scss`, or `header.scss` in the skin's `common` folder | current, the tests run |
| `modern-util.js` or `modern-portlet-list.css` in `media/skins/common` | current, the tests run |
| `skin.xml` names a new script and stylesheet, then an edit of that script | current, the tests run |
| the new files are deleted, one of them with a `.gz` | gone from the folder and the war, with the `.gz` |
| all edits reverted | the same files as at the start |

A clean build, and a build over the output of the old build file, give the same 11893 generated
files and 12658 war entries as before, byte for byte.

### A site's own skin in uPortal-start

It goes through other tasks (`prepareSkinResources`, `compileScss0`, `compileLess0` and
`precompressSkinFiles` in `overlays/uPortal/build.gradle`). They don't declare outputs, and they run in each
build, and Gradle first reads their folder for the `war` task. An edit of a site's SCSS or LESS
file gave a current `.gz` in the war after one build.

A deleted skin file stayed in the war, with its CSS and `.gz`, until a clean build. The task
unpacked uPortal's war over the old folder. It now empties the folder first.
`skinDeployFiles`, which copies the skin into a running Tomcat, still leaves deleted files there.

A site that keeps its own `*.aggr.*` or `.gz` files among the skin's sources loses them from the
war, because the build makes these files itself.

## LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I616 | Tests | `:uPortal-webapp:test` was up to date after a change to a JSP, `web.xml` or another module's sources, although tests read these files | **Fixed** (`build/declare-test-inputs`): the files are inputs of the task |
| MOD-I617 | Build | After an SCSS edit without `clean`, the `.gz` copy of the skin's CSS was from the build before, and old aggregated files stayed in the war | **Fixed** (`fix/skin-gz-one-build-behind`): the skin tasks declare what they read and write |
| MOD-I646 | uPortal-start | A skin file that a site deleted stayed in `uPortal.war` until a clean build | **Fixed** (`fix/skin-gz-one-build-behind`): the work folder is emptied first |

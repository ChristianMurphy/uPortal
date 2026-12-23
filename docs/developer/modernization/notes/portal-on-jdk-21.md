# The portal runs on JDK 21 (P4-2)

Branch `build/portal-on-jdk-21` in uPortal and uPortal-start. The module opens came earlier
(uPortal-start `notes/jdk21-opens.md`, MOD-I365 to MOD-I369). This branch makes JDK 21 the portal's
JDK.

## The bytecode level

ADR 0002 and ADR 0003 put it at this step:

* ADR 0003, line 69: "The bytecode level rises later, with the runtime JDK (ADR 0002)."
* ADR 0002, line 89: "The runtime JDK goes from 11 to 21 at P4 and to 25 by P6."
* ADR 0003, line 81: "source code stays at the Java 11 language level until the runtime moves".

The rise to 21 is one commit in uPortal, `build!: compile for java 21`. uPortal-start doesn't
depend on it: its JDK 21 also runs classes compiled for Java 11. Leaving the commit out of a
landing leaves the runtime change whole, except for the UPGRADING-6.0 section, which is in the
same commit.

`uPortal-pluto` stays on `--release 8`, because its old sources don't compile against a newer API.

## What was left, and what changed

| Part | Before | Now |
| --- | --- | --- |
| Module opens for Tomcat and the data tools | done (MOD-I365, MOD-I368) | unchanged |
| `.sdkmanrc`, the Docker images, README, AGENTS and the test docs of uPortal-start | 11 for the portal, 21 for Gradle | 21 for both |
| The CI jobs that start the portal under test | 11 in `JAVA_HOME` | 21 |
| Classes compiled in an overlay | `--release 11` | `--release 21` |
| `javaVersionCheck` | checked Gradle's JVM, before a compile only | checks the JDK in `JAVA_HOME` before a compile. Every use of `portalJava` makes the same check, and `tomcatStart` checks the Java that Tomcat picks |
| Replay entry `preferences-api-npe-message-java14` | local runs only | applies in CI |

The steps of the workflows that show Gradle the JDK 21 (`installations.fromEnv`) are redundant
while the portal runs on 21. They stay, because P6 moves `JAVA_HOME` to 25.

### Two JDKs for the 5.17 reference (MOD-I367)

Only the `record` job of `replay.yml` builds the reference with Gradle 6.9.4. It stays on JDK 11,
for Gradle, the data tools and Tomcat, so that the recorded answers are those of 5.17 on Java 11.
The replay job runs the portal under test on 21. The equivalence jobs run 5.17.9 through the
current uPortal-start, whose Gradle is 9, and use 21 for both sides (MOD-I366).

## Did the module opens fix the failures of the guide's section 8?

Yes. On JDK 21 `portalInit` passes, with the Announcements, Calendar and NewsReader imports and
uPortal's `dataInit`. No log has an `InaccessibleObjectException`. The guide's paragraph is
updated.

## Evidence on JDK 21

OpenJDK 21.0.13.1, HSQLDB, uPortal `09b5ceb37` (bytecode level 21), Chromium 1243:

* `portalInit` and `tomcatStart` pass, and every portlet registers.
* `tests/ux/smoke` and `tests/ux/auth` pass on the first try (177 tests, one worker).
* `JAVA_HOME` on JDK 11: `hsqlStart`, uPortal's `dataList` and the NewsReaderPortlet's `dataExport`
  stop with "The portal can't run on Java 11". On JDK 21 `hsqlStart` and `dataList` pass.

CI runs of uPortal-start `5ced2df2d` with this uPortal branch:

| Workflow | Run | Result |
| --- | --- | --- |
| CI | 51225482131 | passed |
| HTTP replay | 51226242423 | passed, "Replay against 5.17" ran |
| Migration equivalence | 51226238667 | passed, in place and copy |
| G-index | 51226234825 | passed, PostgreSQL 18 at scale 0.01 |
| Integration | 51226231220 | passed, the workstream set (Playwright on HSQLDB and PostgreSQL 18, CAS, cluster, query budgets, DB harness, one G-migrate pair) |

uPortal CI run 51225523528: the JDK 25 cell passed. The JDK 21 cell failed in one test,
`InvalidationClusterTest.aRemovalByTagRemovesTheTaggedEntriesOnEveryNode`, line 478. This branch
doesn't change that module. The test waits until node B dropped `student:groups` and then expects
`student:attributes` to be gone too, but `removeTaggedLocally` removes the entries one at a time.

## Which Java each task uses

The first version of the check had a list of task names. It missed `dataList`, which failed with
`UnsupportedClassVersionError`. Now `portalJava` checks the version when a task reads it, so a new
task that starts Java with it is covered without a list.

Tomcat picks its Java itself. `setclasspath.sh` and `setclasspath.bat` of 9.0.122 use `_RUNJAVA`
first, then `JRE_HOME`, then `JAVA_HOME`, and `setenv` can set any of them. With `JAVA_HOME` on 21
and `JRE_HOME` on 11, `catalina.sh version` reports JVM 11. So `tomcatStart` runs
`catalina version` first and refuses an unsupported version. With that pair it stops before Tomcat
starts. The Windows command isn't tested. `daemon.sh` and the Windows service don't go through this
check.

## Default charset and localized times

Measured on JDK 11 and 21 in the `C` locale: the default charset goes from US-ASCII to UTF-8, and
`DateFormat.getTimeInstance(SHORT, US)` goes from `3:00 PM` to `3:00\u202FPM`. The new format
doesn't parse the old text. The pattern `h:mm a` keeps the ordinary space.

uPortal's Java, JSP and XSL sources and tests have no localized time format, and no test compares
such a time. Its date patterns are explicit and have no AM or PM. The one main class that reads or
writes text in the default charset is Pluto's `PageAdminPortlet`, which uPortal doesn't register.
uPortal-start's specs have no AM or PM text.

## JDK 25 as the runtime

The same portal, opens and data on OpenJDK 25. It isn't the default. `javaVersionCheck` accepts it
with a warning.

| Part | Result on JDK 25 |
| --- | --- |
| `portalInit` | fails: the CalendarPortlet and NewsReaderPortlet imports stop with `NoClassDefFoundError: org/mozilla/javascript/ContextFactory`. The other steps pass |
| Tomcat | starts, and every portlet registers |
| Theme, without `-Djdk.xml.enableExtensionFunctions=true` | works. The guest page and sign-in specs pass (9 of 9) |
| `tests/ux/smoke` and `tests/ux/auth`, with that option | 177 passed on the first try |
| `InaccessibleObjectException` | none, so the opens are enough |
| JVM warnings | `sun.misc.Unsafe` in guava 32.0.0-android and in resource-server's classgraph 4.8.173, and `System.load` in `tomcat-jni.jar` without `--enable-native-access` |

Both WARs contain `js-engine-1.1-jdk14.jar`, which registers a
Rhino script engine, but not Rhino itself. On JDK 21, `new ScriptEngineManager()` skips that
engine. On JDK 25 it throws the error. A class with only that call shows the difference on the
Calendar WAR's `WEB-INF/lib`. P6 has to leave that jar out of the tools' class path, or drop it from
the WARs.

## NewsReaderPortlet

Maven Central's newest release is 5.1.5 on Google's mirror (`maven-metadata.xml` of 2026-05-14), so
the version is unchanged. repo.maven.apache.org answered 429 here. PR 450 needs a release first.

## Left

* The names of the CI cells change from "version 11" to "version 21". A branch protection rule
  upstream that requires the old name has to follow.
* A Soffit application that uses uPortal's Soffit jars needs Java 21 from now on. The owner may
  prefer a lower level for those modules. This branch doesn't make an exception.
* `build/lucene-10` is based on this branch.

## Proposed LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I589 | JDK 21 | P4-2 moves the portal and its CI jobs to JDK 21, and uPortal is compiled with `--release 21`, as ADR 0002 and 0003 say | **Fixed** (`build/portal-on-jdk-21`). Closes MOD-I367: the reference recording stays on 11 |
| MOD-I590 | JDK 25 | The CalendarPortlet and NewsReaderPortlet imports fail on JDK 25: `js-engine-1.1-jdk14.jar` registers a Rhino engine without Rhino, and `ScriptEngineManager` no longer skips it | **Open**, for P6 |
| MOD-I588 | Tests | `InvalidationClusterTest.aRemovalByTagRemovesTheTaggedEntriesOnEveryNode` waits for one of two removed entries and checks the other at once (uPortal run 51225523528, job 158226079043) | **Fixed** in landing 28 |

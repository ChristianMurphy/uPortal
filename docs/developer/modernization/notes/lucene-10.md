# Lucene 8.11.4 to 10.6.1

Branch `build/lucene-10` in uPortal, based on `build/portal-on-jdk-21`. uPortal-start needs no
change.

## Change

* `luceneVersion` is 10.6.1, the newest 10.x on Maven Central's mirror on 2026-12-23.
* `PortletsSearchStrategy` reads the found documents through `StoredFields`, because Lucene 10
  removed `IndexSearcher.doc`.
* `PortalSearchIndexer` catches `IndexFormatTooOldException` when it opens the index, deletes
  Lucene's files in the directory and builds the index again from the portlet registry.
  `IndexConfiguration` is unchanged.

## Bytecode level

Lucene 10 needs Java 21 at run time only. With `options.release = 11` in the root build, the two
modules compile against the Lucene 10 jars on JDK 21 and their Lucene tests pass. A landing without
`build!: compile for java 21` can still take this upgrade, as long as the portal runs on JDK 21.

## Evidence

* `PortalSearchIndexerTest` opens an index that Lucene 8.11.4 wrote with the indexer's settings
  (`src/test/resources/lucene-8-index`). The new index has the registry's portlets, and the
  portlet that only the old index had is gone. A file that isn't Lucene's stays.
* Seeded fault: `OpenMode.CREATE` in place of the deletion. The test fails with
  `IndexFormatTooOldException: Format version is not supported ... Could not load codec 'Lucene87'`,
  because `CREATE` reads the old index first.
* `PortletsSearchStrategyTest` finds a portlet by the start of a word in its title.
* The tests of both modules and their SpotBugs checks pass.
* Portal on JDK 21 with the index that the same portal had written with Lucene 8.11.4 (`segments_j`,
  codec `Lucene87`). At startup it logs the warning once and leaves a new index (`segments_2`). The
  search specs pass: 24 in `search.spec.ts`, `search-web-component.spec.ts`,
  `search-v5-0.spec.ts` and `search-v6-0.spec.ts`.

## Left

* Lucene logs at startup that Java's vector module isn't readable, and the JVM warns
  about `java.lang.foreign.Linker`. The search doesn't use vectors. A later JDK needs
  `--enable-native-access=ALL-UNNAMED`.
* A 5.17 portal can't read the new index after a downgrade. UPGRADING-6.0 says to delete it.

## Proposed LOG row

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I? | Search | Lucene 10.6.1 can't open an index of Lucene 8, and `OpenMode.CREATE` fails on it too, so each update would fail and the portlet search would find nothing | **Fixed** (`build/lucene-10`): the indexer deletes such an index and builds it again. Closes MOD-I37 |

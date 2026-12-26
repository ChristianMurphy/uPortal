# An export and its import keep the data

Branch `test/export-import-round-trip-2` in both repositories, from `feat/uportal-6` (uPortal `6a0b416977`,
uPortal-start `a570f5e5b`).

`dataExport` and an import into an empty database are one way to move a portal. This is a measurement of what
6.0 keeps. 5.17 had been measured with 100,000 people. uPortal-start's
`tests/db/round-trip.sh` repeats it, and `docs/export-import-round-trip.md` there describes it.

## Measured

On HSQLDB and JDK 21, with the quickstart data, the fixture of the migration check and generated data. The
database had 5,024 users, 1,037 groups, some of them nested, and 15,650 memberships. One group had 4,500
people. The export took 67 seconds and the import 72, on a machine with other work.

| Fault of 5.17 | 6.0 before this branch | Now |
| --- | --- | --- |
| Loses members of large groups | No loss: one group with 100,000 members had all of them after the import, and its export has 100,000 | The same |
| Changes the source database | An export of less than two minutes doesn't change a row. After two minutes, each of the tools ran the portal's scheduled tasks. In a tool that waited 150 seconds, all five locks of the event and rating tasks had a new time | Fixed. The same tool doesn't change a lock |
| Can't import its own permission sets | Fixed earlier (MOD-I411) | |

With the fixes, both comparisons are equal: the source before and after the export, and the source with
the imported database. Permission dates aren't compared yet.

Also found:

* A group or a profile without a description got the word `null` as its description. Fixed. The import takes
  that word in a file of an older export as no description.
* The import of a large group is slow. 100,000 members took 11 minutes and 20,000 took 43 seconds, because
  `EntityGroupImpl` copies the set of members for each one that it adds. **Open.**
* The language of a user is lost, like the other data that `dataExport` leaves out. uPortal-start's document
  has the list: ratings, lists of portlets, language, chosen profile, tenants, translations and statistics.

## Choices

* A missing and an empty description are the same in the comparison, because the import stores an empty one.
* The check compares tables. A comparison of two exports can't show what an export leaves out.

## What wasn't checked

* Other databases than HSQLDB. `RootContextImportExportTest` tests the descriptions on each database
  in DB integration.
* Groups from LDAP or Grouper, which another series works on.
* The tables of the bundled portlets.

## The task for 5.17

In uPortal-start's `master` (`2a519ad7f`), `gradle/tasks/playwright.gradle` line 53 stops `dataImport`. The build
of `overlays/uPortal` doesn't create `prepareSkinResources` for `dataImport`, and `getByPath` fails for a
missing task. That is from reading the code. The fix is the one of 6.0 (MOD-I91):

```groovy
tasks.findByPath(':overlays:uPortal:prepareSkinResources')?.mustRunAfter(
```

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I875 | Tools | A data tool that ran for more than two minutes ran the portal's scheduled tasks, which delete and count events, also in 5.17. | **Fixed** (`test/export-import-round-trip-2`): the tools start the portal's context without them. |
| MOD-I876 | Import and export | A group or profile without a description got the word `null`. | **Fixed** (`test/export-import-round-trip-2`). |
| MOD-I877 | Import and export | The import of a group with 100,000 members takes 11 minutes, because each new member copies the whole set. | Open, low. `EntityGroupImpl.primAddMember`. |
| MOD-I878 | Tests | No test compared a database with the import of its export. | **Done**: `tests/db/round-trip.sh`, in the workflow Migration equivalence. |

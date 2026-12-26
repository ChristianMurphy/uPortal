# An export and its import keep the data

Branch `test/export-import-round-trip` in both repositories, from `feat/uportal-6` (uPortal `6a0b416977`,
uPortal-start `a570f5e5b`).

`dataExport` and an import into an empty database are one way to move a portal. This is a measurement of what
6.0 keeps. 5.17 had been measured with 100,000 people. uPortal-start's
`tests/db/round-trip.sh` repeats it, and `docs/export-import-round-trip.md` there describes it.

## Measured

On HSQLDB and JDK 21, with the quickstart data, the fixture of the migration check and generated data. The
database had 5,024 users, 1,037 groups, some of them nested, and 15,650 memberships. One group had 4,500
people. 400 permissions had a start date, an end date, both or none. That is 54,077 rows in 48 tables,
without the tables that `dataExport` leaves out. The export took 41 seconds and the import 80.

| Fault of 5.17 | 6.0 before this branch | Now |
| --- | --- | --- |
| Drops the dates of permissions | The same: all 300 permissions with a date lost it | Fixed for permission sets |
| Loses members of large groups | No loss: one group with 100,000 members had all of them after the import, and its export has 100,000 | The same |
| Changes the source database | An export of less than two minutes doesn't change a row. After two minutes, each of the tools ran the portal's scheduled tasks. In a tool that waited 150 seconds, all five locks of the event and rating tasks had a new time | Fixed. The same tool doesn't change a lock |
| Can't import its own permission sets | Fixed earlier (MOD-I411) | |

With the fixes, both comparisons are equal: the source before and after the export, and the source with
the imported database.

These faults showed up when rows that the generated data don't have were inserted with SQL:

* A group or a profile without a description got the word `null` as its description. Fixed.
* The dates of a permission to see a portlet (`SUBSCRIBE`) are lost. That permission is in the file of the
  portlet. Its schema would need two optional attributes on `<group>`. **Open.**
* A portlet permission given to a person is lost, as in MOD-I155. **Open.**
* Permissions that differ only in their dates become one, because the import looks a permission up by
  owner, principal, activity and target. **Open.** No page of the portal creates such a pair.
* The import of a large group is slow. 100,000 members took 11 minutes and 20,000 took 43 seconds, because
  `EntityGroupImpl` copies the set of members for each one that it adds. **Open.**
* The language of a user is lost, like the other data that `dataExport` leaves out. uPortal-start's document
  has the list: ratings, lists of portlets, language, chosen profile, tenants, translations and statistics.

## Choices

* A target without dates keeps the dates that the database has. A file from 5.17 doesn't say whether there
  were any, and its import must not make a permission last forever.
* The dates are instants in UTC. The table has them in the time zone of the JVM, as before.
* The check compares tables. A comparison of two exports can't show what an export leaves out.

## What wasn't checked

* Other databases than HSQLDB. `RootContextImportExportTest` tests the dates and the descriptions on each
  database in DB integration.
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
| MOD-I? | Import and export | The export of a permission set left out the start and end dates, also in 5.17. An expired permission counted again after an import. | **Fixed** (`test/export-import-round-trip`): two optional attributes on the target. |
| MOD-I? | Tools | A data tool that ran for more than two minutes ran the portal's scheduled tasks, which delete and count events, also in 5.17. | **Fixed** (`test/export-import-round-trip`): the tools start the portal's context without them. |
| MOD-I? | Import and export | A group or profile without a description got the word `null`. | **Fixed** (`test/export-import-round-trip`). |
| MOD-I? | Import and export | The dates of a group's permission to see a portlet aren't in the portlet's file. | Open. It needs two optional attributes in `portlet-definition-4.0.xsd`. |
| MOD-I? | Import and export | The import of a group with 100,000 members takes 11 minutes, because each new member copies the whole set. | Open, low. `EntityGroupImpl.primAddMember`. |
| MOD-I? | Tests | No test compared a database with the import of its export. | **Done**: `tests/db/round-trip.sh`, in the workflow Migration equivalence. |

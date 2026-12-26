# Shorter SpotBugs baseline

Branch `chore/spotbugs-hygiene-2` in uPortal, from `feat/uportal-6` at `6a0b416977`.

* The calls that only read answer `GET` and `HEAD`, `OPTIONS` with `Allow`, and 405 to the others: `/api/ajax-success`,
  `/api/marketplace/entry/{fname}.json`, the four addresses for permission assignments, and `/s/{service}`.
  No script, page, portlet or test of uPortal or uPortal-start sends another method to them.
* `RDBMEntityGroupStore.primDelete` and `RDBMEntityLockStore` pass their values as parameters of the statements.
  The lock store looks for a time within 2 milliseconds, because SQL Server rounds the column but not the
  parameter. Locks of one owner on one entity count as the same if they expire less
  than 2 milliseconds apart.
* `PositionManager.isNotReparentable` passes the node id to its XPath expressions as a variable.
* `DocumentFactory.getDocumentFromStream` and `ResourceLoader.getResourceAsDocument` are gone. A test called
  the first, and the second had no caller. `SAXErrorHandler` has no user left either. It stays, because
  code of a site may use it.
* `primDeleteExpired` and `primSelect` keep their entries. SpotBugs reports a statement whose text is put
  together, also when all values are parameters. The names of the table and its columns are constants now,
  which made the entries of three other methods unnecessary.
* The baseline has 18 fewer entries. Four of them belonged to a class and to methods that no longer exist.

## Evidence

`RDBMEntityLockStoreTest` runs the lock store on the database of the test run, with the portal's column types.
On MariaDB and MySQL the column has whole seconds, and the test uses only those there.
`PositionManagerReparentTest` and `ParentGroupsCacheTest` have a case with an apostrophe in an id.
Of the four controllers, two have a test for `HEAD` and `POST`. `JsonAnswersGoldenTest` has a `POST` and an
`OPTIONS` for each address of the other two. `SecurityFilterChainTest` sends a `POST` without a CSRF token.

## What is left

On MariaDB and MySQL, `EXPIRATION_TIME` has whole seconds. A lock with milliseconds is found by its time only near
the stored second, as before. This matters only with `org.apereo.portal.concurrency.multiServer=true`.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I879 | Build | The SpotBugs baseline had entries for code that is gone, and some that small changes make unnecessary. | **Done** (`chore/spotbugs-hygiene-2`): 18 fewer entries. |

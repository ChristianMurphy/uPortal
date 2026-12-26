# Shorter SpotBugs baseline

Branch `chore/spotbugs-hygiene` in uPortal, from `feat/uportal-6` at `6a0b416977`.

* The calls that only read answer `GET` and `HEAD`, and 405 to the others: `/api/ajax-success`,
  `/api/marketplace/entry/{fname}.json`, the four addresses for permission assignments, and `/s/{service}`.
  No script, page, portlet or test of uPortal or uPortal-start sends another method to them.
* `RDBMEntityGroupStore.primDelete` and `RDBMEntityLockStore` pass their values as parameters of the statements.
* `PositionManager.isNotReparentable` passes the node id to its XPath expressions as a variable.
* `DocumentFactory.getDocumentFromStream` and `ResourceLoader.getResourceAsDocument` are gone. A test called
  the first, and the second had no caller. `SAXErrorHandler` has no user left either. It stays, because
  code of a site may use it.
* `primDeleteExpired` and `primSelect` keep their entries. SpotBugs reports a statement whose text is put
  together, also when all values are parameters. The names of the table and its columns are constants now,
  which made the entries of three other methods unnecessary.
* The baseline has 18 entries less. Four of them belonged to a class and to methods that no longer exist.

## Evidence

`RDBMEntityLockStoreTest` runs the lock store on HSQLDB. `PositionManagerReparentTest` passes before and
after the change. `ParentGroupsCacheTest` deletes a group on HSQLDB. Both controllers have a test for `HEAD` and
`POST`.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I? | Build | The SpotBugs baseline had entries for code that is gone, and some that small changes make unnecessary. | **Done** (`chore/spotbugs-hygiene`): 18 entries less. |

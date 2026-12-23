# Handoff: list-portlets-while-one-is-deleted

The branch is `fix/list-portlets-while-one-is-deleted`, in uPortal only, from `staging/landing-29`
at `581382298`. `JpaPortletDefinitionDao.getPortletDefinitions` failed when one portlet was deleted
during the read. Portlet Administration showed it as an error 500 while two browser tests ran side
by side. Other code that reads all portlets, such as the portlet registry, goes the same way.

## Cause

The method ran one cached query for the definitions. That fails in two cases:

| Case | Error |
| --- | --- |
| A delete is committed after the query gave its rows and before Hibernate read the preferences, which come in batches of four | `EntityNotFoundException` for `PortletPreferencesImpl` |
| Another server deleted a portlet, and this server's cached query result still has it | `EntityNotFoundException` for `PortletDefinitionImpl` |

5.17 has the same code. On `master` at `657741e9b` (5.17.10-SNAPSHOT, Hibernate 4.3.11, JDK 11) the
test of the first case fails with the same error. I didn't run the second case there.

## Fix

The cached query reads only the identifiers. Hibernate's `byMultipleIds` then takes each definition
from the entity cache, and reads the missing ones with one statement for 100 of them. For a
definition that is gone it gives null, which the method leaves out.

The first version found each definition on its own, which took two statements for each portlet with an
empty cache.

| Portlets | Read | Statements before | First version | Now | Time before | Time now |
| --- | --- | --- | --- | --- | --- | --- |
| 93 | first | 98 | 187 | 26 | 68 ms | 70 ms |
| 93 | second | 0 | 0 | 0 | 14 ms | 13 ms |
| 500 | first | 502 | 1001 | 131 | 336 ms | 362 ms |
| 500 | second | 0 | 0 | 0 | 69 ms | 56 ms |

Before the first read, all caches were cleared. The times are the medians of 11 reads on HSQLDB in
memory, where a statement costs almost nothing. I didn't measure on a database across a network. Most of the
statements that are left read the lifecycle of four portlets each (`default_batch_fetch_size`).

`byMultipleIds` needs one entity manager for the whole method, which `@OpenEntityManager` gives it in the
portal. The test contexts of the second-level cache now switch that aspect on too.

## Evidence

* `PortletDefinitionDeleteRaceTest` has a test for each case. The first one stops the reader in
  Hibernate until the delete is committed, so it doesn't depend on timing. Both failed before the
  fix with the errors above. The deleted definition is the last of 102, so that it isn't in the
  first group.
* A third test reads 40 definitions with fewer than 20 statements, and again with none.
* In `uPortal-webapp`, the tests of the portlets, the query goldens and the architecture rules pass,
  158 in all.
* A fourth test loads one definition before the list, in the same request. Without
  `enableSessionCheck(true)`, Hibernate made a second object of it from the cache, and the next flush failed
  with "Found shared references to a collection". A page answered 500 because of it on a local portal.
* The query budgets of uPortal-start don't have to change. On a local portal with this branch,
  `student-portlet-registry` runs 140 statements at first (budget 139, at most 152) and none later. The other
  requests are within their budgets too, except `guest-welcome`. Its extra statements read the statistics
  of the portal activity, which had more data after a replay on the same database.

## Open

* `searchForPortlets` and the reads by name still query for the definitions, so a delete can make
  them fail the same way. I left them as they are.
* A portlet that is deleted while it is being read can still be in the list once.

## LOG rows

| Row | Area | Issue | Proposed status |
| --- | --- | --- | --- |
| MOD-I651 | Portlets | Reading all portlets failed with `EntityNotFoundException` when one was deleted during the read, or on another server. Portlet Administration answered 500. | Fixed on `fix/list-portlets-while-one-is-deleted`. 5.17 has it too. |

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

The cached query reads only the identifiers. The method then finds each definition by its identifier
and leaves out one that is gone.

When the definitions aren't in the entity cache, this takes one select for each of them, in place of
one for all and one for every four preferences. After that they come from the cache. I didn't measure
the time.

## Evidence

* `PortletDefinitionDeleteRaceTest` has a test for each case. The first one stops the reader in
  Hibernate until the delete is committed, so it doesn't depend on timing. Both failed before the
  fix with the errors above.
* In `uPortal-webapp`, the tests of the portlets, the query goldens and the architecture rules pass,
  156 in all.

## Open

* `searchForPortlets` and the reads by name still query for the definitions, so a delete can make
  them fail the same way. I left them as they are.
* A portlet that is deleted while it is being read can still be in the list once.

## LOG rows

| Row | Area | Issue | Proposed status |
| --- | --- | --- | --- |
| MOD-I? | Portlets | Reading all portlets failed with `EntityNotFoundException` when one was deleted during the read, or on another server. Portlet Administration answered 500. | Fixed on `fix/list-portlets-while-one-is-deleted`. 5.17 has it too. |

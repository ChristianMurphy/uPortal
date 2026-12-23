# A cached lifecycle row that is gone (MOD-I568)

## Cause

The second-level cache keeps the ids of a portlet definition's `lifecycleEntries`, not the rows. A
server that missed the removal of that entry still has the id of a deleted row. Loading the
definition then fails on that row with an `EntityNotFoundException`. `EntityManager.find` catches
that exception and returns null, so nothing is logged and the portlet looks deleted: the API answers
403. It stayed so until the entry expired, up to 600 seconds later.

## The change

`StaleCollectionReloadIntegrator` puts a listener in front of Hibernate's own code that fills a
collection. When a row is missing and the collection came from the cache, it evicts that one
collection with a warning in the log. It then fills the collection from the database, once. If the row is still
missing, or the collection wasn't cached, the exception goes on as before. It uses only Hibernate's
API (`Cache.containsCollection` and `evictCollectionData`), so the cache provider doesn't matter.

A fix in `JpaPortletDefinitionDao` alone would have to repeat the retry in every method that loads
definitions, and each query there loads the collection too. The listener covers them all.

## Choice

The listener works for every cached collection of entities, not only `lifecycleEntries`, because
each can have the same stale id. To limit it, compare the collection's role.

## Evidence

`PortletLifecycleReimportCacheTest` puts the old ids back into the cache after a re-import deleted
the rows, and then loads the definition by id, by functional name and in the list of all.
Without the listener, three of its five tests fail: loading by id and by
functional name returns null, and the list of all throws `EntityNotFoundException`.

## Proposed LOG row

| Row | Status |
| --- | --- |
| MOD-I568 | **Fixed** on `fix/missing-lifecycle-row`: the collection is evicted and read again once, with one warning in the log. |

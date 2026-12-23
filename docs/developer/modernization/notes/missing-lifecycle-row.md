# A cached lifecycle row that is gone (MOD-I568)

## Cause

The second-level cache keeps the ids of a portlet definition's `lifecycleEntries`, not the rows. A
server that missed the removal of that entry still has the id of a deleted row. Loading the
definition then fails on that row with an `EntityNotFoundException`. `EntityManager.find` catches
that exception and returns null, so nothing is logged and the portlet looks deleted: the API answers
403. It stayed so until the entry expired, up to 600 seconds later.

## The change

`StaleCollectionReloadIntegrator` puts a listener in front of Hibernate's own code that fills a
collection. When a row of a cached portlet lifecycle is missing, it evicts that one collection
with a warning in the log. It then fills the collection from the database, once. If that fails too, the
exception goes on as before. It uses only Hibernate's API (`Cache.evictCollectionData`), so the
cache provider doesn't matter.

It doesn't check first whether the cache still has the entry. Another request or a replicated
removal can evict the entry after this request read it, and the request would then fail with
nothing logged.

When the read from the database fails, the listener logs one warning and passes the exception on.
A second read in the same session would hide the failure, because Hibernate still has the
collection registered as being read. It returns without an error then, and the caller gets a
definition without its lifecycle. `aLastingFaultIsLoggedOnceForEachRequest` failed that way with a
retry after every failure.

A lifecycle without any rows usually means that another server deleted the portlet. The first
exception then goes on, so the portlet isn't found, as before. The listener also evicts the
definition, because the next request would otherwise find it in the cache with an empty lifecycle.

A fix in `JpaPortletDefinitionDao` alone would have to repeat the retry in every method that loads
definitions, and each query there loads the collection too. The listener covers them all.

A second `find` in the same session after that null still returns a definition with an empty
lifecycle. It does the same without the listener.

## Choice

The listener is limited to `PortletDefinitionImpl.lifecycleEntries`, the collection of this row.
Every other collection fails as it did in Hibernate alone, and nothing is logged for it.

## Evidence

`PortletLifecycleReimportCacheTest` puts the old ids back into the cache after a re-import deleted
the rows, and then loads the definition by id, by functional name and in the list of all.
Without the listener, loading by id and by functional name returns null, and the list of all throws
`EntityNotFoundException`.

`anEntryEvictedWhileItIsReadIsReadAgainToo` evicts the entry between the read of the cache and the
failure. `aLastingFaultIsLoggedOnceForEachRequest` makes the row fail in the database too: two
requests log one line each and read the database once each. Both fail without the listener.

`aDeletedDefinitionIsNotFound` and `aStaleCollectionOfAnotherEntityFailsAsBefore` pass without the
listener and fail with its earlier version, which had neither limit.

## For the Hibernate upgrade

This comes from reading the source of Hibernate 6.6.36 and 7.4.0, and wasn't run.
`PersistentBag.initializeFromCache` assigns the bag before the missing row fails. The second attempt
then calls `injectLoadedState`, which asserts that the bag is null, so with `-ea` the retry should
throw an `AssertionError`. Version 6.6 also has no `locateLoadingCollection`. The imports and the signature of `Integrator.integrate` change too.

## For a backport

This comes from reading the source of Hibernate 4.3.11. There, `locateLoadingCollection` takes the
owner's id. A `CollectionKey` compiles but never matches, and the listener would then retry after
every failure. `Integrator.integrate` and the method that evicts a collection differ too.

## LOG row

| Row | Status |
| --- | --- |
| MOD-I568 | **Fixed** on `fix/missing-lifecycle-row`: the collection is evicted and read again once, with one warning in the log. |

<!-- markdownlint-disable -->

# The portal's caches on Caffeine (P4-3 step S6, S6a and S6b)

Branches `feat/cache-provider-caffeine` in uPortal (from `29f02cbd4`) and uPortal-start (from
`835cb4cac`). S6a and S6b are one series here. JGroups 5 (S6c) isn't part of it.

## Cause

Spring 6 and Hibernate 6 have no Ehcache 2 integration, so Ehcache 2 blocked the switch to Jakarta.
`feat/cache-invalidation-channel` built the replacement, and nothing used it.

## What changed

* `properties/cache-regions.properties` lists every cache. `CacheRegionList` reads it and merges the
  site's `org.apereo.portal.cache.region.<name>` properties over it, one setting at a time.
* `PortalCacheManagerFactoryBean` builds the one `cacheManager` bean. Spring's cache API and
  Hibernate's region factories for both cached units use it.
* The tag purge, the PAGS membership purge, per-entry expiry, statistics and the health report now
  run on those caches. Hibernate stops the portal at startup when a region is missing.
* Ehcache 2, `hibernate-ehcache`, `ehcache-jgroups3replication` and their adapters are gone. The
  ArchUnit rule recorded 0 uses and is a plain rule.

## Comparison with ehcache.xml

A script compared name, size, time to live, time to
idle, replication mode, tags (`tagTrackingCacheEventListener` or `searchable`) and the health report
(`insufficientSizeCacheEventListener`).

| | `ehcache.xml` | `cache-regions.properties` |
| --- | --- | --- |
| Caches | 181 | 180 |
| `invalidate` | 108 | 108 |
| `removals` | 2 | 2 |
| `copy` | 1 | 2 |
| `local` | 70 | 68 |

179 caches are identical. There are two differences, both on purpose:

* `default-update-timestamps-region` was local and now copies.
* `org.jasig.cas.client.proxy.EhcacheBackedProxyGrantingTicketStorageImpl.cache` is gone. Its class
  went earlier.

`CacheRegionsMatchEhcacheTest` made the same comparison in the build and passed in CI run 51234123454
(head `bdc9d2056`, JDK 25 job 158254670534). It failed for each of nine seeded faults: a changed size,
time to live, time to idle and mode, a missing tag and health report, a dropped and an added cache,
and `default-update-timestamps-region` set back to local. The test went in the same commit as
`ehcache.xml` and `ehcache-no-jgroups.xml`. The commit before it still has all three.

Ehcache 2 evicted the least recently used entry. Caffeine also weighs how often an entry is used, so
a full cache can evict a different entry.

## Found on the way

* The channel's key filter was narrowed to the classes the portal sends. Its first version refused
  `org.hibernate.engine.jdbc.Size`, its `LobMultiplier` and `ComparableComparator`, which are part of
  Hibernate's entity keys. A server that can't read a key empties the region, so each remote change
  would have emptied it. `HibernateRegionClusterTest` failed on that, and the three classes are now
  in the filter.
* The filter also refused every natural id key. Hibernate keeps the values in a `Serializable[]`, and
  a filter checks an array by its element type, `java.io.Serializable`. Each removal would have
  emptied the natural id regions. `HibernateCacheRegionsTest`, which sends one key of each replicated
  Hibernate region to a second server, failed on it in CI run 51234123454. The first fix
  (`java.sql.Date` and `java.sql.Time`) was a wrong guess, and the test failed again in runs
  51236067128 and 51236064974. Reading a hand-built key with the filter then showed that it refused the array.
  The filter now allows `java.io.Serializable`. That is only the interface, and each value is still
  checked by its own class. The key of `EventAggregatorStatusImpl` also needed its enum,
  `IEventAggregatorStatus$ProcessingType`. The test now lists every refused key at once.
* `InvalidationClusterTest.aRemovalByTagRemovesTheTaggedEntriesOnEveryNode` failed in CI run
  51225571823 (job 158226237446, line 478). The test waited wrongly, and no removal was missed. It
  waited until one of two entries was gone on the other server and then looked for the second, while
  the server removes them one by one. A loop over the same steps ran 20000 rounds on the code of
  `feat/uportal-6` and 20000 on this branch, at a load of 15 to 19 on 4 cores. The second entry was
  still there at the test's check 2601 and 3242 times. It was never there after the server had applied
  a later removal, and the sequence check found every batch. The test failed 1 of 200 runs before
  the fix and 0 of 200 after it, and 3 of 3 with a seeded fault that ignores removals by tag. The fix
  is a commit of its own and applies to `feat/uportal-6` as it is.

## State

Local run on JDK 21 at the last code change: `uPortal-utils-cache` 67 tests, `uPortal-utils-core` 61
(1 skipped) and `uPortal-webapp` 583 (50 skipped), none failed. The skipped tests are old ones. That
includes `PermissionDecisionCacheRaceTest` (10), `HibernateCacheRegionsTest` (6, which boots both
persistence units with the strict missing-region setting) and the ArchUnit rules (7). SpotBugs and
the format check passed for the ten changed modules, and `runtimeClasspath` of the web application
has no Ehcache.

On uPortal `e8c5ba5dc` and uPortal-start `aad13af5e`, before the last fix of the key filter:

* Integration run 51236068140 passed. Its Cluster job (158270007070) passed the checks of title,
  layout and permission changes, of a split and merge, and of failover. Playwright passed on HSQLDB,
  PostgreSQL 18 and with CAS, and empties a cache in the Cache Manager portlet.
* G-index run 51236071478 passed on PostgreSQL 18.
* DB integration run 51236064974 failed on all five databases with one test,
  `HibernateCacheRegionsTest`, for the key filter. It has to run again.

Not checked: the seeded cluster faults `replication-off`, `join-gives-up` and `merge-clear-off`, which
run only in the nightly set. This branch changed how `replication-off` is set.

MOD-I568 is still open. A server that missed a removal during a split still keeps a deleted lifecycle
row's id until the merge or 600 s.

## Choices

* The purge by tag sends one message for each replicated tagged cache. It removes the person's
  entries on every server, where the old one removed them on one.
* A server that can't start its JGroups channel doesn't start.
* The portal doesn't start while `org.apereo.portal.ehcache.filename` is set. A site that set it to
  avoid JGroups would otherwise connect without knowing.
* A name that `CacheFactory` doesn't know gets 1000 entries for 600 s on one server, as
  `defaultCache` gave it, and a warning.
* `uPortal-hibernate` has no source left. It stays as the parent of the dialect modules.
* No tool converts a site's `ehcache.xml`. UPGRADING has a table of the settings.

## Known cost

Hibernate first writes a timestamp 60 s ahead, then the real one. The copies only move forward, so
after a change on one server, the others don't use cached queries on that table for up to 60 s.
This already held for the aggregation unit and now holds for `PortalDb`.

## Merge conflicts to expect

`decision-marker-loops` (MOD-I405) changes the Ehcache version of `PermissionDecisionCacheRaceTest`.
This branch rewrote that test over `TwoLinkedServers`. It doesn't touch `AuthorizationImpl` or
`DecisionCacheMarker`, whose comments still mention Ehcache.

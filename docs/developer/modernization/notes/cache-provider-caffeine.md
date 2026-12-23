<!-- markdownlint-disable -->

# The portal's caches on Caffeine (P4-3 step S6, S6a and S6b)

Branches `feat/cache-provider-caffeine-r3` in uPortal and uPortal-start, from landing 29. In uPortal
the commits of `refactor/user-types-without-jadira` are below it. S6a and S6b are one series here.
JGroups 5 (S6c) isn't part of it. The first version, `feat/cache-provider-caffeine`, ends at
`413f6a898` and `aad13af5e`. The runs named below ran on it. The second, `-r2`, passed its review at
`26d83cc82` and `41fade508`. Version r3 has the same fixes, and the query regions are local.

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
| `invalidate` | 87 | 87 |
| `removals` | 4 | 4 |
| `copy` | 2 | 2 |
| `local` | 88 | 87 |

180 caches are identical. `org.jasig.cas.client.proxy.EhcacheBackedProxyGrantingTicketStorageImpl.cache`
is gone, because its class went earlier. In the first version `default-update-timestamps-region`
differed too. `refactor/user-types-without-jadira` made `ehcache.xml` copy it.

`CacheRegionsMatchEhcacheTest` made the same comparison in the build and passed in CI run 51234123454
(head `bdc9d2056`, JDK 25 job 158254670534). It failed for each of nine seeded faults: a changed size,
time to live, time to idle and mode, a missing tag and health report, a dropped and an added cache,
and `default-update-timestamps-region` set back to local. It also passes on the commit of this version
that has it. The test went in the same commit as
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
* `InvalidationClusterTest.aRemovalByTagRemovesTheTaggedEntriesOnEveryNode` waited for one of two
  entries and then looked for the second. The server had applied every removal. The fix is
  already in, as `c60f5cbb2`.

## Review of the first version

* **Refused keys.** The filter refused a `Class` inside a key (the type of an `EntityIdentifier`, the
  policy of a permission decision) and `CompositeEntityIdentifier`. The other server then emptied the
  whole cache. Now a `Class` that is an interface or isn't serializable doesn't need a pattern,
  because a stream can't create an instance of it. A stream with a `java.lang.reflect.Proxy` is still
  refused.
  `HibernateCacheRegionsTest` now sends real keys of every cache with a `cluster` setting, and fails
  if such a cache isn't covered. Before the fix it named `ID_BY_CLASS`, `children`, `parentGroups`
  and `PRINCIPAL_HAS_PERMISSION`.
* **Useless purges.** Each closed entity manager sent its purge to four caches. A tagged cache that
  isn't local now names its tag types (`tagged=username`)
  and sends a purge of those alone.
  The portal doesn't start when the types are missing.
* **A lost lock.** A late removal could take Hibernate's lock away in the middle of a change. At the
  commit Hibernate put a new lock over nothing, and the other server kept the old row. Each lock now
  sends a removal. An update of an entry that this server didn't hold sends one more
  message.
* **`aFullCacheIsReportedOnceThePortalIsUp`** depended on timing. Its steps, repeated in plain JUnit,
  failed 812 of 1000 times before the fix (105 of 1000 with a busy common pool) and 0 of 2000 after.
  An entry left from the first part of the test was evicted by the first put of the second part.

Each fix has a test that failed with the fix taken out.

## The query regions

The 21 `.Query` regions are local, as decided on `refactor/user-types-without-jadira`: the key of a
cached query can hold a type that can't be serialized, and the copied table timestamps tell each
server that a result is old. `ReplicatedKeySerializationTest` failed with `DateDimensionImpl.Query`
set to `invalidate`, and `TimestampsReplicationTest` failed for `PortalDb` with its timestamps region
set to local.

## Size matters on a cluster

A cache that is too small is costly on a cluster. With `size=1` the reviewer counted 1019 removals
for 10 page loads. With the sizes of the list there were none.

## State

A local run on JDK 21 of the code on this branch had no failed test. It ran 72 tests in
`uPortal-utils-cache` and 64 in `uPortal-utils-core`, of which 1 was skipped. `uPortal-webapp` ran 647,
of which 50 were skipped. The tests of the spring, rdbm, groups, permissions and layout modules ran
too. SpotBugs and the format check passed for the ten changed modules. Each commit compiles its
tests, and `CacheRegionsMatchEhcacheTest` passed on the commit that has it.

On the first version, Integration run 51236068140 passed with its Cluster job, and Playwright passed
on HSQLDB, PostgreSQL 18 and with CAS. G-index run 51236071478 passed on PostgreSQL 18. On
`413f6a898`, the MySQL 9.7 and Oracle 23 jobs of DB integration run 51246783176 passed, and the rest
was cancelled. This branch has had no dispatched run yet.

Not checked: the seeded cluster faults `replication-off`, `join-gives-up` and `merge-clear-off`,
which run only in the nightly set. This branch changed how `replication-off` is set.

## Choices

* A purge by a person's tag sends one message for each of the four replicated tagged caches. It
  removes the person's entries on every server, where the old one removed them on one. The
  portal's own code puts only untagged keys into `parentGroups` now, but `GroupMemberImpl.getCacheKey` still makes one for a
  subclass, so that cache keeps its tag.
* A server that can't start its JGroups channel doesn't start.
* The portal doesn't start while `org.apereo.portal.ehcache.filename` is set. A site that set it to
  avoid JGroups would otherwise connect without knowing.
* A name that `CacheFactory` doesn't know gets 1000 entries for 600 s on one server, as
  `defaultCache` gave it, and a warning.
* `uPortal-hibernate` has no source left. It stays as the parent of the dialect modules.
* No tool converts a site's `ehcache.xml`. UPGRADING has a table of the settings.

## The table timestamps

Hibernate stamps a cached query result with the start of its session, and uses it only when no table
of the query has a later time. For each change it writes two times: a mark 60 s ahead before the
change, and the current time after the commit.

The first versions copied both, and a server kept the larger one. A late message couldn't hide the
server's own change that way, but the mark stayed. In a test with two servers, the other one used its
query cache again 60.07 s after a change, and ran the query about 2200 times until then, once every
20 ms. This held for both persistence units.

Now `TimestampsStorageAccess` keeps the mark on the server that writes it, and a server stores a
received time as the time of arrival by its own clock, if that is later than what it has. In the same
test the second query after the message is a hit, for both units.

* Without the mark, another server can't keep an old result. It read that result in a session that
  started before the commit, and so before the message arrives. The time of arrival is later. Between
  the commit and the message it can still use the old result, as with every other cache.
* For the same reason a late message can't hide the server's own change. Its own commit also takes the
  time anew within the change of the entry, so a message that arrives in that moment isn't lost.
* The clocks of the servers aren't compared. The test sets one an hour ahead, and it failed while the
  sent time counted.
* A message that is never sent leaves the old result in use until the next change of the table, or
  until it expires. That is at most six hours for portlet definitions, and never for the aggregation's
  quarters, terms, group and interval settings. That takes a server that stops
  between its commit and the message. A lost message is found by the sequence numbers of the next one,
  and a merge after a split also empties the query regions, unless `clearCachesOnMerge` is off.

`TimestampsReplicationTest` runs these orders on two servers with a JGroups channel each, over the
loopback transport and not TCP. Server B applies what A sent when the test says so. With a received
time that replaces the present one, both tests of the late message failed for both units. With the
marks sent, the test of the second query failed for both.

`StylesheetUserPreferencesServiceImpl.setStylesheetParameter` queries the preferences and creates
them in one transaction when there are none. The test
`aLateMessageDoesNotHideAChangeAfterAQueryInOneTransaction` does the same steps on both units'
entities, with the message before and after the commit, and the server then sees its own row. The
service itself wasn't run in that order.

## Merge conflicts to expect

`decision-marker-loops` (MOD-I405) changes the Ehcache version of `PermissionDecisionCacheRaceTest`.
This branch rewrote that test over `TwoLinkedServers`. It doesn't touch `AuthorizationImpl` or
`DecisionCacheMarker`, whose comments still mention Ehcache.

## Still to do after other branches are merged

* `fix/decision-marker-stamps` adds a region for the marker. It needs a line in
  `cache-regions.properties` that sends removals and has no `ttl`, and `IPermissionSet` then becomes
  `cluster=removals`.

## Proposed rows for the log

* `MOD-I655` (fixed here): a removal whose key the filter refuses empties the cache on the other
  servers.
* `MOD-I656` (fixed here): after a change on one server, the others didn't use the cached queries of
  that table for 60 s.
* `MOD-I657` (fixed here): a lock that a late removal took away leaves the old row on another server
  until its `ttl`.

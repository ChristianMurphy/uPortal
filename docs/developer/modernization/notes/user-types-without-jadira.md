# String columns without Jadira

Branch `refactor/user-types-without-jadira` in uPortal, from `feat/uportal-6` at `29f02cbd4a`
(MOD-I414). uPortal-start has a branch of the same name that changes only `NOTICE`, the Renovate
file and three comments. They can merge in either order.

## Cause

The Hibernate types that MOD-I414 lists extended `AbstractSingleColumnUserType` of Jadira's `usertype.spi`, which has
no Hibernate 6 version. `global.hbm.xml` gave them names, and entities used the names in string
`@Type` annotations, which Hibernate 6 removes.

`p4-3-plan.md` section 1.5 is right that no mapping uses `qname`, `json`, `stats_json` and
`windowState`. A search of the Java code, the Hibernate files, the native queries, the import and
export code and the docs of both repositories found only their own classes, `global.hbm.xml` and
`UPGRADING-6.0.md`. The history shows the last `qname` mapping in 2011, `stats_json` in 2012 and
`windowState` in 2021. `fname` had 7 uses and `nullSafeString` 10, of which 4 were `@MapKeyType`.

## Choice

`FunctionalNameColumnConverter` and `NullSafeStringColumnConverter` are JPA attribute converters.

| | `AttributeConverter` | `UserType` |
| --- | --- | --- |
| Hibernate 6.6 | No change except the `jakarta` package | New method signatures, and `@Type(value = ...)` on every use |
| Hibernate 7.4 | No change | New method signatures again |
| Map keys | `attributeName = "key"` | `@MapKeyType` |
| Dirty checks | String equality | String equality |
| Entity, collection and natural id caches | Contain the values | Contain the values |
| Query cache | The key contains the converter, which can't be serialized | The key can be serialized |

The date and time columns of landing 8 use converters too.

## What stayed the same

* The column types and the DDL. `PersistenceUnitDdlTest` and `EffectiveMappingGoldenTest` pass
  with the files they had.
* An fname is stored as it is, and the other strings with the `_` prefix. Oracle stores an
  empty string as null, and the prefix keeps the two apart.
* Null handling: a null map value still doesn't get a row.
* Query parameters for values and for map keys, `like` patterns, sorting, dirty checks, and the
  entries of the entity, collection and natural id caches. The keys of cached queries changed (see
  "The keys of cached queries").

## What changed

* An invalid fname in a call to Hibernate gives a `javax.persistence.PersistenceException`. It was
  an `IllegalArgumentException`. Where Spring translates it, such as at a commit, it is a
  `JpaSystemException` and was an `InvalidDataAccessApiUsageException`. The message is the same. Hibernate 5.6 wraps every other exception
  of a converter in one that hides the message.
* `TenantService.fnameExists` catches `IllegalArgumentException` to find that a tenant doesn't
  exist. `JpaTenantDao.getTenantByFName` checks the fname first and throws the exception for a
  missing tenant.
* `NullSafeStringColumnConverter` reports an empty stored string as corrupted, with the message
  for a missing prefix.
* `FunctionalNameType` is no longer a Hibernate type. It keeps its static methods, which other
  modules call.
* `properties/db/global.hbm.xml` is gone. `UPGRADING-6.0.md` tells sites with their own
  `hibernate*.cfg.xml` to remove its mapping.

## The keys of cached queries

The key of a cached query contains the Hibernate type of each parameter. A type with a converter
contains `JpaAttributeConverterImpl`, which can't be serialized. `ehcache.xml` replicated 21 of
the 23 `.Query` regions. When a query ran again after a change, the replicator sent a removal with
this key. `JGroupsCachePeer` serializes the queued changes of all caches as one message, and drops
it when one key fails.

`ReplicatedKeySerializationTest` runs the DAOs of both units with the query cache on, at least one
query for each root, and tries to serialize every key:

| `ehcache.xml` before the fix | Regions with a key that can't be serialized |
| --- | --- |
| On `feat/uportal-6` at `29f02cbd4a` | `DateDimensionImpl.Query` |
| On this branch | `DateDimensionImpl.Query` and `LocalAccountPersonImpl.Query` |

The keys of the replicated entity, collection and natural id regions can all be serialized.

The `.Query` regions are local now. That needs the timestamps on every node. The aggregation unit
copied them already. `PortalDb` didn't (MOD-I426, MOD-I515), and `TimestampsReplicationTest` showed
the result: node B missed a row that node A had added. `PortalDb` copies them now, as
`feat/cache-provider-caffeine` does. `RawEventsDb` has no second-level cache.

This costs messages. Every change to a `PortalDb` table sends two timestamps, before and after the
commit. As in the aggregation unit, the clocks of the nodes have to agree. Ehcache also accepts a
time that arrives late and is older than the one it has, so a node can take a result for current
when two nodes change a table within the same second. The Caffeine branch only accepts newer
times.

The fix is one commit that applies to `feat/uportal-6` alone. It can land before the others.

### What `feat/cache-provider-caffeine` needs

This was tried in a merge of that branch at `413f6a898e` with this one, which wasn't pushed.

* `cache-regions.properties` has `cluster=invalidate` on 21 `.Query` regions. They must be
  `cluster=local`. Its channel doesn't drop a message for a key that can't be serialized. It logs a
  warning and empties the region on the other servers.
* In the merge, delete `ehcache.xml` again, and take that branch's `ClusterCacheInvalidationTest`
  and its text in place of "Your own `ehcache.xml`" in `UPGRADING-6.0.md`. Its `UPGRADING-6.0.md` says that the caches
  keep the replication of `ehcache.xml` except for the `PortalDb` timestamps. The exception goes.
* `TimestampsReplicationTest` was `AggregationTimestampsReplicationTest`. It and
  `ReplicatedKeySerializationTest` have to be rewritten for its cache manager.

Before the first change, three tests of `utils.cache` failed. After it, 218 tests of the caches,
the DAOs, the aggregation, the goldens and the Spring contexts passed, with 5 of them skipped.

## Evidence

* `StringColumnTypesTest` passed with the old types first and passes unchanged with the converters.
  Only the test for the exception types came later. It runs on the database of the build, which
  makes the DB integration run check it on all six vendors.
* All JVM tests of all modules: 2807, of which 101 are skipped and none fail. No golden file changed.
* `spotbugsMain` and `spotlessCheck` pass on every module.
* The WAR has 240 jars and no Jadira jar.
* Seeded faults, each reverted. Without the key converter on `JpaTenant.attributes`, three tests of
  `StringColumnTypesTest` fail. Without the key converters of the layout entities,
  `EntityRoundTripGoldenTest` fails for the portal unit in every zone. `EffectiveMappingGoldenTest`
  passes in both cases, because it doesn't record converters of map keys.
* `:uPortal-webcomponents:vpTest` failed on this machine because Playwright couldn't start its
  browser. This branch doesn't change that module.

## What is left

* Some string `@Type` names remain. They are `org.hibernate.type.StringType` twice in
  `PortletPreferenceImpl`, and `class` in `PersistentPortalEvent` and `PersistentAnalyticsEvent`.
  Hibernate 6 can't read them.
* `commons-math3` is an `api` dependency of uPortal-rdbm that no class there uses now.
  uPortal-portlets needs it through that module.

## Proposed rows

* **MOD-I414**: done on this branch. Attribute converters replace the types that mappings
  use. The other four types, `global.hbm.xml` and Jadira are gone.
* **MOD-I?**: four string `@Type` names (see above) must go before Hibernate 6. Those on
  `PortletPreferenceImpl` can probably be deleted, because a `String` has this type by default. The
  two `class` ones need a converter or `@JavaType`, and the event tables are large, which makes
  their stored text matter. Open.
* **MOD-I426, MOD-I515**: fixed on this branch. `PortalDb` copies its timestamps, and no `.Query`
  region replicates.
* **MOD-I?**: a cached query with a converter in its key broke the replication of other caches.
  `DateDimensionImpl.Query` had this fault on the integration branch. Fixed on this branch.
* **MOD-I?**: `commons-math3` belongs in the modules that use it. Open.

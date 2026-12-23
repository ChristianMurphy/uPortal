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
| Second-level cache | Holds the entity's values | Holds the entity's values |

The date and time columns of landing 8 use converters too.

## What stayed the same

* The column types and the DDL. `PersistenceUnitDdlTest` and `EffectiveMappingGoldenTest` pass
  with the files they had.
* An fname is stored as it is, and the other strings with the `_` prefix. Oracle stores an
  empty string as null, and the prefix keeps the two apart.
* Null handling: a null map value still doesn't get a row.
* Query parameters for values and for map keys, `like` patterns, sorting, dirty checks, and the
  entries of the second-level and natural id caches.

## What changed

* An invalid fname in an entity or a query gives a `javax.persistence.PersistenceException`. It was
  an `IllegalArgumentException`. The message is the same. Hibernate 5.6 wraps every other exception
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

## Evidence

* `StringColumnTypesTest` (13 tests) passed with the old types first and passes unchanged with the
  converters. It runs on the database of the build, which makes the DB integration run check it on
  all six vendors.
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
* **MOD-I?**: `commons-math3` belongs in the modules that use it. Open.

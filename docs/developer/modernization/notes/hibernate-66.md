# The step to Hibernate 6.6

Study from staging of landing 39 (`15839562c1`), with Hibernate 5.6.15 replaced by 6.6.59 and nothing
else changed at first. Then the code was ported roughly, to see the next failure behind each one.
Failing tests went from about 148 to 30 of 3,309. The schema can remain the one of 5.17.

## What doesn't compile

92 errors in 17 main files, and about 10 more in 6 test files.

| Where | Errors | When |
| --- | --- | --- |
| The dialects in `uPortal-hibernate4-dialects` | 32 | with 6.6 |
| `PortalDialectResolver`, `JdbcDateTimeTypeContributor` | 16 | with 6.6 |
| `MetadataSchemaTool`, `StaleCollectionReloadIntegrator` | 14 | with 6.6 |
| `PostgreSQL81Dialect` in the portlet DAOs | 12 | on 5.6 |
| A string in `@Type` | 8 | on 5.6 |
| Removed cache, metadata and scroll calls | 6 | on 5.6 |
| `HibernateStyleCounterStore` | 3 | on 5.6 |

The last error came from the class path of the study. The second-level cache compiles unchanged.

## Changes on 5.6 in this branch

* **PAGS test groups.** `PersonAttributesGroupTestGroupDefinitionImpl` had a generated `hashCode` that
  reads its tests. Hibernate puts the test group in a set while it reads them. Hibernate 6.6 then
  caches the tests as empty, and the second read of a group doesn't find them. The generated `equals`
  and `hashCode` are gone. Hibernate 5.6 doesn't have the problem.
* **`PortletList`.** The hash of a list included its items, and the hash of an item includes its list,
  so a list with items had no hash at all. The items are no longer part of it.
* **Constructors.** 39 of 64 entities had a private constructor without arguments. Hibernate 6.6 can't
  create a proxy of them. `EntityConstructorsTest` refuses a new one.
* **New or stored.** `ClusterMutex` started with version 0 and `Evaluator` with the id -1. Hibernate
  6.6 takes such an object for a stored one and refuses to store it.
* **`UniqueStringsSegment`.** `updatable = false` on the column of an element collection stops the
  events persistence unit from starting on 6.6.
* **`@Type`.** No entity has a string there any more. The columns keep their types.
* **Ratings.** `JpaMarketplaceRatingDao` built a second definition with the id of the stored one.
  Hibernate 6.6 refuses it in a query. The DAO now uses a reference to the stored definition.
* **`PAREN_TYPE`.** 6.6 would make the column `tinyint` or `smallint`. A converter keeps the integer.

The DDL of all seven databases is unchanged. The round trip golden of `PortalDb` changes.
Equal test groups of one PAGS group were stored as one row. Now each has a row of its own: the golden
has 12 rows of `UP_PAGS_TEST_GROUP` where it had 10, and the ids after them move. The result of the
group is the same, because one matching test group is enough.

## The schema on 6.6

`PersistenceUnitDdlTest` finds the same tables, columns and sequences on all seven databases. Without
settings, 6.6 would change these:

| 5.6 | 6.6 | Kept by |
| --- | --- | --- |
| `timestamp` for an `Instant` | `timestamp with time zone` on PostgreSQL and Oracle | `hibernate.type.preferred_instant_jdbc_type=TIMESTAMP` |
| `longtext` for a CLOB on MySQL and MariaDB | `text`, which ends at 64 KB | own dialect |
| No check constraints | Checks on enums, and on booleans on Oracle | own dialect |
| Unique keys with uPortal's names | Unique columns without names | own dialect |
| `date` for a time on Oracle | `time` | own dialect |
| `UK_` names of natural ids | Other names | one line in `PortalImplicitNamingStrategy` |

The 6.6 step has to decide about the following columns. The one-to-one columns `PORTLET_PREFS_ID` (two tables) and
`UNIQUE_STRINGS_ID` (two tables) get a unique key each. The mapping can't refuse it, because only
`@OneToOne` has `orphanRemoval`, so the dialect layer has to leave the four keys out until the 6.0
schema. The two `varchar(100000)` columns of the portlet preferences become `mediumtext` on MySQL and
MariaDB and need `longtext`.

On PostgreSQL 16, 6.6 worked with a schema that 5.6 had created, and `pg_dump` showed the same schema
before and after.

## What is still open for 6.6

* `StaleCollectionReloadIntegrator` needs a new way to know whether a collection came from the cache.
* `[` in the search for a portlet on SQL Server is no longer escaped, because the older dialect that
  uPortal uses isn't a subclass of `SQLServerDialect`.
* The account search sends its pattern without the prefix of the string columns. The DAO has to add it.
* `uPortal-hibernate3-dialects` and `uPortal-hibernate4-dialects` have to stay as they are. Portlets
  that uPortal-start deploys contain them. The dialects for 6.6 need a module of their own.
* `hibernate.criteria.copy_tree=false` belongs to the step.
* The tests of `uPortal-webapp` need more than the 512 MB of heap that Gradle gives them. They pass with
  1 GB.
* 6.6 no longer returns an account more than once from the eager join (MOD-I143). The goldens have to
  change for that.

Not tested: a running portal, a copy of a 5.17 database, the database upgrade harness, and servers other
than HSQLDB and PostgreSQL.

## Spring 7

A small program with an entity manager factory, a transaction and a query ran on these pairs.

| | Hibernate 5.6.15 | Hibernate 6.6.59 | Hibernate 7.4.18 |
| --- | --- | --- | --- |
| Spring 6.2.19 | works | works | works |
| Spring 7.1.1 | works | needs JPA 3.2 and `entityManagerFactoryInterface` | works |

So Hibernate doesn't decide the order. Spring supports only some of these pairs officially.

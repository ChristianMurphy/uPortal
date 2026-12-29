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

## The step itself

The branch follows `refactor/hibernate-6-ready-entities` and `refactor/hibernate-6-ready-infrastructure`.
The fixes of the PAGS import and of the portlet entity also work on Hibernate 5.6 and can be merged before the rest. The other commits have to be
merged together. After the version alone, tests of the cached portlet lifecycle fail until the listener follows.

* **Dialects.** `uPortal-hibernate6-dialects` has one dialect for each database. It declares the 5.17
  schema, and it leaves out the unique keys of the four one-to-one columns until the 6.0 schema. The
  dialects are meant for the minimum versions of 6.0 (ADR 0009): PostgreSQL 18, MySQL 9.7, MariaDB
  12.3, SQL Server 2025 and Oracle 23.26.
  `uPortal-hibernate3-dialects` and `uPortal-hibernate4-dialects` stay as they are, because portlets
  that uPortal-start deploys contain them.
* **Cache between servers.** Hibernate 6 puts the column value of a natural id in its cache key. For the
  date and time dimensions that is a `java.sql.Date` or `java.sql.Time`. `InvalidationChannel`
  doesn't accept these two classes, because uPortal never deletes a dimension row and so never sends
  such a key. If a site's own code deleted one, the other servers would refuse the key and empty that region. Their
  log would have the warning "Can't read a key or value of" with its name.
* **Portlet lifecycle.** `StaleCollectionReloadIntegrator` looks for the rows of the cached ids before
  Hibernate fills the collection, because Hibernate 6 can't read a collection again after a failure.
  It needs as many statements as 5.6: none when everything is cached.
* **Searches.** The account search adds the prefix of the stored values itself. The portlet search
  escapes `[` on SQL Server by the parent class of all its dialects.
* **Merge.** Hibernate 6.6 throws an `OptimisticLockException` if it merges a detached entity whose row
  is gone. In a request nothing is detached, because the filter keeps one entity manager open. These
  places can meet the exception:
  * The import of a PAGS group that exists already failed, and left the group without its tests. The
    helper no longer deletes the test groups that the mapping deletes.
  * The delete of a portlet entity in a portlet's thread failed on 5.6 as well, with another exception.
    The DAO now ignores an entity that is gone.
  * `PortletMaintenanceScheduler` inserted a portlet again that was deleted while it ran. Now its run
    fails, and the next one continues without that portlet.
* **Plans.** `hibernate.criteria.copy_tree=false` keeps the plans of the Criteria queries in the cache.
* **Goldens.** Hibernate 6 returns an account once, where 5.6 returned it again for each attribute
  (MOD-I143).
* **Average ratings on SQL Server.** 5.6 sent `avg(RATING)`, which is an integer there, so the
  average lost its decimals. 6.6 casts the column first, and SQL Server now returns the
  same average as HSQLDB.
* **Constraint violations.** They arrive without a `PersistenceException` around them. The Hibernate
  exception is a `PersistenceException` itself now, so the callers that catch one still do.
* **NULL at the end of a list.** Where the last rows of a list of strings hold NULL, 5.6 read them as
  null and 6.6 leaves them out. The rows stay in the table. A NULL before another value is read as null by
  both. Only the lists of preference values and of the attribute values of a local account have an order.
  Both store a prefix before each value, so an empty string isn't NULL on Oracle either, and
  a portlet gets the same answer from both versions. `EntityRoundTripGoldenTest` stores the values without
  the prefix, and expects the shorter list on Oracle. Sets and maps leave out NULL in both versions.
* **`PortletDefinitionDeleteRaceTest`.** Where the database takes an array, 6.6 reads all definitions with
  one statement. The test accepts a list with the portlet that was deleted during the read. It still
  fails when the read throws.
* **Heap of the tests.** With 512 MB, the tests of `uPortal-webapp` spent 100 seconds in 272 full
  collections. They now have 1 GB.

The 3,323 tests ran without a failure on HSQLDB. The tests of the DAOs and goldens also ran on PostgreSQL 16.

### On a running portal

These runs used uPortal-start of the same day and PostgreSQL 16, because no PostgreSQL 18 was at hand.

* **A database that 5.17.9 created.** The migration equivalence test read back the same data, 277 files
  without a difference. `pg_dump -s` gave the same file before and after 6.6 used the database. The
  schema snapshot matched the one of 5.17.
* **The Playwright tests** on that kind of database: 694 passed at the first try, and 9 that need the
  locale `ar-XB` were skipped.
* **A cluster of two portals.** All checks of `tests/cluster/cluster.sh` passed. The nodes read
  every batch of cache changes they received.
* **Query budgets** on a fresh HSQLDB: each of the 14 requests ran as many statements as its budget
  or fewer.
* **Raw events on PostgreSQL.** 6.6 aggregated 44 events that 5.17.9 had written, and purged their rows.
  The text column still has only the number of the large object. A purge leaves the large objects in
  the database, with 5.17.9 as well.
* **A second import** of `data/base` and `data/quickstart` of uPortal-start. It failed for the
  PAGS groups with tests. The test of the fix does the same import.
* **An old class name in `hibernate.dialect`** stops the start of the portal with a
  `ClassNotFoundException` in the log.
* **The log.** At each start Hibernate logged warning HHH90006001 for the setting
  `hibernate.type.preferred_instant_jdbc_type`, because the setting may still change. `logback.xml` now
  leaves out the category `org.hibernate.orm.incubating`, which has no other message.

## Spring 7

A small program with an entity manager factory, a transaction and a query ran on these pairs.

| | Hibernate 5.6.15 | Hibernate 6.6.59 | Hibernate 7.4.18 |
| --- | --- | --- | --- |
| Spring 6.2.19 | works | works | works |
| Spring 7.1.1 | works | needs JPA 3.2 and `entityManagerFactoryInterface` | works |

So Hibernate doesn't decide the order. Spring supports only some of these pairs officially.

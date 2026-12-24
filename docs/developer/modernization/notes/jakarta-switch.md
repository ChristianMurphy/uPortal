# The switch from javax to jakarta (P6-1)

Branch `build/jakarta-switch` in uPortal, from `feat/uportal-6` at `5b6b741ad4`. The half in uPortal-start
is P6-2. The trial it repeats is `notes/jakarta-trial.md` on `chore/jakarta-trial`.

Changes that also work on `javax` are on `refactor/before-jakarta`, and went in with landing 36. This branch
had copies of its commits before it took in that landing.

## Versions

| Library | Before | Now |
| --- | --- | --- |
| Spring Framework | 5.3.39 | 6.2.19 |
| Spring Security | 5.8.16 | 6.5.11 |
| Spring Session, Spring Data Redis | 2.7.4, 2.7.17 | 3.5.7, 3.5.13 |
| Spring LDAP | 2.4.4 | 3.3.8 |
| Spring Web Flow | 2.5.1 | 3.0.2 |
| Hibernate | `hibernate-core` 5.6.15 | `hibernate-core-jakarta` 5.6.15 |
| Servlet API | 3.1.0 | 6.0.0 |
| Tomcat in the tests | 9.0.124 | 10.1.63 |
| CAS client | 3.6.2 | 4.0.4 |
| JAXB | 2.3 | 4.0 |
| Thymeleaf | `thymeleaf-spring5` 3.1.7 | `thymeleaf-spring6` 3.1.7 |
| Lettuce | 6.1.10 | 6.6.0 |

They are the trial's versions, and on 2026-12-23 no newer patch release existed. Lettuce is the
exception. The trial used 6.9.0, and 6.6.0 is the one that Spring Data Redis 3.5 is built against.

## What differs from the trial

* The rename script has rules for Thymeleaf, which the admin pages brought.
* The copied Spring classes for Ehcache, the excludes for `hibernate-ehcache` and the `javax`
  transaction jar aren't needed, because Ehcache is gone. The exclude for a second dom4j isn't either,
  because uPortal uses dom4j 2 now.
* The WAR had a second copy of the JAXB core classes, from the runtime of the JAXB plugins. It is
  excluded, and so are the Servlet and EL APIs that Jakarta Tags brings.
* The trial deleted the tests that compare the copied resource-server and person-directory classes
  with their originals. Here they keep the expected values, as their notes ask. The same tests passed
  on the `javax` branch beside the comparison.
* `determineTransactionManager` isn't a run-time break any more. Since
  `TransactionManagerCachingTransactionInterceptor` is gone, the old override still works on Spring
  6.2, and Spring 7 removes it.
* CC/PP is gone from uPortal and from Pluto, not only the call to its factory (owner, 2026-12-24).

## SpotBugs covers less than before

FindSecBugs 1.14.0, the newest release, lists sinks and sources by class name in text files. Some name
`javax.servlet` only:

| Rule or file | On `jakarta` |
| --- | --- |
| `REQUESTDISPATCHER_FILE_DISCLOSURE` | finds nothing |
| `TRUST_BOUNDARY_VIOLATION` (attribute and value) | finds nothing |
| `HTTP_RESPONSE_SPLITTING` | misses the servlet response |
| `XSS_SERVLET` | finds `PrintWriter`, misses `ServletOutputStream` and the text of `sendError` |
| `taint-config/java-ee.txt` | what a request returns isn't known any more. This affects every rule that follows data from a request |

The first sign was `AdminPageView`. SpotBugs called its suppression of
`REQUESTDISPATCHER_FILE_DISCLOSURE` unnecessary, and it is gone. A passing run on `jakarta` says less than
one on `javax` did. FindSecBugs reads more files of this kind from its `customconfigfile` properties.
The branch `build/findsecbugs-jakarta` gives it `jakarta` copies and has a seeded fault for each rule. It
isn't part of the switch.

## The first run of all tests

3,243 tests ran and 133 failed, from 4 causes. All are in test code:

| Failures | Cause | Does a site see it? |
| --- | --- | --- |
| 122 | the admin page tests send the plain CSRF token, and Spring Security 6 expects a masked one by default | no. The portal sets its handler itself |
| 6 | Mockito can't spy on Spring 6.2's bean factory on JDK 21 | no |
| 5 | the message of a nested Spring exception leaves out its cause | in logs. The first line of a failed start no longer has the reason. The `Caused by` lines below it do |

The fixes also work on `javax` and are on `refactor/before-jakarta`.

## Second-level cache in a running portal

The trial kept Ehcache, so this was the largest open question. The region factory on Caffeine works
with `hibernate-core-jakarta` 5.6.15. On Tomcat 10.1.63 and JDK 21, with uPortal-start's `portalInit` data on
HSQLDB, six sign-ins gave hits in 79 of the 181 caches. Some of them:

| Region | Hits | Misses |
| --- | --- | --- |
| `PortletDefinitionImpl` | 456 | 186 |
| `PortletDefinitionImpl-NaturalId` | 456 | 186 |
| `PortletDefinitionImpl.parameters` | 456 | 0 |
| `PortletPreferenceImpl` | 528 | 0 |
| `PermissionActivityImpl` | 343 | 0 |

The 27 warnings HHH000207 at startup are the ones `notes/hibernate56.md` counted on `javax`.

## Error codes on SQL Server (MOD-I691)

DB integration run 51472941839 at `1a286da43` passed on PostgreSQL 18, MariaDB 12.3, MySQL 9.7 and Oracle 23. On
SQL Server 2025 the layout store tests failed, because their context didn't start:
`Invalid object name 'UP_USER'` came as an `UncategorizedSQLException`, and `DatabaseMetaDataImpl`
catches `BadSqlGrammarException`. The portal does the same at its first start on an empty
database.

Spring 6 goes by the SQL state alone, unless a file `sql-error-codes.xml` is at the root of the class
path. `uPortal-utils-core` now has an empty one. Spring then reads its own list of vendor codes, as Spring 5
did. `SqlErrorCodesTest` fails without the file on Spring 6.2. On Spring 5.3 it passes either way. The
trial ran on HSQLDB and PostgreSQL only, and there the SQL state is enough.

Run 51475084690 at `dcf428e` has the file, and all five databases pass.

Other code that goes by the kind of exception, from reading it:

* `JdbcAuthDao` ignores a `DataIntegrityViolationException` when two servers create the JGroups token at
  once. `DuplicateKeyException` is a subclass of it.
* `DataSourceSchemaExport` treats every exception alike, except for a failed `drop constraint`, which it
  only logs. `HibernateDbLoader` stops at a `NonTransientDataAccessResourceException` and collects the others.
  With the file, both get the types they got on Spring 5.3 for each code in Spring's list.
* `UserAccountHelper`, `PortletListRESTController` and `PortletEntityRegistryImpl` catch exceptions of JPA
  calls. Hibernate sorts those itself, and the file has no part in it.

## A portal with uPortal-start's branch

uPortal `1a286da43`, uPortal-start `202b341`, Tomcat 10.1.63, JDK 21, HSQLDB, Chromium 1243 with about
4 GB of memory available:

| Step | Result |
| --- | --- |
| `portalInit` | passes, with the 14 other WARs transformed |
| `tests/ux/admin` and `tests/ux/auth` | 143 passed, without retries |
| `tests/api` | 93 passed, without retries |
| `tests/ux/smoke`, `portlets`, `skin` and `i18n` | 403 passed, 9 skipped, without retries |
| `dataExport` of every type | passes. The layout that failed in the trial isn't a failure any more |
| `dataImport` of that export | 1 file fails, as on `javax` (below) |

The file that fails is the layout of a test user. `layout-json-impersonation.spec.ts` gives the user a
portlet and then deletes the portlet. The export writes the placeholder `DLMStaticMissingChannel` for it,
and the import refuses that name. `notes/dlm-layout-store.md` describes this. I exported and imported such
a layout in a temporary test on `refactor/before-jakarta` and on this branch. Both refuse it with the same message.

After that import, a second export differs in 10 files, for two reasons. Both are in code that this
branch only renamed, and I left them alone:

* 7 portlet definitions lost the users who may subscribe to them. The export writes them as `<user>`,
  and `PortletDefinitionImporterExporter` reads only the `<group>` elements (MOD-I155).
* The 3 stylesheet descriptors have the default value of each property as its description. When an
  import updates a descriptor, `StylesheetDescriptorImpl` line 320 copies `getDefaultValue()` into the
  description.

## Admin pages by hand

The browser specs don't open every step of the admin pages. I worked through these on the same portal, with
accents and other scripts in the names. All of them worked:

* **Custom groups:** a name that is too short, include and exclude lists, going back, the review, saving, and
  the new group's page.
* **Groups:** a new group with an empty name first, editing its details and its members, its permissions,
  and deleting it.
* **Permission editor:** searching and choosing a person, granting and taking back a permission. The warning
  before administrators lose the right to everything appears, and Cancel doesn't store the change.
* An unknown group answers 404, and an unknown draft leads back to the start.

The page of a tenant's action wasn't opened, because no tenant or action is set up. The address of an admin
page with a slash at the end answers 404. No earlier release has these addresses, and the filter for the
slash covers only `/api`. `/s/{service}/` has a
mapping of its own.

Every error in `portal.log` after the specs came from what a spec did. Examples are a query that fails on
purpose and a request that was still running at sign-out.

## After the review

* `/s/{service}/` answered 404. `PortletRedirectionController` maps the slash now.
* An encoded letter in the servlet's part of an address, such as `/%61pi/groups`, answered 500. Spring
  can't tell the servlet's part of such an address. `PortalHttpFirewall` refuses it with 400.
  Before the switch the address worked.
* An encoded letter in the name of an admin page, such as `/admin/%70ortlet-admin`, answered 404.
  `AdminPageCondition` decodes the name now.
* I sent 336 addresses with encoded characters to a portal on `javax` and to this one, as a guest and as an
  administrator. Apart from the servlet's part, only an address with `%FF`, which isn't UTF-8, gets another
  answer. Tomcat 10.1 refuses it with 400.
* `@EnableRedisHttpSession` means a repository without session events since Spring Session 3.
  `RedisSessionConfig` uses `@EnableRedisIndexedHttpSession`, which is the old one.
* With sessions in Redis, `HttpSessionDestroyedEvent` never arrived before the switch, because Spring Session
  only calls listeners that are Spring beans, and `HttpSessionEventPublisher` was only in `web.xml`.
  `RedisSessionConfig` declares it as a bean now. On a portal with a real Redis, a sign-out and an
  expired session each removed the portlet output that was cached for the session.
* A session that the repository without events stored can be read, changed and deleted by the other one,
  and a user could sign in with it.

## Not tested here

* Two servers, CAS, the HTTP replay, the query budgets and the migration equivalence. uPortal-start's
  workflows cover them.
* LDAP and SMTP against real servers.
* A running portal on a database other than HSQLDB. DB integration run 51475084690 ran uPortal's own tests on
  the five others.

CI run 51475083863 at `dcf428e` passed on JDK 21 and 25, with SpotBugs in the JDK 21 job.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-D? | CC/PP support is dropped in 6.0, because its API has no Jakarta release. Portlets get null, as they did without a CC/PP library (owner, 2026-12-24). |
| MOD-I? | The Caffeine region factory works with `hibernate-core-jakarta` 5.6.15 in a running portal. |
| MOD-I? | On `jakarta`, FindSecBugs 1.14.0 finds nothing for `REQUESTDISPATCHER_FILE_DISCLOSURE` and `TRUST_BOUNDARY_VIOLATION`, and less for `HTTP_RESPONSE_SPLITTING`, `XSS_SERVLET` and every rule that follows data from a request. **Open**, to do before 6.0 is released: give it `jakarta` copies of its files, with one seeded fault for each rule that shows the copy works. |
| MOD-I? | Importing a stylesheet descriptor that exists already replaces the description of each property with its default value (`StylesheetDescriptorImpl` line 320). Not related to Jakarta. Open. |
| MOD-I? | With sessions in Redis, the portal never heard that a session ended, so the cached private output of its portlets stayed until it expired. Older than the switch. **Fixed** with `HttpSessionEventPublisher` as a bean in `RedisSessionConfig`. |

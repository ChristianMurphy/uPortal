# The switch from javax to jakarta (P6-1)

Branch `build/jakarta-switch` in uPortal, from `feat/uportal-6` at `5b6b741ad4`. The half in uPortal-start
is P6-2. The trial it repeats is `notes/jakarta-trial.md` on `chore/jakarta-trial`.

Changes that also work on `javax` are on `refactor/before-jakarta`, which is merged into this branch.
It can be merged into the integration branch first.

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

FindSecBugs 1.14.0, the newest release, lists some of its sinks and sources under the `javax.servlet`
names only. They are the files for `REQUESTDISPATCHER_FILE_DISCLOSURE`, `HTTP_RESPONSE_SPLITTING`, the two
`TRUST_BOUNDARY_VIOLATION` rules, XSS in servlets and in JSPs, and `taint-config/java-ee.txt`, which says
what a request returns. So these rules no longer see uPortal's servlet code. The first sign was
`AdminPageView`: SpotBugs called its suppression of `REQUESTDISPATCHER_FILE_DISCLOSURE` unnecessary, so
it is gone. A passing run on `jakarta` says less than one on `javax` did. FindSecBugs reads more
files of this kind from its `customconfigfile` properties, so uPortal could give it `jakarta` copies.
That isn't done here.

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

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-D? | CC/PP support is dropped in 6.0, because its API has no Jakarta release. Portlets get null, as they did without a CC/PP library (owner, 2026-12-24). |
| MOD-I? | The Caffeine region factory works with `hibernate-core-jakarta` 5.6.15 in a running portal. |
| MOD-I? | FindSecBugs 1.14.0 lists the sinks for XSS, response splitting, trust boundaries and request dispatchers under `javax.servlet` only, so these rules don't see uPortal's code on `jakarta`. Open. |

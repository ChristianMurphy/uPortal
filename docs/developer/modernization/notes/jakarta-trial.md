# Trial of the whole portal on Jakarta

Branch `chore/jakarta-trial` in uPortal, from `feat/uportal-6` at `29f02cb`, and in uPortal-start,
from `835cb4c`. The trial won't be merged. Its products are the rename script, the list of what
breaks, and the measurements below.

## Answer

uPortal runs on Spring 6.2.19 with `hibernate-core-jakarta` 5.6.15 on Tomcat 10.1.63 and JDK 21.
This answers the question of MOD-D59. With uPortal-start, the portal boots with the
14 other bundled WARs converted, and 467 of the project's Playwright tests pass. None fails because
of Jakarta. The unit tests pass too. No failure came from Hibernate, apart from two extra jars on the
class path.

The script renames about 816 files. After it, the switch took 15 commits by hand. They change about 80
files and add about 170 lines, without the copied Spring classes. Most of that can be done on `javax`
today (see the ranked list).

**The portlet flows can cross as they are.** The copied Portlet MVC and Web Flow classes needed one
changed line. The 26 flows needed none. ADR 0012 doesn't have to come before the switch.

## What was not tested

* The replay against 5.17, the query budgets and the other checks of uPortal-start. I didn't run its
  CI: it runs the portal on JDK 11, which can't load Java 17 class files.
* CAS sign-in, LDAP, Redis sessions, SMTP, Soffit, a cluster, JDK 25, and every database but HSQLDB.
* The 9 right-to-left specs, which need `-PtestPortalLocales`.
* Flows and steps that neither the specs nor the list under "ADR 0012" cover.
* SpotBugs, Spotless and the ArchUnit freeze check in CI. I didn't read a CI run.

## Evidence

| Step | Result |
| --- | --- |
| `compileJava`, all modules | passes |
| `test`, all modules, JDK 21 | 2,186 tests, 0 failures, 51 skipped. The unchanged `javax` branch runs 2,200 and skips the same 51. The other 14 are in the 3 classes I deleted. `uPortal-webcomponents:vpTest` can't start here, because Chromium 1248 is missing (MOD-I373) |
| `:uPortal-webapp:war` | passes |
| Schema creation through `PortalShell` | passes, three persistence units |
| Data import through `PortalShell` | passes. Cernunnos 1.4.0 ran its scripts for groups, entity types, permission sets and profiles |
| Boot on Tomcat 10.1.63 | starts in about 17 seconds, as the `javax` portal does on 9.0.124 |
| Sign-in, `session.json`, portal page | pass. The session id changes at sign-in |
| CSRF | a POST without the token gets 403, and with the token it passes |
| uPortal-start `portalInit` | passes with `-PjakartaTransform`: 14 WARs converted and deployed, and the data of uPortal, Calendar, NewsReader, Announcements and SimpleContent imported |
| Playwright, `tests/api` and `tests/ux/smoke` | 263 passed, 0 failed |
| Playwright, the other `tests/ux` directories | 204 passed, 9 skipped (Chromium 1243) |
| `dataExport` | 93 portlet definitions and 12 layouts. One layout fails, and the `javax` build fails on it with the same error. The 12 files are the same from both |

The rows above `portalInit` come from a plain Tomcat with a small data set of my own, before I had
access to uPortal-start.

`popular-portlets.spec.ts` failed once. Specs that ran earlier in the same database had added portlets
to its list, and the row it looks for moved to page 2. After I cleared those rows, its 11 tests passed.
They are part of the 204.

**Control.** I ran the unchanged `javax` branch on Tomcat 9.0.124 and JDK 11 against the same
database, and requested the same 70 or so pages and REST addresses from both. The differences:

* `X-XSS-Protection` is `0`. It was `1; mode=block`. Security 6 changed its default.
* The error page of an unknown API address now names the address ("No endpoint GET ...").
* `/uPortal/api/portlet/%2e%2e/x` answers 400. It was 500.
* The first request after sign-in no longer gets a second new session id. So the filter that did it
  belongs to Spring Security 5.8, which was the open question of MOD-I518. Sign-in itself still
  changes the id in both.

The browser steps below gave the same result on both portals.

## Failures by class

"Shows" says when a developer would notice.

| Class | Count | Shows | Cause and fix |
| --- | --- | --- | --- |
| `determineTransactionManager` | 1 cause, 98 of the 128 failed tests | first DAO call | Spring 6.2 calls a new method with the target class, and the old one returns null. uPortal overrides the old one, so it compiles and every DAO call throws `NullPointerException`. Override the new method, and delete the caching parent class |
| CSRF token | 1 cause, 26 failed tests | first POST | Security 6 expects a masked token. Set `CsrfTokenRequestAttributeHandler` |
| `intercept-url` without `access` | 1 line | boot | Security 6 refuses it. Say `access="permitAll"` |
| Injection by generic type | 10 places in 8 files. 1 failed, and I found the others by reading | first request to the REST servlet, or first use of the portlet | Spring 6.2 matches type arguments strictly. The beans are typed `LoginAggregationDao<LoginAggregationImpl>`, and the callers ask for `LoginAggregationDao<LoginAggregation>`. Ask for `<? extends LoginAggregation>` |
| Message of a nested exception | 3 failed tests and 1 more | log output | `NestedRuntimeException.getMessage()` leaves out the cause since Spring 6. The schema tool logged it, and now asks for the most specific cause |
| `@Required` | 26 files, 2 XML files | compile | removed in Spring 6 |
| `Assert` without a message | 20 calls, 13 files | compile | removed in Spring 6 |
| Servlet methods that Servlet 6 removed | 9 wrapper classes | compile | `encodeUrl`, `encodeRedirectUrl`, `setStatus(int, String)`, `isRequestedSessionIdFromUrl`, `getRealPath` on the request. Delete the overrides |
| New servlet methods | 4 classes | compile | `isReady` and `setWriteListener` in Pluto's 3 streams, and 3 methods on the request wrapper. It also has to pass on `getHttpServletMapping`, which compiles without it |
| `TaskScheduler` | 1 file | compile | `Instant` and `Duration` in place of `Date` and `long` |
| `HttpStatus.series()` | 3 calls, 2 files | compile | `is2xxSuccessful()` |
| XJC's Ant task | 1 build file | build | with JAXB 4 it finds the runtime of two class loaders. Run XJC in its own JVM |
| CC/PP API | 1 file | compile | its `ProfileFactory` names a `javax.servlet` request and has no Jakarta release. The service now returns null, as it does today, because uPortal has no CC/PP library |
| Second copy of classes in the WAR | 2 jars | random, at run time | `hibernate-ehcache` brings the `javax` `hibernate-core`, and `hibernate-core-jakarta` brings dom4j 2.1.3 beside 1.6.1. Exclude both |
| Tests that compare with the `javax` jars | 2 classes | compile | deleted, as their notes plan |

Found on the way, and not caused by Jakarta: `AttributeSwapperHelperImpl` puts a map's `keySet()`
on the user. That set isn't serializable, so every flow the user opens later in the session fails with
`SnapshotCreationException`. A copy in a `LinkedHashSet` fixes it.

## Ranked list: do these on `javax` now

First the ones that compile and then fail at run time, because they would cost the most time at the
switch.

1. **Delete `TransactionManagerCachingTransactionInterceptor`.** Spring 5.3 already caches the
   managers (`TransactionAspectSupport.transactionManagerCache`). Only one
   signature is then left for the switch, in `DialectAwareTransactionInterceptor`.
2. **Set the CSRF request handler and `access="permitAll"`** in `securityContext.xml`. I ran both on
   the `javax` portal: sign-in works, and a POST gets 403 without the token and passes with it.
   Set the handler in the 10 tests that build a `CsrfFilter` too.
3. **Inject the aggregation DAOs through a wildcard** (8 files).
4. **Log the most specific cause** in `DataSourceSchemaExport`, and look for other log lines that
   print `getMessage()` of a Spring exception.
5. **Remove `@Required`** (26 files) and its post processor. A property that isn't set then no longer
   stops the boot. Check the setters that a site configures, such as `UrlMultiServerNameCustomizer`.
6. **Give each `Assert` call a message** (13 files).
7. **Finish the switch to Caffeine.** It removes the 5 Spring classes I had to copy, the `javax`
   transaction jar and the second `hibernate-core`.
8. **Run XJC in its own JVM** (1 build file).
9. **Compile Pluto against Servlet 3.1** in place of 2.4, and add the two stream methods.
10. **Set `X-XSS-Protection` explicitly**, so the switch doesn't change it. The owner may prefer `0`.
11. **Use `is2xxSuccessful()`** (2 files) and **drop the CC/PP factory call** (1 file).
12. **Exclude `javax.mail:mail` and `javax.activation`** from Cernunnos. Today they give way to
    uPortal's own version. After the switch the names differ, and mail 1.4.1 comes back into the WAR.
13. **Delete the overrides of the old servlet methods** last. A portlet that still calls them on a
    uPortal wrapper would get the container's answer.
14. **Raise the class files to Java 17** when the runtime allows it.

The rename and the library versions wait for the switch. So do the scheduler, the three new request
methods and the signature of item 1.

## ADR 0012: the cost of carrying the portlets across

| Measure | Spring 6.2.19 and Web Flow 3.0.2 | Spring 7.0.11 and Web Flow 4.0.1 |
| --- | --- | --- |
| Copied code | 86 files, 13 of them for Web Flow, 13,895 lines | the same |
| Compile errors | 1 | 3 |
| Files and lines changed | 1 file, 1 line | 2 files, 3 lines |
| Flow definitions changed | 0 of 26 | not run |
| Ran in a portal | yes | no, compiled only |

Web Flow 3.0.2 removed 2 of the 429 classes in `spring-webflow` and `spring-binding` 2.5.1:
`AjaxTiles3View` and `FlowAjaxTiles3View`. uPortal doesn't use Tiles. Web Flow 4.0.1 has the same
classes as 3.0.2.

Of the 29 portlets I opened, 27 show their content. SQL Query needs a configured query, and Dynamic
Respondr Skin only writes a link tag. In a browser (Chromium 1243) these steps passed:

* `locale-selector`: choose French, save, and go back to English
* `user-manager` into `edit-account`: the form binds, and a wrong confirmation shows its message.
  Saving stores the account, and then the details page fails, on the `javax` portal too
* `self-edit-account`: edit and save
* `portlet-manager` into `edit-portlet`: choose a type and go to the summary, which shows the validation
  errors
* `groups-manager` and `permissions-administration`: open the next page
* `attribute-swapper`: save

So the reasons for ADR 0012 stay (user interface, CSRF, one stack), and the port isn't one of them.
The rewrite can come after the switch.

## Second-level cache

I kept Ehcache 2, because it needed the fewest edits. Spring's 5 classes for it are copied from
`spring-context-support` 5.3.39 into `uPortal-utils-core/src/vendored-spring`. Hibernate uses
uPortal's current region factory on `hibernate-ehcache` with a `javax` transaction jar. Don't
release this pairing (`spike-jakarta56.md` says why). I didn't try the Caffeine region factory of
`uPortal-utils-cache` in the portal. Its own tests pass on Jakarta.

## The rename script

`.claude/modernization/jakarta/rename.sh` changes nothing on a second run. I added three things: the
coordinates and class name of the XJC Ant task, and `.txt` files, because a golden file of the cache
tests names a CAS class. JSP and tag files, TLDs, class name strings, `web.xml` and properties had no
gaps: a scan of every class name in the WAR's XML, JSP, `.crn` and properties files against its class
path found none that the rename broke.

To repeat on a later tip, run the script on that tip in place of the generated commits, then pick
the manual commits.

## uPortal-start

The branch changes 4 files, all behind the existing `-PjakartaTransform`:

* `tomcatDeploy` deploys the converted WAR. Before, the transform only wrote it to `build/jakarta`.
* `shared/lib` gets uPortal's own portlet API, because Apache's names `javax.servlet`. The other
  Pluto jars already come from uPortal.
* The class paths of the import and export tools get `jakarta.servlet-api`. Without it, the imports of
  Calendar, NewsReader, Announcements and SimpleContent fail with `NoClassDefFoundError`.
* `gradle.properties.example` sets Tomcat 10.1.63 and the transform.

I didn't have to change `server.xml`, the Pluto assembly step or the overlays. To repeat it, run
`./gradlew install` in uPortal, set `uPortalVersion=5.17.10-SNAPSHOT`, and run `portalInit` and
`tomcatStart` with `JAVA_HOME` on JDK 21.

uPortal's WAR holds `jakarta.servlet-api` 6.0.0, from the Jakarta Tags API. Exclude it.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I? | uPortal runs on Spring 6.2.19, `hibernate-core-jakarta` 5.6.15 and Tomcat 10.1.63 on HSQLDB, with the 14 other bundled WARs converted. 467 Playwright tests pass (`notes/jakarta-trial.md`). |
| MOD-I? | `dataExport` of layouts fails on a layout that needs a request (`No ServletRequestAttributes`). Not related to Jakarta. |
| MOD-I? | The copied Portlet MVC and Web Flow classes need 1 changed line for Spring 6.2 and compile on Spring 7.0.11 with 3. The 26 flows need none on Web Flow 3.0.2. ADR 0012 doesn't have to come before the switch. |
| MOD-I? | Spring 6.2 no longer calls the `determineTransactionManager` that uPortal overrides. It compiles, and every DAO call fails. |
| MOD-I? | `hibernate-ehcache` and `hibernate-core-jakarta` each bring a second copy of classes the WAR has. |
| MOD-I? | The attribute swapper stores a `keySet()` on the user, and every later flow in the session fails to serialize. Not related to Jakarta. |
| MOD-I? | The second session id after sign-in (MOD-I518) comes from Spring Security 5.8. It is gone with 6.5. |

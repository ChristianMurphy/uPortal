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

* The query budgets, G-index, G-migrate and the other checks of uPortal-start. I didn't run its CI: it runs the portal on JDK 11, which can't load Java 17 class files.
* LDAP, Redis sessions, SMTP, Soffit, a cluster, JDK 25, and databases other than HSQLDB and
  PostgreSQL 16.
* The 9 right-to-left specs, which need `-PtestPortalLocales`.
* Flows and steps that neither the specs nor the list under "ADR 0012" cover.

## Evidence

| Step | Result |
| --- | --- |
| `compileJava`, all modules | passes |
| `test`, all modules, JDK 21 | 2,186 tests, 0 failures, 51 skipped. The unchanged `javax` branch runs 2,200 and skips the same 51. The other 14 are in the 3 classes I deleted. `uPortal-webcomponents:vpTest` can't start here, because Chromium 1248 is missing (MOD-I373) |
| uPortal CI, run 51231153141 at `1986fc8` | its JDK 21 job ran the same 2,186 tests with 0 failures. The run failed on formatting and on SpotBugs. My exclude for dom4j had removed the dom4j 2 that SpotBugs runs on |
| `spotbugsMain`, after I fixed that exclude | 58 modules pass with their present baselines. `uPortal-utils-core` has 12 findings, all in the Spring classes copied for Ehcache |
| `:uPortal-webapp:war` | passes |
| Schema creation through `PortalShell` | passes, three persistence units |
| Data import through `PortalShell` | passes. Cernunnos 1.4.0 ran its scripts for groups, entity types, permission sets and profiles |
| Boot on Tomcat 10.1.63 | starts in about 17 seconds, as the `javax` portal does on 9.0.124 |
| Sign-in, `session.json`, portal page | pass. The session id changes at sign-in |
| CSRF | a POST without the token gets 403, and with the token it passes |
| uPortal-start `portalInit` | passes with `-PjakartaTransform`: 14 WARs converted and deployed, and the data of uPortal, Calendar, NewsReader, Announcements and SimpleContent imported |
| Playwright, `tests/api` and `tests/ux/smoke` | 263 passed, 0 failed |
| Playwright, the other `tests/ux` directories | 204 passed, 9 skipped (Chromium 1243) |
| PostgreSQL 16.16, a local server | `dbVerify` against the 5.17 reference for PostgreSQL 18: zero drift in structure, data, names and generators. All data imports pass. `tests/api` and `tests/ux/smoke`: 263 passed, 0 failed |
| CAS 8.0.2 | `tests/ux/auth` and `cas-proxy-test.spec.ts` with `authMode=cas`: 6 passed, 2 skipped. A proxy ticket is issued and validated |
| `dataExport` | 93 portlet definitions and 12 layouts. One layout fails, and the `javax` build fails on it with the same error. The 12 files are the same from both |

The rows above `portalInit` come from a plain Tomcat with a small data set of my own, before I had
access to uPortal-start.

`popular-portlets.spec.ts` failed once. Specs that ran earlier in the same database had added portlets
to its list, and the row it looks for moved to page 2. After I cleared those rows, its 11 tests passed.
They are part of the 204.

Docker doesn't run here. So PostgreSQL is Ubuntu's own package and not the pinned image, and CAS is the
WAR of the bundled image's version, with `docker/cas/config` and its service file.

**Control.** I ran the unchanged `javax` branch on Tomcat 9.0.124 and JDK 11 against the same
database, and requested the same 70 or so pages and REST addresses from both. The differences:

* `X-XSS-Protection` is `0`. It was `1; mode=block`. Security 6 changed its default.
* The error page of an unknown API address now names the address ("No endpoint GET ...").
* `/uPortal/api/portlet/%2e%2e/x` answers 400. It was 500.
* The first request after sign-in no longer gets a second new session id. So the filter that did it
  belongs to Spring Security 5.8, which was the open question of MOD-I518. Sign-in itself still
  changes the id in both.

The browser steps below gave the same result on both portals.

## The HTTP replay against 5.17

I ran `tests/replay` on both branches on this machine, each after a reset. The `javax` branch passes
with 0 unexplained differences, on JDK 11. The Jakarta portal, on JDK 21, fails. Comparing the 2,387
answers of the two portals with each other gives 579 equal answers, 1,753 that differ only in
`X-XSS-Protection`, and 55 others:

| Requests | Difference | Cause |
| --- | --- | --- |
| 24 | An address with a slash at the end answers 404. It was 200. The routes are `/api/session.json/`, `/api/groups/`, `/api/v4-3/dlm/layout.json/`, `/api/v5-0/people/me/` and `/api/v5-0/portal/search/` | Spring 6 no longer matches it. The replay counts this as lost access |
| 15 | `//api/session.json` and `;jsessionid=0` or `;x=y` in the path answer 400 with Tomcat's page. It was 500 with uPortal's | Spring Security 6 answers a refused address with 400 |
| 5 | `/api/preferences/entity/portal-greeting` still answers 500, now with text | MOD-I326, on JDK 21 |
| 5 | `session.json` isn't compressed | not looked for. The answer is about 150 bytes |
| 1 | A guest's `/api/v5-0/people/me/` still answers 404, with Tomcat's page | the trailing slash |
| 1 | `/health-check` no longer starts a session | Spring Security 6, I think |
| 1 | `/basiclti-portlet/pages/proxy.jsp` says UTF-8 and not ISO-8859-1 | not looked for |
| 3 | The namespace prefixes in `/api/entity` answers have other numbers | JAXB 4. The namespaces are the same |

Before that fix, the security matrix has 39 changed cells, all from the first two rows. No role gains access, and the
CSRF and sign-in checks give the same results as on `javax`.

**Addresses with a slash at the end keep working** (owner, 2026-12-23). Spring 6.2's
`UrlHandlerFilter` does it, in `TrailingSlashConfiguration` and `web.xml`. With it, the replay has no
lost access. The first row of the table is gone, and so is the guest's `/api/v5-0/people/me/`. The other
30 differences stay. About the filter:

* Its patterns are compared with the whole path, `/uPortal` included. The form in Spring's
  documentation, `/api/**`, matches only a portal at the root, and does nothing here without an error.
* `/api/portlet-list/` is mapped with the slash. The patterns leave it out.
* It has to run after Spring Security. It throws on an address with a doubled slash, which then answers
  500. Spring Security refuses that address with 400 first.

## Failures by class

"Shows" says when a developer would notice.

| Class | Count | Shows | Cause and fix |
| --- | --- | --- | --- |
| `determineTransactionManager` | 1 cause, 98 of the 128 failed tests | first DAO call | Spring 6.2 calls a new method with the target class, and the old one returns null. uPortal overrides the old one, so it compiles and every DAO call throws `NullPointerException`. Override the new method, and delete the caching parent class |
| CSRF token | 1 cause, 26 failed tests | first POST | Security 6 expects a masked token. Set `CsrfTokenRequestAttributeHandler` |
| `intercept-url` without `access` | 1 line | boot | Security 6 refuses it. Say `access="permitAll"` |
| Injection by generic type | 10 places in 8 files. 1 failed, and I found the others by reading | first request to the REST servlet, or first use of the portlet | Spring 6.2 matches type arguments strictly. The beans are typed `LoginAggregationDao<LoginAggregationImpl>`, and the callers ask for `LoginAggregationDao<LoginAggregation>`. Ask for `<? extends LoginAggregation>` |
| Trailing slash | 5 routes in the replay | first request by a client that sends it | `UrlHandlerFilter`, see the replay above |
| Message of a nested exception | 3 failed tests and 1 more | log output | `NestedRuntimeException.getMessage()` leaves out the cause since Spring 6. The schema tool logged it, and now asks for the most specific cause |
| `@Required` | 26 files, 2 XML files | compile | removed in Spring 6 |
| `Assert` without a message | 20 calls, 13 files | compile | removed in Spring 6 |
| Servlet methods that Servlet 6 removed | 9 wrapper classes | compile | `encodeUrl`, `encodeRedirectUrl`, `setStatus(int, String)`, `isRequestedSessionIdFromUrl`, `getRealPath` on the request. Delete the overrides |
| New servlet methods | 4 classes | compile | `isReady` and `setWriteListener` in Pluto's 3 streams, and 3 methods on the request wrapper. It also has to pass on `getHttpServletMapping`, which compiles without it |
| `TaskScheduler` | 1 file | compile | `Instant` and `Duration` in place of `Date` and `long` |
| `HttpStatus.series()` | 3 calls, 2 files | compile | `is2xxSuccessful()` |
| XJC's Ant task | 1 build file | build | with JAXB 4 it finds the runtime of two class loaders. Run XJC in its own JVM |
| CC/PP API | 1 file | compile | its `ProfileFactory` names a `javax.servlet` request and has no Jakarta release. The service now returns null, as it does today, because uPortal has no CC/PP library |
| Second copy of classes in the WAR | 2 jars | random, at run time | `hibernate-ehcache` brings the `javax` `hibernate-core`, and `hibernate-core-jakarta` brings dom4j 2.1.3 beside 1.6.1. Exclude both, but leave dom4j 2 in the `spotbugs` configurations |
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

## Order of the real switch

**First, on `javax`, each on its own branch.**

1. The removed APIs and the runtime breaks (`refactor/spring-6-removed-apis` and
   `refactor/spring-6-runtime-breaks`).
2. `X-XSS-Protection`, once the owner has decided. On `javax`, the replay then shows only that change.
3. Caffeine. Without it the switch needs the copied Spring classes and two extra jars.
4. The runtime JDK 21 for the portal (P4-2), in CI and in the Docker images. After it, class files for
   Java 17. Both have to be done before the switch, because Spring 6.2 is compiled for Java 17.
5. Deploying the converted WAR in uPortal-start, which does nothing without `-PjakartaTransform`.

**Then the switch, as one landing in both repositories.** Each repository fails with the other's old
side, because the jars in `shared/lib` use one namespace or the other. In uPortal, keep these as separate commits. The
first two don't compile alone:

1. The output of `rename.sh`, run on the tip of that day
2. The library versions, the XJC coordinates and the excludes for the second dom4j,
   `jakarta.servlet-api` and mail 1.4.1
3. The trailing slash filter, and the edits that need the new APIs: the scheduler, the request wrapper and Pluto's removed methods,
   `determineTransactionManager`, `initBinder`, and the comparison tests that go

In uPortal-start: `tomcatVersion`, `jakartaTransform=true`, the portlet API in `shared/lib`, the class
paths of the import tools, and the replay entries for what still differs.

**After it** come Hibernate 6.6 and then Spring 7. The portlets can be replaced at any time.

**What CI needs.**

* uPortal's workflows build on JDK 21 and 25 already. I didn't find a job there that needs JDK 11.
* uPortal-start runs the portal on JDK 11 in `CI`, `integration`, `replay`, `g-index`, `db-harness`
  and `migration-equivalence`, about 20 places. Each needs 21. So do `.sdkmanrc`, `docker/Dockerfile`
  and `docker/Dockerfile-cli`.
* The replay's `record` job and `migration-equivalence` also run 5.17. 5.17 keeps JDK 11,
  Tomcat 9 and the untransformed WARs. `migration-equivalence` has both portals in one checkout, so it has to
  switch the JDK, `tomcatVersion` and `jakartaTransform` between them. I read these jobs and didn't run
  them.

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
| MOD-I? | Spring 6 answers 404 for an address with a slash at the end, such as `/api/groups/`. The HTTP replay finds it on five routes. |
| MOD-D? | API addresses with a slash at the end keep working after the switch, through `UrlHandlerFilter` (owner, 2026-12-23). |
| MOD-I? | On Jakarta the PostgreSQL schema has zero drift from 5.17, and CAS sign-in and proxy tickets work with CAS client 4.0.4 and CAS 8.0.2. |
| MOD-I? | uPortal runs on Spring 6.2.19, `hibernate-core-jakarta` 5.6.15 and Tomcat 10.1.63 on HSQLDB, with the 14 other bundled WARs converted. 467 Playwright tests pass (`notes/jakarta-trial.md`). |
| MOD-I? | `dataExport` of layouts fails on a layout that needs a request (`No ServletRequestAttributes`). Not related to Jakarta. |
| MOD-I? | The copied Portlet MVC and Web Flow classes need 1 changed line for Spring 6.2 and compile on Spring 7.0.11 with 3. The 26 flows need none on Web Flow 3.0.2. ADR 0012 doesn't have to come before the switch. |
| MOD-I? | Spring 6.2 no longer calls the `determineTransactionManager` that uPortal overrides. It compiles, and every DAO call fails. |
| MOD-I? | `hibernate-ehcache` and `hibernate-core-jakarta` each bring a second copy of classes the WAR has. |
| MOD-I? | The attribute swapper stores a `keySet()` on the user, and every later flow in the session fails to serialize. Not related to Jakarta. |
| MOD-I? | The second session id after sign-in (MOD-I518) comes from Spring Security 5.8. It is gone with 6.5. |

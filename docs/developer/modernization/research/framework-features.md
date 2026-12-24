# Features of the newer framework versions that could improve uPortal

The October research covered what breaks on the way to Spring 7, Hibernate 7.4, Java 25 and
Tomcat 11. This note covers the other side. It gives the places where a newer Spring, Hibernate or
Java version lets uPortal delete code it wrote by hand, run faster, or run more safely. It reads
the code first and the release notes second, and it corrects the earlier research where a later
release changed the answer.

The branch it was written against is the staging branch after the Jakarta switch (Spring 6.2.19,
Spring Security 6.5.11, Hibernate 5.6.15, Servlet 6.0, Java 21, Tomcat 10.1). An item that needs a
version uPortal does not yet build on says so.

The evidence behind each item has one of three marks, in the tables and the text:

* **measured**: I ran it, on a local portal (uPortal-start on this staging branch, HSQLDB, one
  node) or in a small stand-alone project, and the numbers are below.
* **read**: I read the uPortal code and the framework code or bytecode.
* **docs**: only a primary source says so, with a link.

The same rule applies to every item. The upgrade plan says a version step does not add new features, so that a
later fault has one cause (MOD-D6, ADR 0006). So almost every item here is a change to make before
a step, or after it, on its own branch, never inside it. Each item gives its timing.

## Ranked list

Effort is S, M or L. Benefit says simpler, faster or safer. "When" is relative to the Spring 7 and
Hibernate 6.6 and 7.4 steps.

| # | Change | Replaces | Needs | Benefit | Effort | Adopter risk | When | Evidence |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Keep plan caching for the DAO queries | Hibernate 6.6 default | 6.6 | faster | S | low | with 6.6 | measured |
| 2 | Replace `DelegatingThreadPoolTaskScheduler` | 347 lines that lose job errors | 6.2 | safer, simpler | M | medium | before any later step | read |
| 3 | Replace the copied `CorsFilter` | 1,115 lines, no tests | 6.2 | safer, simpler | S-M | low | any time | read |
| 4 | Delete `FixedXMLEventStreamReader` | 258 lines in an `org.springframework` package | 6.2 | simpler | S | none | any time | read |
| 5 | Drop `DialectAwareTransactionInterceptor` | about 350 lines, 10 read-only transactions | 6.2 | simpler, fewer connections | M | low | before 6.6 | read |
| 6 | Projections into records for the report reads | whole entities loaded to count | nothing | faster | M | none | before 6.6 | read |
| 7 | Bulk delete for the two purges | load-then-remove loops | nothing | faster catch-up | S | none | before 6.6 | read |
| 8 | Raw event queue batch 25 to 100 | a batch size the config never sets | nothing | fewer commits | S | low | now | read |
| 9 | Move the permission and group JDBC stores onto Spring | about 2,560 lines that hide commit failures | 6.2 | safer, simpler | M | low | on its own | read |
| 10 | Static Criteria to JPQL in the largest DAOs | about 1,585 lines of setup | nothing | simpler | M | none | before 6.6 or after 7.4 | measured, read |
| 11 | Return objects from the nine `"json"` controllers | `ModelAndView` and a view | needed for 7.0 | simpler | M | low | before Spring 7 | read |
| 12 | Fix the three dead security-header settings | settings that do nothing today | 6.2 | safer | S | low | before 6.6 | read |
| 13 | Portlet workers on virtual threads | the up to 1,200 thread pool | 25 | less memory, not more speed | M-L | medium | after Java 25 | measured |
| 14 | Java 25 start-up and memory options | no code today | 25 | faster start, smaller heap | S | low | after Java 25 | measured |
| 15 | Delete code a newer version makes needless | see the list | mixed | simpler | S | low | mostly before 6.6 | read |

The rejected items, and two faults that are not features, follow the evidence.

## The three I measured

### 1. Hibernate 6.6 drops plan caching for the DAO queries unless you turn it back on

This one goes into an upgrade step, because the step is a slowdown without it.

uPortal builds its JPA Criteria queries once, at startup, and keeps them in fields. `JpaPortalEventStore`
and every aggregation DAO do this, through `BaseJpaDao.createCriteriaQuery`. On Hibernate 5.6 a
Criteria query and the same query written as a JPQL string both reach the query plan cache, and
each run then finds a ready plan. From Hibernate 6.0 the JPA bootstrap copies the Criteria tree by
default (`hibernate.criteria.copy_tree` defaults to true). A copied tree is not the cached key.
Each run then translates the query again.

I built a small project with three mapped entities shaped like `PortletDefinitionImpl` (a
many-to-one and a one-to-many, both fetched) and ran the same fetch 5,000 times, once as a
field-held Criteria query and once as a JPQL string, on each Hibernate version. Times are
microseconds per query, warm, on this machine.

| Hibernate | Criteria | JPQL string | plan cache |
| --- | --- | --- | --- |
| 5.6.15 | 111 | 130 | both hit |
| 6.6.59 default | 172 | 83 | Criteria misses every run |
| 6.6.59 `copy_tree=false` | (restored) | 83 | both hit |
| 7.4.18 default | 81 | 27 | Criteria misses every run |
| 7.4.18 `copy_tree=false` | 41 | 28 | both hit |

On 6.6 the field-held Criteria query runs about 2.1 times slower than the string, and on 7.4 about
3 times slower, only because its plan is not cached. The property `hibernate.criteria.copy_tree=false`
restores the cache. The DAO queries never change after startup, and the copy does nothing
for them. Spring has no setting of its own for this. Add the property to the three persistence
units. Hibernate 7.0 also adds `hibernate.criteria.plan_cache_enabled`.

Set this in the same branch as the 6.6 step, as the one exception to the no-features rule, because
6.6 without it is a regression. `HibernateCacheRegionsTest` and `DaoQueryGoldenTest` guard it. Item
10 (Criteria to JPQL) is a larger, slower change that also removes the problem for the queries it
touches, but it cannot cover all of them in time for 6.6, and the property is still the safe move
for the step.

### 13. Virtual threads for the portlet workers: a real gain, but not the one you would guess

Every portlet on a page renders in its own worker, submitted to `portletThreadPool`, a
`ThreadPoolExecutor` of up to 1,200 platform threads (`portletContainerContext.xml`). Virtual
threads are the obvious modern fit. I measured them. The result is narrower than the plan assumes.

Setup. A local portal served one guest page with 10 soffit portlets. Each soffit was backed by a
local service that sleeps 1 second, which kept a page's 10 workers busy for about a second. A
closed-loop client ran a fixed number of users. I compared the stock pool against a version whose
worker threads are virtual, on Java 21, with a 1.5 GB heap.

At 40 concurrent users (about 400 workers in flight):

| Threads | pages/s | p50 ms | p95 ms | OS threads | RSS MB |
| --- | --- | --- | --- | --- | --- |
| platform pool | 33.0 | 1,073 | 1,326 | 558 | 2,460 |
| virtual workers | 34.1 | 1,072 | 1,301 | 151 | 2,358 |

Throughput and tail latency stay the same. The thread count changes: 558 operating system threads
fall to 151, because the up to 1,200 platform workers are gone. The pool is mostly idle memory, and
virtual threads reclaim it. RSS moves a little.

So virtual threads do not make rendering faster. On this four-core machine, rendering is limited by
the processor doing XSLT and the per-request pipeline work, not by the supply of threads. I pushed
to 150 users to find the ceiling. Both thread models topped out near 23 pages per second, and both
returned the same errors. I then raised the pool ceiling to 8,000 so that threads could not be the
limit. The next limit appeared at once: the JDBC connection pool. The portal logged "Pool empty.
Unable to fetch a connection in 5 seconds, none available (size:100, busy:100)" and timed out 324
requests. The pool is `maxActive=100` (`datasourceContext.xml`), and open-session-in-view keeps a
connection across the whole page, which drains the pool at about 100 pages in flight. This is the
limit the brief expected after the threads. Virtual threads move the bottleneck from threads to the
database pool and the processor. They do not remove it.

I verified the two blockers below.

* A `ThreadPoolExecutor` given a virtual thread factory still caps at `maxPoolSize`, keeps the
  1,200 ceiling and returns the same rejections. Removing the ceiling needs
  `Executors.newVirtualThreadPerTaskExecutor()`.
* That executor returns a `ThreadPerTaskExecutor`, and two places cast the pool to
  `ThreadPoolExecutor`: `HungWorkerAnalyzer` (line 102, then `getMaximumPoolSize` and
  `getActiveCount`) and `jmxContext.xml`. A one-line stand-alone test throws
  `ClassCastException: ThreadPerTaskExecutor cannot be cast to ThreadPoolExecutor`. The hung-worker
  starvation guard counts busy threads against the pool size, a measure an unbounded executor does
  not define, and that guard and the JMX statistics need a redesign first.

The full value also needs Java 25, not 21. On 21 a `synchronized` block pins the carrier thread.
The Pluto cross-context dispatch and some DAO paths hold locks, so virtual threads would pin often.
JEP 491 (Java 24) removes that pinning (docs).

An unbounded executor also needs a limit of its own, because the pool size is what caps concurrent
rendering today. A semaphore sized to the JDBC connection pool, taken before a page submits its
workers, keeps the database pool from being the thing that fails under load. My runs support this:
the pool emptied as soon as the thread ceiling rose.

Verdict. Do this after the move to Java 25. It saves memory and thread count on nodes that run a
large pool, and it does not raise throughput. Size the database pool first, add a concurrency limit
sized to that pool, redesign the hung-worker guard, then measure again on real portlet mixes.
Effort M to L.

### 14. Java 25 start-up and memory, with no code change

Two Java 25 options help a WAR on Tomcat without a change to uPortal.

Compact object headers (a product option in 25). Under the same 40-user load as above, with a
1.3 GB heap, I forced a full collection and read the live heap.

| | live heap after GC | RSS during load |
| --- | --- | --- |
| Java 25, default | 272,639 KB | 2,225 MB |
| Java 25, `-XX:+UseCompactObjectHeaders` | 251,415 KB | 2,163 MB |

The live set is 7.8 percent smaller, at the same throughput and latency. uPortal allocates many
small objects (layout nodes, portlet windows, cache entries), and a smaller header helps across the
heap.

Start-up. The same portal reached "Server startup" in 28.2 seconds on Java 25 against 31.0 on Java
21, about 9 percent faster, with no other change. A measured idle comparison gave the same
direction. An application class-data archive, now an AOT cache (JEP 483, Java 24), can cut more off
the start. It needs a training run and a second launch, so it is a follow-up to measure, and I do
not have a number for it (docs).

These are configuration for uPortal-start's `setenv.sh`, applied once the runtime moves to Java 25.
They do not belong in a version step.

## The Spring items I read

### 2. Replace `DelegatingThreadPoolTaskScheduler`

This 347-line class wraps Spring's scheduler to add a start delay and to run each job on a separate
executor. Reading it against Spring 6.2 found four faults.

* `DelegatingRunnable.run` calls `executorService.submit(task)` and drops the returned `Future`
  (line 265). A job that throws does not log anything. Spring's own scheduler logs it.
* The jobs are `fixed-delay`, but the delay counts from the hand-off to the second executor rather
  than from the job's end, so runs can overlap. `updateLifecycleStatus` and `updateIndex` take no
  cluster lock.
* The thread-naming branch (`instanceof ScheduledMethodRunnable`, line 101) never matches on 6.2,
  because 6.2 wraps a scheduled method in `OutcomeTrackingRunnable`. Job names no longer appear in
  the thread names.
* `firstExecution` starts false (line 150), so a cron job never gets the initial delay. No bundled
  job uses cron, and this one is latent today.

Spring's `ThreadPoolTaskScheduler` with an `initial-delay` on each `task:scheduled` does what the
class was written for and drops the faults. Watch one thing. The scheduler pool is 4
(`portal.properties`), and jobs would then run on scheduler threads, so the pool must grow. A
site's own `schedulerContext.xml` names the class, and this needs an upgrade note. Effort M.

### 3. Replace the copied `CorsFilter`

`uPortal-security-filters` holds an 1,115-line `CorsFilter` whose own Javadoc says it copies most
of Tomcat's, with no test (the plan audit records 0 of 339 lines covered). Spring's `CorsFilter`
with a `CorsConfigurationSource` reads the same `cors.*` properties and keeps the bean name
`corsFilter` that `web.xml` wires. Nothing in uPortal reads the `cors.request.decorate` request
attributes, and that option can go. Write tests of today's answers first, because the preflight
header values will differ a little. Effort S to M.

### 4. Delete `FixedXMLEventStreamReader`

This 258-line class in `uPortal-utils-core` lives in an `org.springframework.util.xml` package. It
was a copy of a Spring class with a `getText` fix (SPR-8457). I compared its bytecode with Spring
6.2.19's `XMLEventStreamReader` method by method, and they do the same thing, fix included. The
public `StaxUtils.createEventStreamReader(XMLEventReader)` replaces it, in 6.2 and in 7.0. It is
used in `XSLTComponent`, `AbstractDom4jImporter`, `FragmentDefinitionImporter` and one test.
Deleting it removes the last class uPortal keeps in an `org.springframework` package (MOD-I12,
MOD-I89). Effort S, and no adopter risk unless a site imports it.

### 5. Drop `DialectAwareTransactionInterceptor`

This interceptor (300 lines, plus a 41-line annotation) is wired by hand in `persistenceContext.xml`
and opens a read-only transaction on PostgreSQL for ten DAO methods in `JpaPortletDefinitionDao`
and `JpaPortletEntityDao`. The LOG (MOD-I243) records that the transaction was for large objects,
and that the portlet tables contain none. I found no `@Lob` in those modules. The same LOG measured
peak connections falling from 130 to 92 once the holding was removed. Keep `@OpenEntityManager` on
the methods, drop the dialect annotations, and use `<tx:annotation-driven/>`. Test on PostgreSQL.
`UPGRADING-6.0.md` says the class stays, and that needs an edit. Effort M.

### 9. Move the permission and group JDBC stores onto Spring

`RDBMPermissionImpl` (843 lines) and `RDBMEntityGroupStore` (1,718 lines) run raw JDBC through
`RDBMServices.getConnection()`, outside Spring's transactions. `RDBMServices.commit` catches every
exception and only logs it. A caller does not see a failed commit. Moving these onto
`JdbcTemplate` (or `JdbcClient`, Spring 6.1) and the caller's transaction keeps the same SQL, and
the caller then sees a failed commit. Use `JdbcTemplate.batchUpdate` for the insert loops, because `JdbcClient` has no
batch call. Recheck the timing of the permission cache marker, which today is set outside the
transaction. This is not tied to a Hibernate step. Moving them to JPA instead would add cache
regions and mapping risk for no gain, and they should stay as SQL. Effort M each.

### 11. Return objects from the nine `"json"` controllers

Twenty-six handler methods return `new ModelAndView("json", ...)` across nine REST controllers, and
two more write JSON to the response by hand. The view path relies on
`PathExtensionContentNegotiationStrategy` (`mvcServletContext.xml`), which Spring 7.0 removes, and
`MappingJackson2JsonView`, which is deprecated. Returning the object and letting Jackson write it is
the standard form, and about 100 lines of code and 30 lines of XML shorter. The answers stay the
same only if the wrapper keys and nulls do, so add golden-file tests first. Leave the 46 `"jsonView"`
returns (mostly `UpdatePreferencesServlet`), which keep json-lib's null rules that page scripts
read. This prepares for Spring 7, so do it before the step. Effort M.

### 12. Fix the three dead security-header settings

`WebSecurityFilter` (235 lines) runs before Spring Security, which then writes its own default
headers. From the 6.5 bytecode, Spring Security sets `X-Frame-Options: DENY` with no check for an
existing value, so `sec.anti.click.jacking.options=sameorigin` has no effect. It always sends
`nosniff`, so `sec.x.content.type.enabled=false` has none. And it adds its own HSTS value when none
is set, so `sec.hsts.enabled=false` still lets HSTS go out on HTTPS. Only the content security
policy, the referrer policy and a custom HSTS value work. Map these properties onto Spring
Security's `<headers>` writers (beans are needed, because the XML child attributes do not resolve
placeholders) and delete the filter. Decide the default for each header openly, because honoring the
old "false" values would drop headers sites send today. Effort S.

## The Hibernate items I read

### 6. Projections into records for the report reads

Several reads load whole entities to use one number.

* The Portal Activity portlet and the statistics reports read `LoginAggregationImpl` and
  `ConcurrentUserAggregationImpl`, which eagerly hold a `UniqueStrings` collection. An open
  aggregation can load all of its user names or session ids only to read a count. The L2 note
  measured 10 statements on a warm guest page from this portlet.
* `PopularPortletsService` loads every row and sums in Java, where a `SUM ... GROUP BY` into a
  record would do. `ActivityController.getPopularSearchTerms` does the same.

Java records make the projection target cheap to write. Do not project the portlet definitions,
which are second-level cached. Effort M, before 6.6.

### 7. Bulk delete for the two purges

`JpaEventSessionDao.purgeEventSessions` loads up to 100,000 sessions, each with an eager group
collection, then removes them one by one. `JpaPortletCookieDaoImpl.purgeExpiredCookies` does the
same. A bulk JPQL `DELETE` works on 5.6 today, because the 5.6 delete executor also clears the
many-to-many tables. Both run about once a minute, and the gain appears mostly when a node catches
up after a pause. Effort S, before 6.6.

### 8. Raw event queue batch 25 to 100

`QueueingEventHandler` has `batchSize = 25`, and no XML sets it. The raw event store then
flushes 25 rows at a time and never uses the `jdbc.batch_size=100` the config declares. Each store
transaction drains 25 events, one 25-row batch and one id fetch. Raising the queue batch to 100
lines it up with the JDBC batch. A failed flush then loses more events, so weigh that. Effort S.

### 10. Static Criteria to JPQL in the largest DAOs

The base DAO builds 65 Criteria queries. 58 are fully static and could be a JPQL string. 6 vary
only by subclass and are fixed at startup (`JpaBaseAggregationDao`). 1 varies per call
(`JpaLocalAccountDaoImpl.getPeople`). The static ones include a lot of builder setup. These shrink most, from roughly 80 to 136 lines of
setup down to about 15 to 30:
`JpaEventAggregationManagementDao`, `JpaDateDimensionDao`, `JpaPortletDefinitionDao`,
`JpaStylesheetUserPreferencesDao` and `JpaMessageDao`.

The stand-alone project in item 1 ran a static query both ways on 5.6, 6.6 and 7.4 and returned the
same rows, and the rewrite preserves behavior as well as shortening the code. The name of the
query cache region comes today from the Criteria root, so a string version must pass the entity
class in. `JpaBaseAggregationDao` needs a redesign rather than a rewrite, because its subclass
hooks add fetches and predicates. Do this before 6.6 or after 7.4, and never
inside a step. Effort M.

### 15. Delete code a newer version makes needless

| What | Why it can go | When |
| --- | --- | --- |
| `uPortal-hibernate3-dialects` | compiles against Hibernate 3.2, and no module depends on it | now, with an UPGRADING line |
| `MySQL5InnoDBCompressedDialect` (127 lines) | MySQL 5 only | with 6.6 |
| `hibernate.id.new_generator_mappings` (three units) | gone in Hibernate 6.0 | with 6.6 |
| `getFindPermissionSql` in `RDBMPermissionImpl` | no caller, and its SQL is invalid | now |
| `PortalAuthentication` (75 lines) | used only by its own test | now |
| `bcprov-jdk15on` | the signature factory accepts only HMAC, and no main code imports BouncyCastle | with the token work |

The earlier research (MOD-I14) said 49 entities declare both a sequence and a table generator. That
is out of date. No entity declares `@TableGenerator`. The one match in the code is a comment in the
copy tool's scanner, and `HibernateStyleCounterStore` imports Hibernate's own `TableGenerator` for
its cloned logic. So there is no dead table generator to remove. Two `@GenericGenerator` uses remain
(`PortletList`, `PortletListItem`), both UUID into a `String`. `@UuidGenerator` (6.0) should store
the same text, to check with a round trip at the 6.6 step.

## Rejected, with the reason

* **Convert the 49 XML contexts to `@Configuration` in bulk.** The XML is a site interface, and
  adopters override beans through `contextOverrides`. The line count barely changes, and 7.0
  deprecates only `<mvc:>` and `<lang:>`, not `<bean>`. Convert a file only when a change already
  touches it. `jsonRenderingPipelineContext` is the one case to fold into the existing
  `RenderingPipelineConfiguration`.
* **Constructor injection across the code.** 841 injection points in 337 files. A real cycle
  (`RDBMUserIdentityStore`, `@Lazy`), 113 beans defined in XML, 24 subclassed classes and final
  setters in the aggregation base DAOs all block a sweep. Use constructor injection in new classes.
* **`ProblemDetail` for the REST errors.** The REST answers take three formats, and page scripts read
  the `response` key from error bodies (`modern-favorite.js`). The web components read only the
  status. Nobody gains enough to justify a change to the wire format. `RestExceptionAdvice` stays as
  `notes/api-error-answers.md` describes it. Sharing one error class across the seven `/api/v6-0`
  controllers is a small, safe tidy to do on its own.
* **API versioning for `/api/v4-3`, `/api/v5-0` and the rest.** The number is the release that added
  the address, not a version of the API, and most addresses have none. Spring 7's versioning has
  nothing to bind to.
* **`@Retryable` and `@ConcurrencyLimit`.** Each retry loop (`HibernateStyleCounterStore`,
  `JpaClusterLockDao`, the invalidation channel) lives inside other logic that an annotation
  cannot wrap.
* **Micrometer in place of the JMX statistics.** Only `micrometer-observation` is present, with no
  registry. The JMX names are an operator interface. This is a feature decision, and not a cleanup.
* **Native JSON, enum, UUID and `java.time` mappings in place of the converters.** The converters
  that remain (`MonthDay`, the null-safe string, the functional-name validator, `LocalTime` under
  `jdbc.time_zone=UTC`) either have no native form or store a format a native mapping would change.
  The event `@Lob` columns hold text, not queryable JSON. The saved-data risk here is high,
  and this belongs only to the 6.0 schema step, not to a feature branch.
* **Passkeys, one-time tokens and multi-factor (Security 6.4 and 7.0).** Real sites sign in through
  CAS, where these belong, and the local login is the demo. Each also depends on Spring's own login
  filters, which uPortal bypasses, so each would need an adapter into `ISecurityContext`.
* **`spring-security-cas`.** It uses the same cas-client jar and would replace three filter
  declarations. The attribute copying, the proxy tickets and ClearPass stay uPortal's own. The gain
  is small and the adopter risk is high. This closes the "to be evaluated" row in ADR 0005.
* **`SwitchUserFilter` for impersonation.** It keeps the session and authorizes by role. uPortal
  needs a new session, a permission per target user and a swapped `IPerson`. It would lose behavior.
* **Move the layout stores to JPA.** `RDBMDistributedLayoutStore` and `RDBMUserLayoutStore` are
  about 3,800 lines with tuned locks. The gain is unclear and the saved-data risk is high.
* **`StatelessSession` for the event insert.** It skips cascades and fits only the raw insert, which
  already batches. `insertMultiple` is 7.4 only, and there is nothing to gain.
* **Replace `RestTemplate` with `RestClient`.** Only `DefaultTinCanAPIProvider` uses `RestTemplate`,
  and sites inject it from `tincanAPIContext.xml`. `RestTemplate` is deprecated only in Spring 7.1,
  so do this with the Spring 7 step. The earlier research's "nine files on HttpClient 4" is out of
  date. Soffit uses HttpClient 5, and search uses the JDK client.

## Faults found while reading, which are not features

I report these here because the owner asked for what reading the code turns up. Neither is a
framework feature, and I did not run either. Both are in 5.17 (657741e9b) unchanged. A site sees
them today.

* `JpaBaseAggregationDao.findUnclosedAggregationsByDateRangeQuery` uses `endDate` where the ordinary
  range query uses `endPlusOneDate` for the outer date bound, and `endPlusOneDate` where the range
  query uses `endDate` for the time bound. For an interval inside one day the outer bound then reads
  `date >= D and date < D`, which does not match any row, so minute and hour aggregations that
  missed `intervalComplete` are never found again, and no later run closes them. A one-minute run
  closes only the rows it updated in that minute, so any row whose last event fell earlier in the
  hour waits on this cleanup, with no restart needed. A row left open still appears in the login,
  concurrent-user and portlet-execution reports, because no report filters on the closed flag. Its
  stored duration is only the part of the interval measured at the last one-minute run, and the
  interim name lists for logins and concurrent users are still stored on it. An existing test pads
  the range by a day on each side, which hides it. The
  failing case is a single-day range: call `getUnclosedAggregations(start, end, MINUTE)` with `start` and `end` on
  the same date and an unclosed minute aggregation present. The query as it stands returns none of
  them, and the bounds in the order the range query uses return the aggregation.
* `MessageImpl.equals` returns false for every `Message`, because its body is
  `if (obj instanceof Message) return false`. A `Message` never equals another. A set or map keyed
  on `Message` then keeps duplicates, and a lookup by an equal instance misses. A failing test is three lines: build two `MessageImpl` with the same code, locale and
  value, and assert they are equal. It fails, because the `instanceof` branch returns false before
  the field comparison it was meant to guard.

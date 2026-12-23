# Changes that compile on Spring 6.2 and then fail at run time

Branch `refactor/spring-6-runtime-breaks` in uPortal, from `feat/uportal-6` at `29f02cb`. The trial on
`chore/jakarta-trial` found these breaks (`notes/jakarta-trial.md` there). This branch removes them
from today's `javax` code, on Spring 5.3. uPortal-start has no changes.

## Commits

| Commit | What | Fails without it on Spring 5.3 |
| --- | --- | --- |
| `refactor(tx)` | Deletes `TransactionManagerCachingTransactionInterceptor` | no, because the behaviour is the same. The tests pin it |
| `fix(events)` | Injects the six aggregation DAOs through a wildcard | `GenericInjectionPointsTest` |
| `fix(logging)` | Prints the most specific cause of a Spring exception | 9 tests in 6 classes. The next two rows changed some of them |
| `fix(rest)` | Answers PAGS server errors with a fixed text | 4 tests of `PagsRESTControllerTest` |
| `fix(logging)`, second | Logs the whole exception in the group store and the lock service | 3 tests in 3 classes |
| `fix(portlets)` | Copies the key set that the attribute swapper stores on the user | `AttributeSwapperHelperImplTest` |
| `build(io)` | Excludes JavaMail and `javax.activation` from Cernunnos | no. The evidence is the WAR's list of jars |

## Transaction managers

`DialectAwareTransactionInterceptor` now extends Spring's `TransactionInterceptor`. At the switch, one
method changes: `determineTransactionManager` gets a second parameter, the target class.

Each persistence unit still gets its own manager. `PersistenceUnitTransactionManagerTest` calls a
method with each unit's annotation in the context of the persistence goldens, which has the three real
units. It checks which `EntityManagerFactory` has a transaction. The qualifiers and bean names there
are the ones in `persistenceContext.xml` and `eventPersistenceContext.xml`. I compared them by reading.
`DialectAwareTransactionInterceptorTest` checks the same with mocks, and that Spring
searches the bean factory once for each qualifier. I made the interceptor ignore the qualifier for
one run: all 3 tests of the first class and 5 of the 6 in the second failed. The sixth checks a method
that skips its transaction.

The lookup costs no more than before. I measured both classes in a plain loop on JDK 21 with 4 cores
(no JMH, so read these as rough values):

| Threads | Lookup before | Lookup after | Whole call before | Whole call after |
| --- | --- | --- | --- | --- |
| 1 | 13 to 21 ns | 13 to 20 ns | 114 to 280 ns | 121 to 177 ns |
| 4 | 287 to 342 ns | 14 to 22 ns | 377 to 428 ns | 125 to 150 ns |

The old cache was a Guava map with weak values, and it was slow when threads shared it.

## Injection by generic type

`GenericInjectionPointsTest` reads every concrete uPortal class on the test class path. For each
`@Autowired` field and parameter with a type argument, it compares that argument with uPortal's own
classes of the raw type, as Spring 6.2 does. It fails when none matches. Before the change it reported
the 10 injection points that the trial found, in the same 8 files, and none elsewhere. It doesn't see beans
that a site adds, or `@Resource` and `@Inject`.

The trial cast each DAO back to the old type. Here the wildcard goes through to
`BaseStatisticsReportController.getBaseAggregationDao()`, so there is no unchecked cast.

## Messages of Spring exceptions

I searched the main Java, Groovy, JSP and Cernunnos files for `getMessage()`, `toString()` and string
concatenation of a caught exception. I changed a line when it can print a Spring exception and its text
is the only thing the reader gets:

* `DataSourceSchemaExport` and `HibernateDbLoader` print the most specific cause of a failed SQL
  statement.
* `MediatingFactoryBean` prints the exception and its root cause for a delegate bean that didn't load.
* The queries of `RDBMEntityGroupStore` that open their connection inside the `try`, and
  `ReferenceEntityLockService`, log the exception with its stack trace. The exception they throw has a
  fixed text and the original as its cause.
* `PagsRESTController` logs the exception, and its 500 answers have a fixed text.

I left these lines:

* Lines that also log the stack trace, or rethrow the exception with its cause, such as
  `GroupService`, `ReferenceIndividualGroupService` and `PortletListRESTController`.
* `PortletPreferencesRESTController`, which logs the stack trace.
* `PortletExecutionManager`. The portlet worker has already logged the stack trace.
* `GrouperEntityGroupStore`, `JpaPortalEventStore` and others where no Spring exception arrives.
* `PortletErrorController`, which already shows the root cause.

`SpringXmlContextValidatorTest` read a nested message too, and now reads the cause. The new tests
of the log lines compare the whole text, because on Spring 5.3 the old text also contains the cause.

## JavaMail from Cernunnos

I listed the WAR's jars before and after. Both lists have the same 241 names, and all third-party jars
have the same size and CRC. `mail-1.4.7.jar` and `activation-1.1.jar` stay, because `uPortal-portlets`
and `uPortal-tenants` ask for them. `dependencyInsight` no longer shows a request for 1.4.1.

Mail 1.4.1 and activation 1.1 left the class paths of `uPortal-io-types` and
`uPortal-groups-smartldap`, and the compile class path of `uPortal-webapp`. A test in
`uPortal-webapp` compiled against that copy. The module now declares JavaMail for its tests.

At the switch, the two `exclude` pairs can stay as they are. The trial's rename script leaves them
alone, by its rules. They must keep the `javax` names, which are the ones in Cernunnos' POM.

## Checks

On JDK 21, at the last code commit:

* `test` in all modules: 2,059 tests, 0 failures, 51 skipped. After the review commits, the 1,862 tests
  of the affected modules ran again without a failure. `uPortal-webcomponents:vpTest` can't start
  here, because Chromium 1248 is missing (MOD-I373).
* `spotlessCheck`, `codenarcMain`, `codenarcTest`, `spotbugsMain` and `checkWarSpringJars` pass. The
  SpotBugs baseline loses the 2 entries of the deleted class.

## Not verified

* Nothing here ran on Spring 6.2. The trial branch did, with its own versions of items 1 to 3.
* No portal was started. The attribute swapper was tested with mocks and a real `PersonImpl`.
* The HTTP replay didn't run. It doesn't need a new entry. Its PAGS requests are three GETs and a POST that
  answers 400, and those answers don't change. The refused GETs still end at the static `500.html`.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I591 | `TransactionManagerCachingTransactionInterceptor` is gone, and Spring caches the transaction managers. With 4 threads a lookup takes about 16 ns, and took about 310 ns. At the switch only the signature in `DialectAwareTransactionInterceptor` changes. |
| MOD-I592 | Spring 6.2 matches the type arguments of injection points. The aggregation DAOs are injected through a wildcard, and `GenericInjectionPointsTest` fails on a new mismatch. |
| MOD-I593 | Since Spring 6, `getMessage()` of a Spring exception leaves out the cause. Log lines that print only the message add the root cause, or log the stack trace. Answers of the PAGS API have a fixed text. |
| MOD-I594 | Cernunnos no longer brings JavaMail 1.4.1. The `exclude` lines keep their `javax` names after the switch. |
| MOD-I595 | The attribute swapper stores a serializable copy of the attribute names, so flows opened after a swap no longer fail. |

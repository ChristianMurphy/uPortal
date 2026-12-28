# APIs that Spring 6 and Servlet 3.1 changed

Branch `refactor/spring-6-removed-apis` in uPortal, from `feat/uportal-6` at `29f02cb`. A trial
build on Spring 6.2 and Jakarta listed edits that already work on Spring 5.3 and `javax`. This
branch makes them, one commit each. uPortal-start doesn't change.

| Commit | Change |
| --- | --- |
| `refactor(spring): replace @Required with explicit checks` | 26 classes and 2 XML files |
| `refactor(spring): give every Assert call a message` | 20 calls in 13 files |
| `refactor(events): check LRS answers with is2xxSuccessful` | 3 calls in 2 files |
| `test(arch): forbid @Required and Assert without a message` | 2 ArchUnit rules |
| `build(pluto): compile Pluto against Servlet 3.1` | 3 output streams, 6 build files |
| `build(io): run XJC in its own JVM` | `uPortal-io-jaxb/build.gradle` |

The brief counted 14 files with a one-argument `Assert` call. There were 13, and the ArchUnit rule
agrees.

## What replaced each `@Required`

`RequiredAnnotationBeanPostProcessor` checked only that a bean definition set the property. It
skipped beans from `@Bean` methods and objects made with `new`.

| Class | Now | Why |
| --- | --- | --- |
| `DefaultTinCanAPIProvider` (and the batch provider) | check | sites edit `tincanAPIContext.xml` |
| `PortletExecutionEventConverter` | check | same |
| `BasicAuthInterceptor`, `ZeroLeggedOAuthInterceptor` | check | same |
| `RenderingPipelineBranchPoint` | check | documented extension point |
| `BranchingRenderingPipeline`, `RedirectRenderingPipelineTerminator` | check | sites declare them for a branch |
| `ProfileFNamePredicate` | check | same |
| `SimplePredicate` | check in its `@PostConstruct` method | same. Without a value it was false |
| `ServerProfileMapperImpl` | check | `userContext.xml` has it as an example to copy |
| `StickyProfileMapperImpl` | check in its `@PostConstruct` method | uPortal's XML doesn't declare it, so only sites do |
| `CasLoginRefUrlEncoder` | check | sites pick and declare login URL encoders |
| `UrlMultiServerNameCustomizer` | check | sites can declare more customizers |
| `AbstractDom4jExporter`, `CernunnosDataExporter`, `SqlPortalDataFunction` | check | sites can add exporters |
| `PortalRootPersonAttributeDao` | constructor | an `@Bean` method creates it |
| `LoginPortletHelper`, `PortletRedirectionController` | none | `@Resource` fails without the bean |
| `AttributeSwapperHelperImpl`, `ProfilesDataFunction`, `PermissionSetsDataFunction` | none | only uPortal's XML declares them |
| `AspectApplyingAspect`, `AspectJAroundAdviceFactory`, `DataSourceSchemaExport` | none | same |
| `JavaManagementServerBean` | none | only `JavaManagementServerListener` creates it, and it warns about a bad port |

"Check" means `afterPropertiesSet` unless the row says otherwise. `InitializingBean` keeps its
package in Spring 6, and `@PostConstruct` moves to `jakarta.annotation`.

The XML-wired beans keep their setters. A constructor would stop a portal whose overlay has its
own copy of one of these XML files.

## Evidence

* `RequiredPropertiesTest` creates each checked bean with one property missing and expects the
  bean's name and the property in the error. It also covers the `@Resource` beans, and reads
  uPortal's XML files for the beans whose wiring is fixed.
  With the checks removed, its four tests of checked beans fail with "expected BeanCreationException
  to be thrown, but nothing was thrown". With `personAttributeDao` removed from the attribute
  swapper in `flowsContext.xml`, the XML test fails and gives that property.
* `PortalRootPersonAttributeDaoTest` covers the constructor.
* ArchUnit: with `@Required` and a one-argument `Assert.notNull` put back into
  `GuestUserPredicate`, both new rules fail and give the method. The rules aren't frozen, and the
  freeze store doesn't change.
* Pluto: `ServletOutputStreamsTest` calls the new methods on the 3 streams. Comparing the 6 Pluto
  jars before and after, only the 3 stream classes and `HttpServletPortletResponseWrapper` (which
  contains one of them) differ.
* XJC: before and after, the 84 generated sources are the same apart from the "Generated on" date,
  and the class files are the same byte for byte. A second run is up to date, and after
  deleting the output, `--build-cache` restores it. A broken schema fails the task with the file
  and line.
* The tests of the 20 changed modules pass on JDK 21 and on JDK 25. Each run had 1231 tests and
  skipped 51 of them. `spotlessCheck` and `spotbugsMain` pass on JDK 21. XJC on JDK 25
  generates the same sources.
* Not run: a portal in Tomcat, and XJC on Windows. A topic push runs CI on Linux only.

## Choices

* The Pluto streams throw `IllegalStateException` from `setWriteListener`. The Servlet API gives
  that exception for a request that isn't asynchronous.
* The Pluto modules use `servletApiDependency`, and `plutoServletApiDependency` is gone.
* The `xjc` task keeps its name and output directory. The build cache may now store its output. XJC
  runs with `-quiet`, which leaves out its list of files and still prints errors.
* The generated headers keep their date, so that this change could be compared.
* `PortalRootPersonAttributeDao.setDelegatePersonAttributeDao` is gone. UPGRADING-6.0 has it.

## After the review

CI run 51227735988 passed on `fe11dec54`. The review asked for these:

* `xjc` empties its output directory first. With `ExternalUser` renamed in `bindings.xjb`, a rebuild
  with `--build-cache` has only the new class, and so does the copy restored from the cache after
  `build` is deleted. Before, both classes came back. The sources of the unchanged schemas are
  still the same.
* The `Assert` rule also finds method references such as `Assert::notNull`, and
  `doesNotContain` with two arguments. It fails on a seeded use of each. The deprecated methods in
  Spring 5.3's `Assert` are these and the ones with one argument.
* `HttpServletPortletResponseWrapper` guards `setContentLengthLong`, which used to reach the
  portal's own response. The 3 tests in `ContentLengthTest` fail without the guard. The portlet API
  takes an `int`, so a longer length is left out.
* UPGRADING-6.0 says what to do with a copied `applicationContext.xml` and with a subclass that has
  its own `afterPropertiesSet`.

## Left out

The brief left out the servlet methods that Servlet 6 dropped, such as `encodeUrl` (portlets may
still call them), and the CC/PP `ProfileFactory` call.

## LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I575 | Spring | Spring 6 removed `@Required`. 26 classes relied on it to stop the portal when a bean definition left a property out. | **Fixed:** 16 classes check their properties at startup, one takes its property in the constructor and 9 don't need a check. An ArchUnit rule blocks new uses. |
| MOD-I576 | Spring | Spring 6 removed the `Assert` methods without a message. uPortal had 20 such calls in 13 files. | **Fixed:** each has a message. An ArchUnit rule blocks new uses. |
| MOD-I577 | Portlets | Pluto's 3 `ServletOutputStream` subclasses lacked `isReady` and `setWriteListener`, so a call to either ended in an `AbstractMethodError`. | **Fixed:** the modules compile against Servlet 3.1, and the streams have both methods. |
| MOD-I578 | Portlets | `HttpServletPortletResponseWrapper` guarded `setContentLength` but not Servlet 3.1's `setContentLengthLong`. A servlet that a portlet included could set the length of the whole page. | **Fixed:** both go through the same check. |
| MOD-I579 | Build | The `xjc` task ran the jaxb2-basics Ant task inside Gradle's JVM, set a system property there, and didn't declare the XJC classpath as an input. | **Fixed:** XJC runs in its own JVM. The generated classes are the same. |

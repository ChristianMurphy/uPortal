# Library changes possible before the Jakarta switch

Branch `build/jakarta-library-bumps`, from `feat/uportal-6` at `29f02cbd4a`. Each commit stands
alone.

## What changed

| Library | Change | Why it is safe |
| --- | --- | --- |
| `spring-ldap-core-tiger` | Removed from uPortal-groups-ldap | The jar holds only `org.springframework.ldap.core.simple`. No Java or XML file names it. Maven Central has no version after 2.4.4 |
| `javax.mail` | Removed from uPortal-tenants | No class there uses it. uPortal-portlets declares it, and the WAR still contains it |
| XStream | Stays, with `mxparser` and `xmlpull` | `mvcServletContext.xml` creates Spring's `XStreamMarshaller`, which the view resolver of `/api` needs, for JSON answers too. See "XStream" below |
| `webjars-locator-core` | Removed from the WAR, with `classgraph` | uPortal has no Spring resource handlers and unpacks its WebJars at build time |
| dom4j | `dom4j:dom4j` 1.6.1 becomes `org.dom4j:dom4j` 2.2.0 | See below |

## XStream

A first version of this branch removed XStream, because no Java file or Gradle file names it. The
search missed `XStreamMarshaller` in `mvcServletContext.xml`. `MVCDispatcherServlet` loads that
file for `/api/*`, and the view resolver failed with a `NoClassDefFoundError`.
`SpringXmlContextsTest` checks that file, and passed: the class loads, and fails only when Spring
reads its methods.

* `SpringXmlContextValidator` now reads the constructors, methods and fields of every bean class
  in every Spring file. Without XStream it reports that bean and no other. The test
  classpath gets `ccpp`, which uPortal-start keeps in Tomcat's shared libraries, because
  `LocalCCPPProfileServiceImpl` needs it.
* `MvcServletContextViewsTest` creates the view resolver from the file, and renders an XML and a
  JSON answer.
* A scan of the WAR looked for classes that refer to a class of a removed jar and don't find it
  elsewhere. Outside XStream it found three classes of spring-webmvc that use
  `webjars-locator-core`: `ResourcesBeanDefinitionParser`, `ResourceChainRegistration` and
  `WebJarsResourceResolver`. No Spring file of uPortal has the `mvc:resources` element that leads
  to them, and the parser checks that the library is present. No class refers to the other removed
  jars.

## dom4j and Cernunnos

* Cernunnos 1.4.0 names 83 dom4j classes, methods and fields, and Jaxen 1.1.1 names 46. A
  reflection check (`jakarta-library-spikes/cernunnos/RefCheck.java`, with the package changed)
  finds all of them in 2.2.0.
* `CrnCompileAllTest` from the same directory, copied into uPortal-webapp for one run, compiles
  every `.crn` script of uPortal with 2.2.0.
* uPortal's own code needed one change: 18 casts in `RDBMDistributedLayoutStore`, because
  `selectNodes` returns `List<Node>`.
* dom4j 2 refuses element and attribute names that are invalid in XML. uPortal's names are
  constants or come from parsed XML.
* `new SAXReader()` in dom4j 2 doesn't load external DTDs. An entity from one becomes empty text
  without an error (tried with both versions). `load-external-dtd` turns it on again. No `.crn`
  script or data file of uPortal and uPortal-start uses a DTD.
* `xml-apis` 1.0.b2 leaves the WAR with dom4j 1.6.1. The NewsReader script of uPortal-start that
  uses dom4j runs in that portlet's own web application, which this branch doesn't change.

## Evidence

* Tests of uPortal-webapp, uPortal-groups-pags, uPortal-io-core, uPortal-io-types,
  uPortal-layout-core, uPortal-layout-impl and uPortal-tenants: 739 tests with
  `CrnCompileAllTest`, of which 50 are skipped and none fail.
* `spotbugsMain` and `spotlessCheck` pass on every module, and `checkWarSpringJars` passes.
* `MvcServletContextViewsTest` and `SpringXmlContextsTest` fail without XStream and pass with it.
* The WAR has 236 jars. The ones that left are named in the table and the list above.

## Left out

* `commons-math3` stays an `api` dependency of uPortal-rdbm. After MOD-I414 no class there uses
  it, but uPortal-portlets reads its `StatisticalSummary` through that module. Moving the
  declaration to uPortal-events is a separate change.
* A test for `spotbugsBaseline` entries that no longer match. The task drops them when it runs.

## Choices for the owner

* `CT_CONSTRUCTOR_THROW` on `PortalDataKey` and `ChannelDescription` went into the baselines, as
  131 findings of this kind did before. The fix is to make the classes `final`, which would
  stop overlays from extending them.

## Proposed rows

* **MOD-I598**: XML answers of `/api` through XStream: keep or drop at the Jakarta switch. Since
  Spring 5.3, `/api/groups.xml` and the like answer 404. From reading the mappings, XML is left
  only where a path ends in a variable and its value ends in `.xml`, as in
  `/api/v5-0/people/{username}`. The user `ann.xml` gets XML there by accident. The XML follows from
  the Java classes, and no client of it is known. Dropping it means removing the `MarshallingView`
  bean and XStream together, because one missing library also stops the JSON answers. Open, for
  the owner.
* **MOD-I599**: `spring-ldap-core-tiger`, `webjars-locator-core` and uPortal-tenants'
  `javax.mail` are declared and unused. **Done** on this branch.
* **MOD-I600**: dom4j 1.6.1 (P5-i). **Done** on this branch: 2.2.0, with the old artifact excluded.

# Library changes possible before the Jakarta switch

Branch `build/jakarta-library-bumps`, from `feat/uportal-6` at `29f02cbd4a`. Each commit stands
alone.

## What changed

| Library | Change | Why it is safe |
| --- | --- | --- |
| `spring-ldap-core-tiger` | Removed from uPortal-groups-ldap | The jar holds only `org.springframework.ldap.core.simple`. No Java or XML file names it. Maven Central has no version after 2.4.4 |
| `javax.mail` | Removed from uPortal-tenants | No class there uses it. uPortal-portlets declares it, and the WAR still contains it |
| XStream | Removed from the WAR, with `mxparser` and `xmlpull` | uPortal never names it. Groovy's `XStreamUtils` and Spring's `XStreamMarshaller` are the classes that need it, and uPortal doesn't use them |
| `webjars-locator-core` | Removed from the WAR, with `classgraph` | uPortal has no Spring resource handlers and unpacks its WebJars at build time |
| dom4j | `dom4j:dom4j` 1.6.1 becomes `org.dom4j:dom4j` 2.2.0 | See below |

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
* `xml-apis` 1.0.b2 leaves the WAR with dom4j 1.6.1. The NewsReader script of uPortal-start that
  uses dom4j runs in that portlet's own web application, which this branch doesn't change.

## Evidence

* Tests of uPortal-webapp, uPortal-groups-pags, uPortal-io-core, uPortal-io-types,
  uPortal-layout-core, uPortal-layout-impl and uPortal-tenants: 737 tests with
  `CrnCompileAllTest`, of which 50 are skipped and none fail.
* `spotbugsMain` and `spotlessCheck` pass on every module, and `checkWarSpringJars` passes.
* The WAR has 233 jars. The ones that left are named in the table and the list above.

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

* **MOD-I?**: `spring-ldap-core-tiger`, XStream, `webjars-locator-core` and uPortal-tenants'
  `javax.mail` are declared and unused. **Done** on this branch.
* **MOD-I?**: dom4j 1.6.1 (P5-i). **Done** on this branch: 2.2.0, with the old artifact excluded.

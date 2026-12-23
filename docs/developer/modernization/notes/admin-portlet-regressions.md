# Handoff: admin-portlet-regressions

The branch is `fix/admin-portlet-regressions`, in uPortal only, from `feat/uportal-6` at
`29f02cbd4`. It fixes the faults that the note `admin-portlet-specs.md` on uPortal-start's branch
`test/admin-portlet-specs` describes. The options for
Dynamic Respondr Skin are below, for the owner to decide. Its code is as before.

## Fixes

| Tool | Cause | Fix | In upstream `master`? |
| --- | --- | --- | --- |
| Statistics, reports | `reportGraph.jsp` used `commandName`, which Spring 5 removed | `modelAttribute` | No. Upstream is on Spring 4.3, where `commandName` works |
| Statistics, chart data | The JSON answer is the whole model, including the report form, whose dates are `java.time` values since 6.0 | The form writes its dates as `[2026,10,1]` | No. Upstream still has Joda-Time and its Jackson module |
| Translator | `form.action` returns the hidden field called `action`. The portlet also refuses `multipart/form-data` | Reads the attribute and sends the form URL-encoded. An error now appears when saving fails, and every element with a value is filled | Yes, since 5.17.3 (`3c1a44517`). The upload type comes from the same commit. I didn't test how upstream's server answers it |
| Marketplace, ratings | `entry.jsp` called jQuery's `modal()` | Call removed, since the dialog starts hidden | Yes, since 5.17.3 (`3c1a44517`) |
| Marketplace, titles | The script put titles, captions and reviews into its strings without escaping them. A portlet called "What's new" couldn't be rated | They are escaped for JavaScript | Yes, for titles since 4.1.0 (`fd3157db0`), so older than the other Marketplace faults |
| Marketplace, search | The search applied to the category column only | Searches every column | Yes, since 5.17.3 (`3c1a44517`) |
| User Administration | `PersonFormValidator` didn't ask for a username | It does, before the account is stored | Yes, since 3.3.0-M1 (`a2b0cea15`), which added user creation. There the validator also never runs, because its bean has the wrong name (MOD-I195). A fix upstream needs the alias too |
| Fragment Administration | The list's first line has the value `NONE`, and the helper signed in under any name | The helper signs in only as the owner of a fragment, and shows the list again otherwise | Yes, since 3.3.0-M1 (`376784aa4`), which made it a Web Flow. I didn't check the portlet from before that |

The releases come from the tags that contain each commit. I read upstream's code at `45f199c30` and
didn't run it.

More about some of them:

* `commandName` is the only attribute that `spring-form.tld` lost between 4.3.30 and 5.3.39, and
  `spring.tld` lost none. No other JSP or tag file uses it.
* A username of no-break spaces counts as blank too.
* `spring:message` formats a text even without a code, and drops its apostrophes. The page uses
  `spring:escapeBody` for captions and reviews.
* The dates' JSON is what Jackson 2.21.3 with its Joda-Time module and Spring 4.3.30 wrote for a
  `DateMidnight`, run with the jars that 5.17.9 uses.
* The other classes with `java.time` getters don't reach a JSON view, as far as a search of the
  controllers shows. The exception is `PortletReleaseNotes`, which has a serializer of its own.
* A stored message was sent without its code, because the script filled only the heading. The
  server ignored a message if either was blank, and still answered 200. Both fields are
  required in the form now, and the server answers 400.
* The number of reviews and the average stay as they were right after a rating. I didn't look
  into when the portal counts them.

## Evidence

* Unit tests, each seen to fail without its fix: `RemovedLibraryFeaturesTest` (`commandName`),
  `MarketplacePageScriptsTest` (Bootstrap plugins called through jQuery, and text that isn't escaped), `LoginTotalsStatisticsControllerTest`,
  `PersonFormValidatorTest`, `FragmentAdministrationHelperTest`.
* The Translator and the Marketplace search are scripts in the page. uPortal has no test setup for
  those, so their test is the Playwright spec in uPortal-start.
* A local portal on HSQLDB and JDK 11 with Chromium 1243. Temporary specs, not committed, passed
  for each of these:
  * a portlet's translation, a new message and a changed one are saved
  * a failed save shows the error
  * a rating is there after a reload, also for a title with an apostrophe and a review with
    quotes, a backslash and two lines
  * a message with only spaces is refused
  * the search finds titles and categories
  * a blank username is refused, twice in a row
  * "Go" without a choice shows the fragment list again
  * all seven reports open, and the chart data answers 200
* The HTTP replay against 5.17.9, run before the review's fixes, has no unexplained difference, and uPortal-start doesn't need a new entry.
* All tests of the three changed modules, SpotBugs on the two with Java changes, `spotlessCheck`
  and ESLint pass.
* Not checked: a drawn chart, because the page loads Google's library from the internet.

## What upstream needs

I checked with `git apply --check` against `45f199c30`. There are no upstream branches yet.
The commits are those of the topic branch. Landing 28 folded some of them together.

| Fix | Commits here | Needed for upstream |
| --- | --- | --- |
| User Administration | `fb4f69ddf`, `56a08a963` | The code and messages apply. `PersonFormValidatorTest` doesn't exist there, and the one here also tests the check of the current password, which upstream lacks. Write a small test with only the username cases. Add the alias `accountFormValidator` to `flowsContext.xml`, or the validator never runs |
| Fragment Administration | `acf49d860` | The code and the test apply. In `uPortal-api-internal/build.gradle`, add `testImplementation "${portletApiDependency}"` in place of the Pluto project that this branch adds |
| Marketplace | `a47c869c6`, `cda947793`, `7df67c214` | The pages of the first commit apply. Fold in the second one and leave out `RemovedLibraryFeaturesTest` |
| Translator | `8fd2fba51`, `af3c59198` | The first applies as it is, and the second goes on top of it |

I didn't build or run any of these on upstream.

## Assertions of `test/admin-portlet-specs` that change

I ran these specs with the fixes, except those of Statistics, which ran with its two fixes only.

| Spec | Test | Now |
| --- | --- | --- |
| `statistics.spec.ts` | can't open any report (defect) | `startDate` is visible and `error` isn't |
| `statistics.spec.ts` | can't give the data for the chart (defect) | status 200, not 503 |
| `translator.spec.ts` | doesn't save a portlet's translation (defect) | `saved` is visible, and the new title is there after a reload |
| `translator.spec.ts` | doesn't save a new message (defect) | `saved` is visible, and the message is in the list |
| `portlet-marketplace.spec.ts` | searches the categories, not the titles (defect) | "bookmarks" finds Bookmarks. The part about "demonstration" still holds |
| `portlet-marketplace.spec.ts` | doesn't save a rating (defect) | the page stays, reports success, and shows the stars and the review after a reload. "(0 reviews)" still holds. `submitRating()` waits for a page load that no longer comes |
| `fragment-administration.spec.ts` | shows the portal's error when nothing was chosen (defect) | the list is shown again, and `refusal` isn't |

No test covers the blank username. It can have one now, because the account is no longer stored.

"adds a portlet to the user's page and to the favorites" failed once and passed when I ran it
again. The page suggests random related portlets, and one titled "Welcome" then matches the text
that the test looks for in the menu. The locator should look inside the menu only.

## Other uses of old Bootstrap features

Found by a search of the JSPs, tag files, scripts and XSL. None of these is changed.

jQuery calls to Bootstrap plugins: none are left. The `tooltip()` calls in
`edit-portlet/portletConfig.jsp` (lines 1012, 1024 and 1084) are jQuery UI's.

| Old name | Where | Effect |
| --- | --- | --- |
| `hidden` | `DynamicRespondrSkin/skinConfig.jsp` 66, 103, 137, 161, 163 | The colors and the loading icon always show |
| `hidden` | `content.xsl` 442 and 446, `respondr.xsl` 327 to 342 | `content.scss` and `common.scss` have rules for some of these. I didn't check each one |
| `hidden` | `modern-layout-preferences.js` 223 | Not checked |
| `data-ride`, `data-interval`, `data-wrap`, `data-slide` | `Marketplace/portlet/entry.jsp` 327, 347, 351 | Bootstrap 5 reads `data-bs-*`. The screenshots' arrows probably don't work. Not tried |
| `glyphicon`, `glyphicon-*` | `portletConfig.jsp` (seven icons), `tenantManager.jsp` 76, `content.xsl` 755 | Bootstrap has no such icons since version 4 |
| `dropdown-menu-right` | `user-manager/viewUserDetails.jsp` 67 | Now `dropdown-menu-end` |
| `btn-xs` | `tags/edit-portlet/preferenceInput.tag` 36 | A button of normal size |
| `label` | `edit-group/editDetails.jsp` 57 and 61, `PopularPortlets/listPortlets.jsp` 182 | `portal-admin.scss` has a rule for the class |
| `pull-right` | `modern-entity-selector.js` 356 | Now `float-end`. The portal's `font-awesome.css` still has a rule |
| `sr-only` | `content.xsl` 433, `modern-fragment-permissions-manager.js` 194 | Works, `variables.scss` defines it |

## Dynamic Respondr Skin: for a decision

**What 5.17 does.** The portlet appends its preferences to `<skin>.less` as LESS variables and
compiles that with `org.lesscss:lesscss` 1.7.0.1.1, which runs in Rhino. Up to 5.17.2 uPortal had
`defaultSkin.less` and the LESS files behind it. 5.17.3 (`3c1a44517`) replaced them with SCSS and left the
portlet as it was. From the code, 5.17.3 to 5.17.9 fail as 6.0 does when the feature is on, because
there is no `defaultSkin.less`. I didn't run 5.17. Upstream `master` has the same files.

**Why a LESS skin fails too.** `common.less` still has its old imports, inside comments. The library
looks for imports with a text search that doesn't know comments, and stops at
`less/variables.less`, which is gone. I saw this with `playwrightSkin.less` from the deployed
portal. `lessc`, which uPortal-start uses at build time, skips the comments. Without those
comments, the skin would still be plain Bootstrap CSS, without uPortal's own rules.

**What else reads LESS.**

* In uPortal, only this portlet uses the library. `common.less` is there for custom skins.
* uPortal-start's `overlays/uPortal/build.gradle` compiles custom skins with `lessc`, from the
  template in `etc/skin`.
* `docs/implement/frontend/SKINNING_UPORTAL.md` and its French copy describe LESS skins, and the
  comments in `skinList.xml` and `portlet.xml` describe the portlet's use of it.

**What SCSS would cost.**

1. A compiler. `de.larsgrefer.sass:sass-embedded-host` 4.7.0 runs Dart Sass from Java and is built
   for Java 8. It starts a native program that it unpacks, so the server has to allow that. Its
   programs for eleven platforms add 49 MB to the web application. libsass bindings such as jsass
   are an older, native alternative that I didn't try.
2. `variables.scss` needs `!default` on `$color1` to `$color6`, and the preferences have to come
   before the skin. In LESS they come last. I tried both with the `sass` command: with the change,
   a new `$color1` reached the CSS in 17 places, and appended variables had no effect.
3. The portlet's service has to write SCSS, with Bootstrap's SCSS on the load path. The web
   application already contains it. One compilation took 1.5 seconds on the command line.
4. A right-to-left copy isn't made for compiled skins (see UPGRADING-6.0), and the form is on the
   page twice.

I'd guess a few days with tests, and the S3 storage needs a check of its own.

**Options.**

| Option | For | Against |
| --- | --- | --- |
| Compile SCSS | Tenants can change colors in the browser | The costs above, for a feature that has been broken since 5.17.3 |
| Set CSS custom properties from the preferences | No compiler and no files. Works on a cluster | `lighten()` and `darken()` in the SCSS need a CSS replacement, and custom skins need new rules |
| Remove the feature | Drops Rhino, the LESS library and the S3 code | Sites on 5.17.2 or older that use it lose it |

I recommend CSS custom properties, if a site needs the feature. Until the owner decides, the
settings page could refuse to turn it on for a skin without a `.less` file, since doing so takes
the style away from every page.

## LOG rows

| Row | Area | Issue | Proposed status |
| --- | --- | --- | --- |
| MOD-I581 | Statistics | No report opened, because of `commandName`. The chart data answered 503, because of `java.time` dates in the report form. | Fixed on `fix/admin-portlet-regressions`. Regressions of 6.0 only. |
| MOD-I582 | Translator | It couldn't save a translation, and didn't say so. | Fixed on the same branch. Upstream has it since 5.17.3. |
| MOD-I583 | Marketplace | It couldn't save a rating, and searched categories only. A title with an apostrophe couldn't be rated either. | Fixed on the same branch. Upstream has the first two since 5.17.3, and the third since 4.1.0. |
| MOD-I584 | User Administration | The empty form of a new user stored an account with a blank name. | Fixed on the same branch. Upstream has it since 3.3.0-M1. |
| MOD-I585 | Fragment Administration | "Go" without a choice signed an administrator in as a new user called NONE. | Fixed on the same branch. Upstream has it since 3.3.0-M1. |
| MOD-I586 | Skins | Dynamic skins compile LESS, and uPortal's skins are SCSS since 5.17.3. | Open. The options are SCSS, CSS custom properties or removal. |
| MOD-I587 | Respondr | Pages still use classes and attributes that Bootstrap 5 dropped, such as `hidden`, `glyphicon` and `data-slide`. | Open. This note lists them. |

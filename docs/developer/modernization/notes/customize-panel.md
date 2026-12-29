# The Customize panel and changes to one's own layout

Branch `fix/customize-panel-2` in uPortal and uPortal-start. 5.17 has the same faults.

## Causes and changes

| Fault | Cause | Change |
| --- | --- | --- |
| A portlet dragged from the panel onto the page disappeared | The drop handler looked for `up.LayoutPreferencesPersistence`, which no script defines | It saves the way the Add button does |
| A drop below a locked portlet would have been a 400 | It asked for a place after that portlet, which the portal refuses | It asks for the place before the next portlet, or for the end of the column |
| Opening the panel made every portlet on the page draggable as a whole | The panel's drag code took the page's portlets too, and their drop would have added a portlet by a node id | Only the panel's portlets. Moving one is the work of `PortletReorderer` |
| "Add to my Layout", in the options of a portlet, did nothing | `window.jQuery` isn't set in the theme, and `arguments.callee` is an error in strict mode | It uses the theme's jQuery and sets up the form once |
| A search or a category was empty after the down arrow | The number of the page stayed | It starts at the first page |
| The panel was English for everyone | The scripts had their own words | It uses the texts that the page has already |
| The panel asked for `/uPortal/...` in every portal | Fixed paths in the scripts | It uses the URLs that the theme passes to `LayoutPreferences` |

The panel's own Add button worked before. So did the Move and Remove options of a portlet and the
changes to tabs.

### Choices

* The words come from `gallery.jsp` and from the messages in `respondr.xsl`, which both have them
  since the Fluid version. So the page's markup changes only in the search field's placeholder, and
  only for a language other than English.
* `even`, the name of a layout, was translated as "also" or "even now" in five languages. Nothing
  else uses that key. A native speaker should look at the Japanese and Macedonian words.
* The dialog of "Add to my Layout" makes the choice of a tab required. The browser then says so.

## Evidence

* `tests/ux/smoke/customize-layout.spec.ts` in uPortal-start changes a real layout. It has eight
  tests, and each reads the layout that a new sign-in gets where the test changes one. On 6a0b416977
  six fail. The tests of the Add button and of removing a portlet pass there. With the branch all
  pass, on Chromium, Firefox and WebKit. On WebKit a drag from the panel starts only after a longer
  way than on the others, since the handle is a link. The test moves far enough for that.
* The other tests of `tests/ux/smoke` and `tests/ux/i18n` passed with both branches of this topic
  pair together (232 passed, 9 skipped, Chromium 1243).
* `customize-panel.test.js`, the first Vitest test of the theme's scripts, fails in all seven tests
  with the earlier scripts. It covers another path than `/uPortal`, which no browser test does.

## Unit tests of the theme's scripts

`npm run test-js` runs Vitest with jsdom (`uPortal-webapp/vitest.config.mjs`). The scripts are still
plain ones: `loadThemeScripts` runs them on the window, as the page does.

* Vitest 5.0.3 and jsdom 29.1.1 have the MIT license, which is in the ASF's Category A. Both are
  actively maintained and have large test suites. Neither is in the war.
* jsdom 30 and later need Node 24.15, and the build has 24.11.1. Renovate keeps jsdom below 30.
* Vitest has the version of the web components, and Renovate moves both together.
* Vitest brings Vite, which brings Lightning CSS (MPL-2.0, Category B). It is only a development
  tool here, and the web components' build has it already. jsdom brings lru-cache
  (BlueOak-1.0.0, Category A).
* Vite needs a later PostCSS than the root project had, so npm moved PostCSS from 8.4.41 to 8.5.35,
  and also picocolors, nanoid, source-map-js, yaml and `@types/node`. RTLCSS makes
  `defaultSkin-rtl.css` with that PostCSS. The skin built on 6a0b416977 with the old and with the
  new lock file is the same, byte for byte, in all of its 12,399 files.

## Would it apply to 5.17 (657741e9b)

| Commit | Applies |
| --- | --- |
| `fix(gallery): show the first page of a search in the Customize panel` | After a conflict of a few lines, since 6.0 also changed how the search term is read |
| `fix(gallery): add a portlet dragged from the Customize panel` | Yes |
| `fix(theme): open the dialog of Add to my Layout` | Yes |
| `fix(gallery): show the Customize panel in the user's language` | Yes |
| `fix(i18n): translate even as the name of a column layout` | After a conflict on the next line of each bundle |
| `fix(gallery): use the portal's own context path in the Customize panel` | After a conflict of one line |
| `fix(gallery): set the panel's texts as text` | It needs the commits before it, and nobody has tried it on 5.17 |
| `test(theme): start unit tests of the theme's scripts with Vitest` | After conflicts in `CI.yml`, `AGENTS.md` and the lock file |

They were cherry-picked in a separate checkout and not run there. The browser tests use helpers that
5.17's uPortal-start may not have.

## Left

* German, Swedish, Japanese and Macedonian have no `all(categories)` and no `search.for.stuff`, so
  those two texts are in English there.
* `modern-entity-selector.js` has a fixed `/uPortal/api/v4-3/pags/` path.
* The icon for a portlet without one is at `/resource-server/...`, as elsewhere in the theme.
* The up and down arrows of the panel have no name for a screen reader. The script removes the text
  that `gallery.jsp` has for them.
* No run had the portal under another path. Vitest covers the panel's URLs only.

## Proposed LOG rows

| Row | Area | Text | Status |
| --- | --- | --- | --- |
| MOD-I884 | Gallery | A portlet dragged from the Customize panel onto the page wasn't added, and "Add to my Layout" did nothing. 5.17 has it too | **Fixed** on `fix/customize-panel-2`. (`notes/customize-panel.md`) |
| MOD-I885 | Gallery | A search or category in the Customize panel was empty after paging. 5.17 has it too | **Fixed** on `fix/customize-panel-2`. (`notes/customize-panel.md`) |
| MOD-I886 | Gallery | The Customize panel was English for everyone and used `/uPortal` as a fixed path. 5.17 has it too | **Fixed** on `fix/customize-panel-2`. (`notes/customize-panel.md`) |
| MOD-I887 | Tests | The theme's scripts had no unit test | **Started** on `fix/customize-panel-2` with Vitest. (`notes/customize-panel.md`) |
| MOD-I888 | Gallery | The arrows of the Customize panel have no accessible name | **Open.** (`notes/customize-panel.md`) |
| MOD-I889 | UI | The entity selector has a fixed `/uPortal` path for PAGS groups | **Open.** (`notes/customize-panel.md`) |

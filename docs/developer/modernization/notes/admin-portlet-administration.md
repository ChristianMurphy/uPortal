# Handoff: Portlet Administration as an admin page

Branch `feat/admin-portlet-administration` in uPortal, on top of `feat/admin-shared-pickers`, and in
uPortal-start, on top of `feat/admin-pages-foundation-r2` with `test/admin-portlet-specs` merged. It
converts the flows `portlet-manager` and `edit-portlet`.

## From the flows to the page

| State of the flow | URL under `/admin/portlet-admin` |
| --- | --- |
| `listChannels` | `/`, with the search, filters, order and page in the URL |
| `confirmRemove` | `/portlet/delete?id=` |
| `chooseType` | `/portlet/new`, and `/draft/{draft}/type` to choose again |
| `choosePortlet` | `/draft/{draft}/portlet` |
| `portletConfig` | `/draft/{draft}`. `/portlet/edit?id=` makes the draft |
| `choosePrincipal`, `chooseCategory` (subflow `entity-selector`) | `/draft/{draft}/principals`, `/draft/{draft}/categories` |
| The dialog "Add Custom Group" | `/custom-group/`, the shared steps |
| `configMode` | A redirect to `/p/<fname>/max/render.uP?pCm=config` |

## Permissions

All of them are activities of `UP_PORTLET_PUBLISH`, on all portlets or on a category of the portlet. Each
request checks them, also when it goes on with a draft.

| Action | Permission |
| --- | --- |
| See a portlet in the list | `canManage` on the portlet, as in `/api/portlets.json` |
| Open its form | `MANAGE_CREATED` or stronger in one of its categories |
| Save or remove it | The right for its state and for the state it is planned to have |
| Give it a state | The right for that state in one of the chosen categories |
| Plan the publication or the expiration | `MANAGE` or `MANAGE_EXPIRED` |
| Publish a new one | `SELECT_PORTLET_TYPE` for its type |
| Choose groups, people and categories | The right to view them. What the user may not view is counted and stays |

The portlet had no preview and no permission editor. The form has checkboxes for BROWSE, SUBSCRIBE
and the configuration mode, so the shared permission editor isn't used here.

## Choices for the owner to confirm

* **The configuration mode opens at the portlet's own URL**, because a page can't show a portlet inside
  itself. The user stays there after saving, and needs `SUBSCRIBE` too. On the old portlet, a user with
  `MANAGE` on the category and `PORTLET_MODE_CONFIG`, but without `SUBSCRIBE`, could open the configuration (tried
  on a local portal). The page offers the button only to users with both permissions, and says so otherwise.
  The permissions on a new portlet are known only after it was saved. Its form always has the button.
* **The type's settings are described by the server.** The form sends the names of the fields that it
  showed, and only those change. The type and the portlet of a definition come from the draft.
* **No script fills in the name and the functional name** of a new portlet.
* **The times are those of the server.** Maintenance is stored in UTC with the offset 0, which
  `PortletMaintenanceScheduler` and `PortletAdministrationHelper` read in the same way. With another
  offset they didn't.

## Assertions that changed in the specs

| Spec | Before | Now | Why |
| --- | --- | --- | --- |
| `portlet-manager.spec.ts`, `portlet-editing.spec.ts` | `PUBLISHED`, `MAINTENANCE` in the list | the same words in any case | The list showed the state's code in every language |
| `entity-picker.spec.ts` | a stored choice can't be taken out | it can, on the page | The defect in the row "Entity picker" |

Both forms of each assertion pass on the portlet and on the page. The other changes are in the page
objects, such as a button in place of a link.

## Evidence

* `portlet-manager.spec.ts`, `portlet-editing.spec.ts` and `entity-picker.spec.ts` passed on the portlet
  before any change (14 of 14 tests).
* On the page, the same specs, `groups-manager.spec.ts`, `admin-pages.spec.ts` and the new
  `portlet-administration.spec.ts` ran together on a local portal (HSQLDB, JDK 11, Chromium 1243). 32 of 33
  tests passed. In the other one, the list answered 500 because of the race described below. The new spec
  passed after its lookup of a category stopped using the list.
* The HTTP replay on a reset local portal has no unexplained differences (2387 requests). It has new entries for
  the redirects of `/p/portlet-admin` and for `/api/v4-3/portlet/portlet-admin.html`.
* The accessibility ratchet passes for the page. The layout check passes at 320, 390, 768 and 1024 pixels
  without the entries that the portlet had in its baseline.
* The tests of `uPortal-admin-pages` pass with `feat/admin-shared-pickers` at `81d630a` merged. That merge isn't
  on the branch yet.
* `portlet-administration.spec.ts` signs in as administrators with `MANAGE` or `MANAGE_APPROVED` on one
  category only. They get 403 for other portlets, also with a changed id. One test runs without JavaScript.
* The tests of `uPortal-portlets` and `uPortal-admin-pages`, SpotBugs and the format check pass.
* Each view, and the form in several states, passes axe with the WCAG 2.1 A and AA rules at 320 and
  1366 pixels. No element is outside the screen at the six widths. axe found a seeded image without a text.
* The new tests of the helper fail without their fixes.

## Open

* A changed category shows up late, until `fix/portlet-admin-categories` is merged. The assertion of
  that defect in `entity-picker.spec.ts` is still the old one.
* A permission that was granted after a user signed in counts later, for the same reason as before
  (`fix/decision-marker-stamps`).
* When two administrators change one portlet, the last one to save overwrites the other.
* The list answers 500 when a portlet is deleted while the portal reads all of them. The query in
  `JpaPortletDefinitionDao.getPortletDefinitions` then throws an `EntityNotFoundException`.
  `/api/portlets.json` uses the same query, and `/api/portletList` fails in the same way. It happened in two
  of the local runs, where other specs delete portlets in parallel, so it can fail a CI run. The fix belongs in the DAO.
* `AdminPagesMvc` can't give a user `canManage` or `canConfigure`, and has no way to stub the registry. The
  tests here read the registry with reflection. The redirect to the configuration mode is tested in
  the browser spec.
* The tag `up:render-delegate` and the portlet delegation have no user in uPortal any more. They stay
  until the owner decides.
* Nobody has looked at the page in Firefox, in Safari or with a screen reader.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Portlets | A parameter that an administrator cleared in Portlet Administration kept its value. The code of December 2010, for uPortal 4.0, has the fault already. | **Fixed** ("fix(portlets): remove a parameter that an administrator clears"). |
| MOD-I? | Portlets | A portlet planned for 00:30 was published at 12:30, and one for 12:30 a day later. | **Fixed** ("fix(portlets): keep noon and midnight in publishing dates"). |
| MOD-I? | Portlets | A new portlet with a planned maintenance had no lifecycle state. Saving a published one after its maintenance should have started failed. | **Fixed** ("fix(portlets): give a portlet with planned maintenance its state"). |
| MOD-I? | Portlets | A maintenance could not be planned in a browser east of UTC, because the stored offset has no place for a minus. | **Fixed** by the page, which stores UTC. |
| MOD-I? | Persistence | Reading all portlet definitions fails with an `EntityNotFoundException` when another request deletes one of them. The admin list and `/api/portletList` then answer 500. | **Open.** |
| MOD-I? | Portlets | Types such as App Launcher hid the preferences that an administrator had added, and dropped them at the next save. A text area that a type describes was never saved. | **Fixed** by the page. |

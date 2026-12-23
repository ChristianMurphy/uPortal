# Handoff: Groups Manager as an admin page

Branch `feat/admin-groups-manager` in uPortal and uPortal-start, on top of `feat/admin-pages-foundation`
(uPortal `d6fab9234`, uPortal-start `be48fc313`). It converts the flows `groups-manager` and
`edit-group`, and adds two parts that later conversions need: drafts for tasks with several steps, and
the entity selector as a server-rendered template.

## From the flows to the page

| State of the flow | URL under `/admin/groups-manager` |
| --- | --- |
| `selectGroupType` | `/` |
| `selectGroup` (subflow `entity-selector`) | `/select/{draft}` |
| `reviewGroup` | `/group?key=`, and `/draft/{draft}` for a new group |
| `editDetails` | `/group/details?key=`, `/group/new?parent=`, `/draft/{draft}/details` |
| `editMembers` (subflow `entity-selector`) | `/draft/{draft}/members`. `/group/members?key=` makes the draft |
| `createChildGroup` | `/group/new?parent=` |
| `confirmRemove` | `/group/delete?key=` |
| `viewGroupPermissions` | `/group/permissions?key=` |
| `edit-permission` (subflow) | A link to Permissions Administration |
| The dialog "Add Custom Group" | `/custom-group/` and its steps |

## Choices for the owner to confirm

* **The permission editor** is a link to the Permissions Administration portlet until that is converted.
  That flow now opens a permission for the parameters `editOwner`, `editActivity` and `target`.
  `LinkFlowUrlHandler` starts a new flow for such a link. Without it the portlet continued the flow that
  the user had left there, and showed the earlier permission. Both can go with that flow.
* **The page checks `VIEW_GROUP`** before it shows a group.
* **A custom group needs at least one group.** Without a test, everybody would be a member.
* **The last step of a new group has a Save button.** The flow had a link there, which changed data
  with a GET.

## Evidence

* The characterisation spec `tests/ux/admin/groups-manager.spec.ts` passes on the page. It creates a
  group with a person in it and deletes that group. Save, the search results and the
  selection are buttons on the page and links in the flow, so the spec and its helpers now accept
  both. The run of the changed spec on the portlet is in the list of runs below.
* Module tests: `uPortal-admin-pages` has 97. Those of the page send every GET and POST as an
  administrator, a student and a guest, and every POST without the CSRF token. They also cover
  missing single permissions, with the check at the last step. Names come in several scripts.
* axe with the WCAG 2.1 A and AA rules, and the checks of MOD-D52 at six widths, find nothing in 13
  views of the page.
* A custom group with accents, a Chinese character and an emoji in its name was created through the
  page and showed up in its parent. The portal was local, on JDK 11 with Chromium 1243.
* The REST listings of permissions are the same before and after `PermissionAssignments` was taken out
  of the REST controller, for a group as principal and as target and for two users. One name differed,
  for the reason in the first proposed row.
* `permissions-manager.spec.ts` passes with the changed flow. Links to three permissions in a row each
  opened their own.

### Runs

| Run | What |
| --- | --- |
| uPortal CI 51235432624 | The push of this branch |
| uPortal-start CI 51235474294 | The push of the specs |
| uPortal-start Integration 51235486821 | The changed spec on the portlet, with uPortal `feat/admin-pages-foundation` |
| uPortal-start Integration 51235506635 | The spec on the page, with this branch |

## Open

* The members of a group and what a group contains are shown in full, as in the portlet. A group with
  thousands of direct members makes a long page.
* When administrators change the members of one group in parallel, the last one to save overwrites
  the others. The flow had the same behaviour.
* The breadcrumbs of the permission editor don't work (MOD-I58), so a user who opened it from a group
  leaves it through the portal's navigation. They answer 404 now, where MOD-I58 saw 405.
* `modern-entity-selector.js` and the flow `entity-selector` stay for Permissions Administration and
  Portlet Administration.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Permissions | `EntityTargetProviderImpl.getTarget` returns the first match over a `HashSet` of target types. For the category `local.25` it answered "Demonstration" on one start of the portal and "Toggle Resources Aggregation" on the next, because a portlet lookup also matches the key. The name in the permission lists depends on the start. | **Open.** Found while comparing the REST listings. A fixed order of the types, and a portlet lookup that refuses a group key, would settle it. |

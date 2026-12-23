# Handoff: Groups Manager as an admin page

Branch `feat/admin-groups-manager-r2` in uPortal, on top of `feat/admin-shared-pickers`, and in
uPortal-start, on top of `feat/admin-pages-foundation-r2`. It converts the flows `groups-manager` and
`edit-group`. It replaces the branch `feat/admin-groups-manager`, which was built before the shared
parts and has an older form of the URLs.

## From the flows to the page

| State of the flow | URL under `/admin/groupsmanager` |
| --- | --- |
| `selectGroupType` | `/` |
| `selectGroup` (subflow `entity-selector`) | `/select/{draft}` |
| `reviewGroup` | `/group?key=`, and `/draft/{draft}` for a new group |
| `editDetails` | `/group/details?key=`, `/group/new?parent=`, `/draft/{draft}/details` |
| `editMembers` (subflow `entity-selector`) | `/draft/{draft}/members`. `/group/members?key=` makes the draft |
| `createChildGroup` | `/group/new?parent=` |
| `confirmRemove` | `/group/delete?key=` |
| `viewGroupPermissions` | `/group/permissions?key=` |
| `edit-permission` (subflow) | `/permission`, the shared editor |
| The dialog "Add Custom Group" | `/custom-group/`, the shared steps |

## Choices for the owner to confirm

* **A custom group needs at least one group.** Without a test, everybody would be a member.
* **The last step of a new group has a Save button.** The flow had a link there, which changed data
  with a GET.

## Evidence

* The characterisation spec `tests/ux/admin/groups-manager.spec.ts` passes on the page. It creates a
  group with a person in it and deletes that group. Save, the search results and the
  selection are buttons on the page and links in the flow, so the spec and its helpers now accept
  both. The changed spec also passed on the portlet, in Integration run 51235486821.
* Module tests: `uPortal-admin-pages` has 168. Those of the page send every GET and POST as an
  administrator, a student and a guest, and every POST without the CSRF token. They also cover
  missing single permissions, with the check at the last step. Names come in several scripts.
* axe with the WCAG 2.1 A and AA rules finds nothing in 15 views of the page, the permission editor
  among them. The checks of MOD-D52 find nothing there at six widths.
* The permission lists of Portal Administrators, Everyone and Tenant Fragment Owners were opened, and
  each of 50 edit links in them led to the editor. In the portlet these lists were empty (see the note on
  the shared parts).
* A custom group with accents, a Chinese character and an emoji in its name was created through the
  page and showed up in its parent. The portal was local, on JDK 11 with Chromium 1243.
* The REST listings of permissions are the same before and after `PermissionAssignments` was taken out
  of the REST controller, for a group as principal and as target and for two users. One name differed,
  for the reason in the first proposed row. The later fix for groups changed the listings of groups.

## Open

* The members of a group and what a group contains are shown in full, as in the portlet. A group with
  thousands of direct members makes a long page.
* When administrators change the members of one group in parallel, the last one to save overwrites
  the others. The flow had the same behaviour.
* `modern-entity-selector.js` and the flow `entity-selector` stay for Permissions Administration and
  Portlet Administration.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Permissions | `EntityTargetProviderImpl.getTarget` returns the first match over a `HashSet` of target types. For the category `local.25` it answered "Demonstration" on one start of the portal and "Toggle Resources Aggregation" on the next, because a portlet lookup also matches the key. The name in the permission lists depends on the start. | **Open.** Found while comparing the REST listings. A fixed order of the types, and a portlet lookup that refuses a group key, would settle it. |
| MOD-I? | Permissions | The breadcrumbs of the permission editor (`edit-permission/editPermission.jsp`) are action URLs in plain links. The portal takes an action only as a POST, so each of them answers 404. | **Open.** Found while checking the links from the Groups Manager page. The conversion of Permissions Administration replaces the editor. |

# Handoff: Groups Manager as an admin page

Branch `feat/admin-groups-manager-r3` in uPortal, on top of `feat/admin-shared-pickers`, and in
uPortal-start, on top of `test/admin-portlet-specs`, with the three commits of
`feat/admin-pages-foundation-r2` replayed. It converts the flows `groups-manager` and
`edit-group`. It replaces the branches `feat/admin-groups-manager` and
`feat/admin-groups-manager-r2`.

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

## Refused changes

* A group that its store can't change, such as one from PAGS, has no links to edit or delete it. A request
  for such a change gets 403. The page refuses groups that it can't change.
* A group that is a member of itself, directly or through others, gets a message with its name. The same
  goes for a new group and its parent. `GroupAdministrationHelper` checks the whole change before the
  first step of it.
* A group that doesn't exist answers 404 to everybody who may open the page.
* The steps of a new group refuse a draft of an existing one with 404.

## Choices for the owner to confirm

* **A custom group needs at least one group.** Without a test, everybody would be a member.
* **The last step of a new group has a Save button.** The flow had a link there, which changed data
  with a GET.

## Evidence

* `GroupsRightsTest` runs the page with the portal's permission policy. Rights on all categories are for
  categories, and rights on all groups are for groups of people.
* The characterisation spec `tests/ux/admin/groups-manager.spec.ts` passes on the page. It creates a
  group with a person in it and deletes that group. Save, the search results and the
  selection are buttons on the page and links in the flow, so the spec and its helpers now accept
  both. The changed spec also passed on the portlet, in Integration run 51235486821.
* Module tests: `uPortal-admin-pages` has 176. Those of the page send every GET and POST as an
  administrator, a student and a guest, and every POST without the CSRF token. They also cover
  missing single permissions, with the check at the last step. Names come in several scripts.
* A browser went through the refused changes, with a PAGS group and with a circular membership. It also
  changed the same group in two tabs. Then it deleted a group that had a permission, between the review
  and the Save of a custom group.
* The HTTP replay has no unexplained difference. Its entries give the exact value or its absence for each
  field, the location among them.
* axe with the WCAG 2.1 A and AA rules finds nothing in 15 views of the page, the permission editor
  among them. The checks of MOD-D52 find nothing there at six widths.
* The permission lists of Portal Administrators, Everyone and Tenant Fragment Owners were opened, and
  each of 50 edit links in them led to the editor. In the portlet these lists were empty (see the note on
  the shared parts).
* A custom group with accents, a Chinese character and an emoji in its name was created through the
  page and showed up in its parent. The portal was local, on JDK 11 with Chromium 1243.
* The REST listings of permissions are the same before and after `PermissionAssignments` was taken out
  of the REST controller, for a group as principal and as target and for two users. One name differed,
  because the name of a target depended on the start of the portal (see the note on the shared parts). The later fix for groups changed the listings of groups.

## Changed assertions in `entity-picker.spec.ts`

The spec from `test/admin-portlet-specs` recorded defects of the flow, which the page doesn't have:

* A result of the search has a button beside its name. In the flow the name is a link. The page object
  accepts both.
* Where one group is asked for, a second choice replaces the first. The flow kept both. "Nothing
  Selected" is a text and not an entry of the list.
* "Next" without a choice shows "Choose one first." The flow showed the portal's error.

The other assertions are as they were, and those for the flows of the other portlets too.

## Open

* The members of a group and what a group contains are shown in full, as in the portlet. A group with
  thousands of direct members makes a long page.
* `modern-entity-selector.js` and the flow `entity-selector` stay for Permissions Administration and
  Portlet Administration.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Permissions | The breadcrumbs of the permission editor (`edit-permission/editPermission.jsp`) are action URLs in plain links. The portal takes an action only as a POST, so each of them answers 404. | **Open.** Found while checking the links from the Groups Manager page. The conversion of Permissions Administration replaces the editor. |

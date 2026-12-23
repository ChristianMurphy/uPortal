# Handoff: the parts that the large admin pages share

Branch `feat/admin-shared-pickers`, on `feat/admin-pages-foundation-r2`. Groups, Permissions, Portlet and
User Administration used the flows `entity-selector`, `person-lookup` and `edit-permission`. This branch
has them as server-rendered parts, and no page uses them yet. The guide `docs/developer/admin-pages/README.md`
explains them in the section "Parts that pages share".

| Flow | Part | Permission that it checks |
| --- | --- | --- |
| `entity-selector` | `EntitySelector`, `EntitySelection`, `entity-selector/selector.html` | `VIEW_GROUP`, `VIEW_USER` or `SUBSCRIBE` on each entity that it shows or adds |
| `person-lookup` | `PersonLookup`, `person-lookup/lookup.html` | `VIEW_USER` on each person, and `VIEW_USER_ATTRIBUTE` on each attribute, in `PersonLookupHelperImpl` |
| `edit-permission` | `PermissionEditorController`, `PermissionEditor`, `permission-editor/*.html` | `VIEW_PERMISSIONS` to open it, and `EDIT_PERMISSIONS` for each change |

The flows stay until the last portlet that uses them is a page.

## Choices for the owner to confirm

* **One Save button in the permission editor.** The flow stored each choice at once with a script. The
  page has to work without one. A form sends all choices. Only those that the user has changed are
  stored, and a change that someone else made in the meantime stays.
* **The people and groups with an assignment are always in the tree.** The flow left out the ones that
  the user had taken out of the selection, although they still had the permission.
* **No column filters in the person lookup.** The flow had filters over the results of a search, which are 25 at most. A
  narrower search does the same.

## Evidence

* `PickersTest` has 7 tests and `PermissionEditorControllerTest` 8. They cover a user without
  `VIEW_PERMISSIONS`, one without `EDIT_PERMISSIONS`, a group that the user may not view, a person whom
  the user may not view, and parameters that a form of the page can't send. `PermissionAssignmentTreeTest`
  has 4 tests.
* A demo page with the three parts ran on a local portal and isn't in a commit. A search found the
  student. A permission was granted to Faculty in the editor and taken back. axe with the WCAG 2.1 A and
  AA rules found nothing in the four views, and the checks of MOD-D52 found nothing at the six widths.
* The code of the REST calls `/api/updatePermission`, `/api/deletePermission` and
  `/api/permissionAssignmentMap` moved to `PermissionAssignmentTree`. Their tests pass.

Nobody has looked at the parts in Firefox, in Safari or with a screen reader.

## Proposed LOG row

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Permissions | The permission editor left out a person when another one with the same name was in the same group. | **Fixed** ("fix(permissions): show every person when some have the same name"). `AssignmentTest` fails without it. |
| MOD-I? | Permissions | "View Permissions" of a group in Groups Administration was always empty. The listing asked for a person with the key of the group. The permissions on a group or a person also left out every direct one, because they were looked up with the principal string and not with the key. | **Fixed** ("fix(permissions): list the permissions of groups"). `PermissionAssignmentsTest` fails without it. |

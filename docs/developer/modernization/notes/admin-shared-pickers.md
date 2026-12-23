# Handoff: the parts that the large admin pages share

Branch `feat/admin-shared-pickers`, on `feat/admin-pages-foundation-r2`. Groups, Permissions, Portlet and
User Administration used the flows `entity-selector`, `person-lookup` and `edit-permission`. This branch
has them as server-rendered parts, and no page uses them yet. The guide `docs/developer/admin-pages/README.md`
explains them in the section "Parts that pages share".

| Flow | Part | Permission that it checks |
| --- | --- | --- |
| The dialog in `entity-selector` | `CustomGroupController`, `custom-group/*.html` | `CREATE_GROUP` on the parent and `EDIT_GROUP` on all groups, at the first and the last step |
| `entity-selector` | `EntitySelector`, `EntitySelection`, `entity-selector/selector.html` | `VIEW_GROUP`, `VIEW_USER` or `SUBSCRIBE` on each entity that it shows or adds |
| `person-lookup` | `PersonLookup`, `person-lookup/lookup.html` | `VIEW_USER` on each person, and `VIEW_USER_ATTRIBUTE` on each attribute, in `PersonLookupHelperImpl` |
| `edit-permission` | `PermissionEditorController`, `PermissionEditor`, `permission-editor/*.html` | `VIEW_PERMISSIONS` to open it, and `EDIT_PERMISSIONS` for each change |

The flows stay until the last portlet that uses them is a page.

## Differences from the flows

Entity selector:

* It takes one entry where one is asked for. The flow took several.
* "Next" without a choice shows a message. The flow failed with an exception.
* "Remove" takes out an entry that was stored before as well. A name in the list of choices is not a
  button, so a click on it does nothing.
* An entry that was stored and that the user may not view is counted and not named. It stays in the
  selection, and a request to remove it gets 403.
* A person without an entry in the directory can't be chosen.

Custom groups:

* The steps are pages and not a dialog. "Next" leads from one to the other.
* The portal writes the description. The dialog had a field for it.
* `PagsService` makes the group first and stores its rules in a second step, which needs `EDIT_GROUP` on
  the new group. The part checks both rights before the first step. The parent has to be a group of people
  in the local store or in PAGS, because only those can get a group as a member.
* Save compares the groups with those in the review. When one was deleted, was renamed or can't be viewed any
  more, the review comes back and names what is left out.
* A group needs at least one other group to include or to exclude.
* The new group isn't chosen by itself, as before. The selector shows it among the members.

Person lookup and permission editor: see the choices below.

## Choices for the owner to confirm

* **One Save button in the permission editor.** The flow stored each choice at once with a script. The
  page has to work without one. A form sends all choices. Only those that the user has changed are
  stored, and a change that someone else made in the meantime stays.
* **The people and groups with an assignment are always in the tree.** The flow left out the ones that
  the user had taken out of the selection, although they still had the permission.
* **No column filters in the person lookup.** The flow had filters over the results of a search, which are 25 at most. A
  narrower search does the same.

## Evidence

* `PickersTest` has 10 tests, `CustomGroupControllerTest` 7 and `PermissionEditorControllerTest` 11. They
  cover a thousand changes in one form and a person who doesn't exist. Single missing permissions are
  tested at each step, and so are parameters that a form of the page can't send. `PermissionAssignmentTreeTest`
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
| MOD-I606 | Permissions | The permission editor left out a person when another one with the same name was in the same group. | **Fixed** ("fix(permissions): show every person when some have the same name"). `AssignmentTest` fails without it. |
| MOD-I607 | Permissions | "View Permissions" of a group in Groups Administration was always empty. The listing asked for a person with the key of the group. The permissions on a group or a person also left out every direct one, because they were looked up with the principal string and not with the key. | **Fixed** ("fix(permissions): list the permissions of groups"). `PermissionAssignmentsTest` fails without it. |
| MOD-I608 | Permissions | The list of the permissions on a target answered 500 when a deleted group still had one on it. | **Fixed** ("fix(permissions): skip the permissions of a deleted group"). `PermissionAssignmentsTest` fails without it. |
| MOD-I609 | Permissions | `EntityTargetProviderImpl.getTarget` returned the first match over a `HashSet` of target types, so the name in the permission lists depended on the start of the portal. For the category `local.25` it was "Demonstration" once and "Toggle Resources Aggregation" the next time. | **Fixed** ("fix(permissions): find the name of a target in a fixed order"). `EntityTargetProviderImplTest` fails without it. |
| MOD-I610 | Permissions | The lookup of a group also finds categories, and `EntityTargetProviderImpl` gave the target the type that it had asked for. | **Fixed** ("fix(permissions): give a category the type category"). The type comes from the members that the group can have. A person comes before a portlet, and a key with `PORTLET_ID.` is never a person. `EntityTargetProviderImplTest` fails without it. |

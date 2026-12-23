# Handoff: Permissions Administration as an admin page

Branch `feat/admin-permissions-r2` in uPortal and uPortal-start, on top of `feat/admin-groups-manager-r3`.
It replaces the branch `feat/admin-permissions`. It converts the flow `permissions-administration`.

| State of the flow | URL under `/admin/permissionsmanager` |
| --- | --- |
| `listOwners` | `/` |
| `listActivities` | `/owner?owner=` |
| `showActivity` | `/activity?owner=&activity=` |
| `selectTarget` | `/activity/target?owner=&activity=` |
| `edit-permission` (subflow) | `/permission`, the shared editor |
| `deletePermission` | `/activity/delete?owner=&activity=&principal=&target=` |
| `permissionLookupResult` | `/lookup?who=&what=`, and `/lookup/answer?principal=&permission=` |

## Choices for the owner to confirm

* **The list of assignments needs `VIEW_PERMISSIONS`.** A site may have to grant it.
* **The answer lists only the permission that was asked for.** Its heading in the portlet said the same,
  and the list had every permission. A link leads to the full list.
* **Someone who has `ALL_PERMISSIONS` may do everything.** The answer says so, and names the people or groups
  that the permission was granted to. It follows the groups as the permission policy does.
* **Removing `ALL_PERMISSIONS` has a warning.** A second one appears when the administrator who removes it
  would lose it too. The page doesn't forbid it. The permission editor asks in the same way before it saves
  such a change, on every page that has the editor. It also asks when a deny takes away what someone inherits,
  and asks again when more would be lost than the user has confirmed.
* **Delete removes only what was confirmed.** When the assignment has changed or is gone, the page shows the
  current list with a message.
* **An assignment whose person, group or target was deleted** shows the stored key, and can be deleted.

## Evidence

* `permissions-manager.spec.ts` and `permissions-lookup.spec.ts` passed on the portlet with its page object
  and pass on the page. The locators changed, and so did the part that recorded two defects of the
  lookup.
* `PermissionsAdministrationTest` has 16 tests. They cover each step for a student and a guest, a user
  without `VIEW_PERMISSIONS`, one without `EDIT_PERMISSIONS`, deleted principals and targets, a
  person with the name of a group, and 120 assignments on three pages.
* A browser granted a permission on one group, on one category, on all groups and on all
  categories. Each time the user could do what was granted, and no more.
* axe with the WCAG 2.1 A and AA rules finds nothing in 8 views, and the checks of MOD-D52 find nothing at
  six widths.

Nobody has looked at the page in Firefox, in Safari or with a screen reader.

## Depends on

`feat/admin-shared-pickers` has the fixes "find the name of a target in a fixed order" and "give a category
the type category". The first one was in `feat/admin-permissions` before.

## Open

* The flow `edit-permission` stays for User Administration. After that page is there, the flow and
  `PermissionDefinitionForm` with its validator can go.
* The list of assignments looks up the name of each principal and target, as the REST call does. For a
  permission with thousands of assignments that takes long.
* Someone can also lose `ALL_PERMISSIONS` by leaving a group, or when the group is deleted. The pages don't ask
  about that.
* When two people change the same assignment, it ends up as the last one saved it.
* The lookup shows every assignment of a person or group on one page and looks up the name of each target.
  With 2,000 of them, the first request after a start took 15 seconds on a local portal, and later ones took
  about 1. The page could split its list, as the list of assignments does.

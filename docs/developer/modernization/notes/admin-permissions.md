# Handoff: Permissions Administration as an admin page

Branch `feat/admin-permissions` in uPortal and uPortal-start, on top of `feat/admin-groups-manager-r2`. In
uPortal-start it also has the branch `test/admin-portlet-specs`, whose specs and page objects it changes.
It converts the flow `permissions-administration`.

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

* **`VIEW_PERMISSIONS` for the lists.** Seeing the portlet was enough for the list of assignments. The
  page asks for the permission as the other calls of the REST API do. By default the same people have
  both.
* **The answer lists only the permission that was asked for.** Its heading in the portlet said the same,
  and the list had every permission. A link leads to the full list.
* **An assignment whose person, group or target was deleted** shows the stored key, and can be deleted.

## Evidence

* `permissions-manager.spec.ts` and `permissions-lookup.spec.ts` passed on the portlet with its page object
  and pass on the page. The locators changed, and so did the part that recorded two defects of the
  lookup.
* `PermissionsAdministrationTest` has 9 tests. They cover each step for a student and a guest, a user
  without `VIEW_PERMISSIONS`, one without `EDIT_PERMISSIONS`, deleted principals and targets, and 120
  assignments on three pages.
* axe with the WCAG 2.1 A and AA rules finds nothing in 8 views, and the checks of MOD-D52 find nothing at
  six widths.

Nobody has looked at the page in Firefox, in Safari or with a screen reader.

## Open

* The flow `edit-permission` stays for User Administration. After that page is there, the flow and
  `PermissionDefinitionForm` with its validator can go.
* The list of assignments looks up the name of each principal and target, as the REST call does. For a
  permission with thousands of assignments that takes long.

## Proposed LOG row

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Permissions | The name of a target depended on the start of the portal, because `EntityTargetProviderImpl` tried the types in the order of a `HashSet`. The lookup of a person answers for every key, so "Faculty" showed as `local.35`. This is the row that the Groups Manager note proposes. | **Fixed** ("fix(permissions): find the name of a target in a fixed order"). `EntityTargetProviderImplTest` checks the order. |

# Handoff: User Administration as an admin page

Branch `feat/admin-user-administration-r2` in uPortal, on `feat/admin-shared-pickers`, and in
uPortal-start, on `feat/admin-pages-foundation-r2`. It converts the flow `user-manager` with its
subflow `edit-account`. The self-service account portlets are unchanged.

## From the flow to the page

| State of the flow | URL under `/admin/user-administration` | Permission |
| --- | --- | --- |
| `selectUserAction` | `/` | the one for the portlet |
| `personLookup` | `/find` | `VIEW_USER` on each result, `VIEW_USER_ATTRIBUTE` on each attribute |
| `viewUserDetails` | `/user?username=` | `VIEW_USER` on the user |
| `createLocalAccount` | `/new` | `EDIT_USER` on the new user name |
| `editLocalAccount` | `/user/edit?username=` | `EDIT_USER` on the user or `SELF`, and `EDIT_USER_ATTRIBUTE` on each attribute |
| `confirmRemove` | `/user/delete?username=` | `DELETE_USER` on the user |
| `resetLayout` | `/user/layout?username=` | `EDIT_USER` on the user or `SELF` |
| `swapIdentity`, `swapDynamic` | POST `/user/impersonate?username=` | `IMPERSONATE` on the user |
| `viewPermissions` | `/user/permissions?username=` | `VIEW_PERMISSIONS` |
| `edit-permission` | `/permission`, the shared editor | `VIEW_PERMISSIONS`, and `EDIT_PERMISSIONS` to save |

All permissions but the last two have the owner `UP_USERS`, which doesn't have a `CREATE_USER`
activity. A step for a user answers 404 for somebody whom the administrator may not view, and 403
without the step's own permission. This holds for a GET and for a POST.

A user of an LDAP server or CAS without a local account can be viewed and impersonated, and their
layout can be reset. Edit and Delete answer 403 for them.

## Choices for the owner to confirm

* **The section "Custom Attributes" is gone.** On the portlet, `customthing` was changed from `one` to
  `two` in that section and saved. `/api/entity/user/<name>` still had `one`. `updateAccount` stores
  only the attributes in `accountEditAttributes`.
* **The question before a deletion says what stays.** The local account goes, with its password and
  attributes. The user's permissions, memberships in groups of the portal, and layout stay, because the
  same person can still be in a directory. The page shows the number of permissions and memberships,
  and links to the permissions of the user and to Groups Administration when the administrator may open
  them. It also says that an open session goes on until it ends, and when a new account can't have the
  name. It counts
  the permissions given to the user directly, and the groups that the portal stores.
* **Administrators can't delete their own account.** Another administrator can do it.
* **A new user name has to be new to the portal.** `UserAccountHelper.getNewUsernameProblem` refuses a
  space at an end, more than 100 characters, the names of guests, and another account's name in other
  upper and lower case. It also refuses everybody in the portal's user table or the person directory. A
  user who has signed in is in that table, also after their local account was deleted. A name that still
  has permissions or group memberships counts as taken. Invisible characters and `system` are refused.
* **Groups that the administrator may not view are counted and not named**, as on the groups page.
* **The form doesn't ask for the current password**, as before.

## Shared code for the self-service pages

`UserAccountHelper` has what both need: `getForm`, `updateAccount`, `canEditUser`,
`getEditableUserAttributes` and `INTERNAL_ATTRIBUTES`. `AccountField` with the inputs in
`user-manager/account.html` fits a page for the own account too. It is package-private in parts and
would have to move to a package that pages share. `createAccount` needs `EDIT_USER` on the new name, so
a page where people register themselves needs a rule of its own.

`PersonFormValidator.validateEditLocalAccount` isn't used any more. It is still here, because
`fix/admin-portlet-regressions` changes it. It can go once that branch is merged. The
rule and the message for a blank user name come from there.

## Attribute sources that answer for every name

A site can have an attribute source that returns a person for any name. The person directory then knows
every new name. `getNewUsernameProblem` asks the directory for a random name as well. When that one has
an answer too, only the local accounts and the portal's user table count. The page then refuses the
names of people who have signed in. `UserAccountHelperTest` covers this case with a directory that
always answers.

## The edit-permission flow

Once Permissions, Groups and User Administration are pages in one branch, nothing uses the flow
`edit-permission`. These files can go then: `WEB-INF/flows/edit-permission/` and
`PermissionDefinitionForm`. On this branch `permissions-administration.xml` and `edit-group.xml` still
use the flow.

## Spec changes

The old specs passed on the portlet, and then on the page.

* Page objects only: the lookup links the display name with the user name beside it. Cancel is a link,
  and the profile is in a list. The message about a reset layout is above the user, where the flow had
  a page with a Continue button.
* `user-details.spec.ts`, "lists the user's permissions": the assertion `aria-selected` moved into the
  page object, which checks it where there are tabs. The page has both tables below each other.
  "Inherited" can be in parentheses.
* `uportal-auth.spec.ts`: the deep link of its tests is the permalink of this portlet, and now ends at
  `/admin/user-administration`.

No other assertion changed.

## Evidence

Local portal on JDK 11 and HSQLDB, Chromium 1243, about 9 GB of memory available. uPortal was built
from this branch.

* The 8 tests of `user-administration.spec.ts` and `user-details.spec.ts` passed on the portlet, built
  from uPortal `848df4c`, before and after the changes to the page objects. They pass on the page.
* `user-administration-page.spec.ts` adds 10 tests for the page. On the reviewed version 18 of 18 passed
  with the old specs. The specs of Attribute Swapper, the admin pages and signing in passed on the
  version before the review.
* The specs of the self-service account portlets, Forgot Password and Reset My Layout: 47 of 47
  passed on the version before the review.
* Module tests: `usermanager` in `uPortal-admin-pages` has 31 tests. A student and a guest
  are refused at every step, and so is an administrator who lacks the step's own permission or the
  CSRF token. Changed ids and attributes don't get through. `UserAccountHelperTest` covers
  `createAccount` with the rules for a new name, and who can delete an account.
* The tests of `uPortal-webapp`, `uPortal-portlets`, the API modules, `uPortal-core` and
  `uPortal-security-core` pass, and so do SpotBugs and Spotless.
* axe with the WCAG 2.1 A and AA rules finds nothing in the seven views of the page in `tests/a11y`. A
  script also checked the form of a new user, empty and with errors, at 1280 and 360 pixels.
* The layout checks pass at the six widths for six views.
* The passwords that the specs entered in the page's forms aren't in the logs of the portal. Tomcat's
  access log has one from the address that the specs use to sign in.
* The replay of 2387 requests, on the version before the review, found two
  differences. Both are steps of the old flow that now redirect to the page, and they are in the
  registry. With a wrong address in the registry, it reported both.

## Open

* A new account can't be opened for up to 15 minutes, and changed attributes show up as late. The
  cached lookups of MOD-I57 cause this. The page says so in its messages.
* `createAccount` checks and creates one name at a time on each server. When servers of a cluster get
  the same name at the same moment, the database's key refuses all but the first. The key tells upper from
  lower case, so names that differ in case only can both get an account then.
* Of the group memberships of a new name, only those in the portal's local groups count. A group from
  Grouper or LDAP that lists the name isn't noticed.
* `existsIgnoringCase` compares lowercase forms, in Java and in the database. It doesn't match `İ` with
  `i`, or `ß` with `SS`. For other letters outside ASCII the result depends on the database's collation.
* A source that answers for every name is found with a random name of 36 characters. A source
  that answers for short names only passes that check, and the page then refuses every short new name.
* The list of permissions of an ordinary user has about 130 rows, on one page, as on the groups page.
* Nobody has looked at the page in Firefox, in Safari or with a screen reader. LDAP and CAS users were
  covered in unit tests only.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | User Administration | The section "Custom Attributes" of the form never stored a change. | **Fixed** by leaving it out. The page offers the attributes in `accountEditAttributes`. |
| MOD-I? | User Administration | After "Create a User" the flow failed until the cached lookup expired (MOD-I57). | **Fixed** for the page, which goes back to its start with a message. The cached lookup itself is open. |
| MOD-I? | Admin pages | The person lookup had a link without text for an account without a first and a last name. | **Fixed** in the first commit of this branch. `PickersTest` fails without it. |
| MOD-I195 | Security | "Create a User" with a taken name. | **Closed** for the page: `AccountControllerTest.refusesATakenUserName` and the old spec. |

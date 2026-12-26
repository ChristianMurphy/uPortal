# The REST API deletes users

Branch `fix/delete-user-api` in both repositories, from `feat/uportal-6` (uPortal `6a0b416977`, uPortal-start
`a570f5e5b`).

`DELETE /api/entity/user/{name}` answered 204 without removing the user (MOD-I650), because
`UserImporterExporter.deleteData` only returned null.

## The change

It calls `IUserIdentityStore.removePortalUID`, which `deleteUser` of the portal shell uses too. The "delete
user" page of the administrators is no model for this. It deletes the local account only, and says that the
layout, the permissions and the memberships stay. `UPGRADING-6.0.md` has the list of what goes and the table
of answers.

Choices:

* **404 for what doesn't exist.** `IPortalDataHandlerService.deleteData` returns whether there was
  something to delete, so an unknown portlet, portlet type or stylesheet gets 404 too. The portal has one configuration
  of the event aggregation. Its delete ignores the id and answers 204. A permission owner can't be deleted
  (400).
* **The caller can't delete their own user** (403), as in User Administration. While they act as someone else,
  this is so for both users.
* **Guests, `system` and the owner of a fragment stay** (400, with the reason as text). The portal can't start
  a guest session, read the system's profiles or build the fragment without them.
* **A name in another case can be the same user.** It depends on the database. The checks compare the ids that it finds for the
  names. The deletes and the caches use the stored name.
* **The permission stays the same**: `DELETE_ENTITY` of `UP_SYSTEM` on the target `user`. There is no rule for the
  last administrator.
* **A local account without a portal user can be deleted.** Its owner never signed in.
  `removePortalUID` threw an exception for it.
* **An open session ends at its next request.** Without this, each page of the session answered 500
  ("Unable to find default user for USER_ID"). The session didn't write to the database.
  `RemovedUserSessionFilter` looks up the user id of the session in a cache of removed users, so it
  doesn't ask the database. The cache copies its entries to the other servers that run then. An entry
  expires after a day. A person who comes back gets a new id.
* **The session of someone who acts as another user ends too.** It has only the name of the original user. The
  filter compares the start of the session with the time of the removal, because a new user can have the name.
* **A tenant's contact and the owners of its fragments stay when the tenant is removed.** The entry for the
  contact is gone from the default configuration. The portal has no code that deletes a fragment, so the
  report lists the fragment and its owner under what it couldn't delete. The refused delete rolls back, which
  detaches the tenant. `JpaTenantDao.removeTenant` attaches it again, so the tenant itself is removed.
* **The Delete page of the Import/Export portlet** asks before it deletes and shows the answer. Its form was
  outside of the portlet, because two end tags were wrong, and couldn't be clicked.

`removePortalUID` changes the database with SQL, so a running portal kept the old groups for up to 300 seconds.
It now sends a `UserRemovedEvent` after the commit. The caches of groups and the caches with the user's name
as tag drop their entries then.

## Evidence

On HSQLDB and JDK 21, with Chromium 1243:

* `tests/api/delete-user.spec.ts` (uPortal-start) has 3 tests. On `feat/uportal-6`, 2 of them fail: the group
  still has its member, and an unknown name gets 204. All pass with the change.
* `tenant-manager-changes.red.spec.ts`, `user-administration.spec.ts`, `import-export.spec.ts` and the specs of
  the API for CSRF, entities and session timeouts pass (27 tests).
* `RemovalOfAUserTest`, `RootContextImportExportTest`, `ImportExportControllerTest`,
  `RemovedUserSessionFilterTest` and `GroupsCacheAuthenticationListenerTest` have new tests.
* `dataDelete -Dtype=user` ran beside a portal where the user was signed in. The next page of that session was
  the guest's.
* The HTTP replay against 5.17 passes (uPortal-start run 51901260374), and so do the `CI` runs of both
  repositories (51901237139 and 51901241048).
* `ClusterCacheInvalidationTest` checks each region of `cache-regions.properties` on two linked caches, also
  the new one.

## What is left

* `dataDelete` and `deleteUser` tell a running portal of the removal only while the cache cluster is on, as it
  is by default.
* `cluster=local` keeps the attributes of a person in each server's own cache. Another server can show the
  attributes of a removed user for up to 15 minutes, as in a search for people.
* The removal of a tenant leaves its fragments, groups and the owners of the fragments.
* A server that started after a removal can take over the session of the removed user from a file or from
  another server. It doesn't know of the removal, so the pages of that session answer 500 until it ends.
* No test removes a user on one server and sends the session's next request to another one. The run of
  `dataDelete` above took the same way.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I650 | API | (the existing row) | **Fixed** (`fix/delete-user-api`): the call removes the user and ends the open sessions. An unknown name gets 404. The delete of a permission owner gets 400. |
| MOD-I? | Tenants | The removal of a tenant has an entry for the contact. | **Fixed** (`fix/delete-user-api`): the entry for the contact is gone. |
| MOD-I? | Import/Export | The Delete page doesn't ask before it deletes, doesn't show the answer, and its form can't be clicked. | **Fixed** (`fix/delete-user-api`). |
| MOD-I? | Users | `removePortalUID` failed for a local account whose owner never signed in. | **Fixed** (`fix/delete-user-api`). |

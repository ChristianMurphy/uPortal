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

* **404 for every type of data.** `IPortalDataHandlerService.deleteData` returns whether there was
  something to delete, so an unknown portlet or stylesheet gets 404 too.
* **The caller can't delete their own user** (403), as in User Administration.
* **Guests and `system` stay** (400). The portal can't start a guest session or read the system's profiles
  without them.
* **The permission stays the same**: `DELETE` of `UP_SYSTEM` on the target `user`.
* **A local account without a portal user can be deleted.** Its owner never signed in.
  `removePortalUID` threw an exception for it.
* **An open session ends at its next request.** Without this, each page of the session answered 500
  ("Unable to find default user for USER_ID"). The session didn't write to the database.
  `RemovedUserSessionFilter` looks up the user id of the session in a cache of removed ids, so it
  doesn't ask the database. The cache copies its entries to the other servers. An entry
  expires after a day. A person
  who comes back gets a new id.
* **The tenant's contact stays when a tenant is removed.** The default configuration listed that user for
  deletion, which had no effect. The person can have rights in other tenants or in the whole portal. The
  owner of the tenant's fragment, `{fname}-lo`, is deleted.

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

## What 5.17 would need

`UserImporterExporter.deleteData` is the same on 5.17. The small fix is to call `removePortalUID` there and to
answer 404 for null. It also needs these changes:

* The entry for `adminContactUsername` in `entitiesToRemoveOnDelete` of `servicesContext.xml` has to go.
  With it, removing a tenant deletes a person.
* `removePortalUID` of 5.17 reads `GROUP_ID` as a number, and fails for a group whose id is a text. It
  deletes only the user's own permissions, and leaves ratings, portlet lists and the choice of profile.
* The caches of groups expire after 5 minutes, and an open session answers 500 until it ends.

## What is left

* `DELETE /api/entity/permission-owner/{name}` still throws `UnsupportedOperationException` (part of
  MOD-I650).
* `dataDelete` and `deleteUser` tell a running portal of the removal only while the cache cluster is on, as it
  is by default.
* `cluster=local` keeps the attributes of a person in each server's own cache. Another server can show the
  attributes of a removed user for up to 15 minutes, as in a search for people.
* The removal of a tenant leaves the owner of its second fragment, `{fname}-respondr-lo`, because the
  configuration never listed that user.
* No test removes a user on one server and sends the session's next request to another one. The run of
  `dataDelete` above took the same way.

## Proposed LOG rows

| ID | Area | Finding | Resolution |
| --- | --- | --- | --- |
| MOD-I650 | API | (the existing row) | **Fixed** (`fix/delete-user-api`): the call removes the user and ends the open sessions. An unknown name gets 404, for every type. The delete of a permission owner still fails. |
| MOD-I? | Tenants | The default configuration deletes the user in `adminContactUsername` with the tenant. It had no effect until MOD-I650 was fixed. | **Fixed** (`fix/delete-user-api`): the entry is gone. A site with its own `servicesContext.xml` has to remove it. |
| MOD-I? | Users | `removePortalUID` failed for a local account whose owner never signed in. | **Fixed** (`fix/delete-user-api`). |

# Handoff: Tenant Manager as an admin page

Branch `feat/admin-pages-tenant-manager-r3` in uPortal and uPortal-start, on top of
`feat/admin-pages-fragments-r2`.

## Differences from the portlet

* The tenant's fname is in the URL. The portlet had the tenant in the session, so two tabs
  could mix up two tenants.
* Update, remove and the actions of the listeners ask on a page of their own and work without
  JavaScript. The question before an update says that it imports the contact's account and the groups
  again. The entered values are in the form of the question, and the portal checks them again.
* A new tenant can't have the name or the fname of another one. The template import runs before the
  tenant is stored, so it would change the data of the other tenant. Names that differ only in case
  or in the spaces around them count as the same, and so do names that the database finds equal.
* The report shows the messages of each step as text, with the entries of their lists. The hint to
  wait for the groups appears after a new tenant and after an update. The portlet showed it after
  every change.
* When a step aborts a removal, the report says so. The service throws an exception then.

The template data is as before. So are the faults that the spec notes describe: no tenant can be
added with the quickstart data alone, and removing one leaves its fragments and groups behind.

## Changes in the tenants module

* `TenantService.updateTenant` works on a copy. The portlet kept a detached tenant in the session. A
  page gets the one of the persistence context, and the transactions of the template import stored its
  new attributes even when the import aborted. `TenantServiceDatabaseTest` has a step that aborts an
  add, an update and a removal, on HSQLDB.
* `TemplateDataTenantOperationsListener` makes a `SAXReader` for each import. The shared one failed
  when two imports ran together, and both aborted. This fault is older than 6.0, and the
  commit has nothing else in it.

## Evidence

Local portal on JDK 11 and HSQLDB, Chromium 1243.

* `tenant-manager.spec.ts` and `tenant-manager-changes.red.spec.ts` passed on the portlet, and pass on the
  page with the new tests (5 of 5). The red spec ran on a portal of its own.
* axe finds nothing in any of the views, also with the best-practice rules, and the layout checks
  pass at the six widths. A local script made a tenant for the views that need one. The specs in
  the repository check the list and the empty form.
* The replay found nothing new.
* After the question before an update came back, the specs, axe and the widths passed again, on JDK 21.
  An organization of 1500 characters makes the template import abort. The report says so, and the
  tenant keeps the old one. The replay wasn't run again.

The mail to a tenant's contact wasn't tried, because there is no mail server here. The report of the
failed mail was.

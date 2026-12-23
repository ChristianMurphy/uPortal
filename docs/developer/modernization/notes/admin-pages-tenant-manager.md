# Handoff: Tenant Manager as an admin page

Local branch `feat/admin-pages-tenant-manager` in uPortal and uPortal-start, on top of
`feat/admin-pages-fragments`.

## Differences from the portlet

* The tenant's fname is in the URL. The portlet had the tenant in the session, so two tabs
  could mix up two tenants.
* Remove and the actions of the listeners ask on a page of their own and work without JavaScript. An
  update no longer has a question.
* A new tenant can't have the name or the fname of another one. The template import runs before the
  tenant is stored, so it would change the data of the other tenant.
* The report shows the messages of each step as text, with the entries of their lists. The hint to
  wait for the groups appears after a new tenant only. The portlet showed it after every change.

`TenantService` and the template data are as before. So are the faults that the spec notes describe: no
tenant can be added with the quickstart data alone, and removing one leaves its fragments and
groups behind.

## Evidence

Local portal on JDK 11 and HSQLDB, Chromium 1243.

* `tenant-manager.spec.ts` and `tenant-manager-changes.red.spec.ts` passed on the portlet, and pass on the
  page with the new tests (5 of 5). The red spec ran on a portal of its own.
* axe finds nothing in any of the eight views, also with the best-practice rules, and the layout checks
  pass at the six widths. A local script made a tenant for the views that need one. The specs in
  the repository check the list and the empty form.
* The replay found nothing new.

The mail to a tenant's contact wasn't tried, because there is no mail server here. The report of the
failed mail was.

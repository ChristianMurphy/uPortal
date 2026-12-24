# FindSecBugs rules on jakarta

Branch `build/findsecbugs-jakarta`, from `build/jakarta-switch` at `d51aad6`. It isn't part of the switch
and has to be merged before 6.0 is released.

## Cause

FindSecBugs 1.14.0 is the newest release. Its text files list the sinks and sources of the
Servlet API, of JPA, of mail and of EL under their `javax` names only. After the switch, the rules that use them found less or nothing.

## Change

`config/spotbugs/jakarta` has the same entries under the `jakarta` names. The build passes them to
FindSecBugs through its `customconfigfile` properties, one for each detector and one for the sources.

## Seeded faults

One class with nine methods in `uPortal-web`, not committed. `spotbugsMain` reported:

| Seeded fault | `javax` | `jakarta` without the files | `jakarta` with them |
| --- | --- | --- | --- |
| parameter as the path of a `RequestDispatcher` | high | not found | high |
| parameter in `addHeader` (`HTTP_RESPONSE_SPLITTING`) | medium | not found | medium |
| parameter as the name of a session attribute | medium | not found | medium |
| parameter as the value of a session attribute | not found | not found | not found |
| parameter in `sendError` (`XSS_SERVLET`) | high | not found | high |
| parameter in `ServletOutputStream.print` | high | not found | high |
| parameter in `PrintWriter.write` | high | medium | high |
| parameter as a file name (`PATH_TRAVERSAL_IN`) | high | medium | high |
| header as a URL (SSRF) | high | medium | high |

With the files, the report on `jakarta` has the same 12 findings as the one on `javax` at `5b6b741ad4`. The
value of a session attribute isn't in either report. FindSecBugs finds it, but always with low confidence, and the
build reports medium and high only.

SpotBugs has rules of its own for a parameter in a header and in an error page (`HRS`, `XSS`). They
know the Jakarta names and found those two faults in all three runs.

The review of this branch found that JPA and mail were missing. A second class, in `uPortal-portlets`, has seven
methods. Each passes a request parameter on:

| Seeded fault | `javax` | `jakarta` without the files | `jakarta` with them |
| --- | --- | --- | --- |
| `createQuery`, with and without a class, and `createNativeQuery` (`SQL_INJECTION_JPA`) | medium | not found | medium |
| `setSubject` and `addHeader` of a `Message`, `setSubject` of a `MimeMessage` (`SMTP_HEADER_INJECTION`) | high | not found | high |
| `createValueExpression` (`EL_INJECTION`) | high | not found | high |

The baselines have four entries for `SQL_INJECTION_JPA`, three in `uPortal-events` and one in `uPortal-web`. They
didn't match any finding without `sql-jpa.txt`, and match again with it. `spotbugsMain` can't show that, because an unused
entry doesn't fail it.

More of its files have a `javax` name without a `jakarta` one. uPortal doesn't need them: the JAX-RS
annotations, `DatatypeConverter.printHexBinary` as a safe encoder, compiled JSPs, Wicket and Dropwizard.
Of the detectors that have the names in their code, only the one for Struts forms lacks the
`jakarta` ones.

## All modules

`spotbugsMain` passes on every module with the baselines as they are. `AdminPageView` needs its suppression
of `REQUESTDISPATCHER_FILE_DISCLOSURE` again, which the switch had dropped as unnecessary.

`XSS_JSP_PRINT` doesn't need a file. It looks at compiled JSPs only, and the build doesn't compile uPortal's
JSPs. It didn't find anything on `javax` either.

## Check for a newer FindSecBugs

Remove the directory and its block in `build.gradle`, seed the faults of the table, and run
`:uPortal-web:spotbugsMain`. If all of them are found, the files can go.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I? | FindSecBugs 1.14.0 lists the sinks and sources of Servlet, JPA, mail and EL under their `javax` names only. `config/spotbugs/jakarta` has them under the `jakarta` names, and 15 of 16 seeded faults are found again, as on `javax`. Closes the open row of `notes/jakarta-switch.md`. |

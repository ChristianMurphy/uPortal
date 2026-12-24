# FindSecBugs rules for the Jakarta names

FindSecBugs 1.14.0 lists some sinks and sources of the Servlet API by class name, under
`javax.servlet` only. The files here are the entries of its own files with `jakarta.servlet` in
place of `javax.servlet`. Methods that Servlet 6 removed are left out. The root `build.gradle` gives
the files to every SpotBugs task.

| File | Used for |
| --- | --- |
| `java-ee.txt` | what a request returns, for every rule that follows data from a request |
| `requestdispatcher-file-disclosure.txt` | `REQUESTDISPATCHER_FILE_DISCLOSURE` |
| `response-splitting.txt` | `HTTP_RESPONSE_SPLITTING` |
| `trust-boundary-violation-*.txt` | `TRUST_BOUNDARY_VIOLATION` |
| `xss-servlet.txt` | `XSS_SERVLET`, for `sendError` and `ServletOutputStream` |

`XSS_JSP_PRINT` needs no file here. It only looks at compiled JSPs, and uPortal's build doesn't
compile its JSPs.

Delete this directory and its block in `build.gradle` when a FindSecBugs release knows the Jakarta
names. `docs/developer/modernization/notes/findsecbugs-jakarta.md` says how to check that.

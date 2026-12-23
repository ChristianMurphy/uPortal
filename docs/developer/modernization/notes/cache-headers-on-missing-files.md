# Cache headers on missing files (MOD-I564)

## Cause

`PathBasedCacheExpirationFilter` set `Expires` and `Cache-Control` before the rest of the chain
ran, so the 404 for a missing aggregated file said `public, max-age=31536000`. A header can't be
removed from a servlet response once it is set.

## The change

The filter now sets the two headers when Tomcat is about to send the response, and only for a
status below 400. A response that isn't sent yet when the chain returns (a short file, a `HEAD`, a
304) gets them then. The filter extends Spring Security's `OnCommittedResponseWrapper`, which the
portal already has and which knows every way a response can be sent. That class reports a
`sendError` before it passes on the status, so a second small wrapper reads the status first.

An error now gets the headers that Spring Security gives every response without its own:
`no-cache, no-store, max-age=0, must-revalidate`, `Expires: 0` and `Pragma: no-cache`. uPortal
5.17 sent these for `up-favorite.js`, a missing script of the skin, so three entries leave
`tests/replay/intended-differences.json` in uPortal-start.

A `Cache-Control` or `Expires` that the resource set itself now stays. Before, the resource
replaced the filter's value, so the answer is the same.

## Evidence

`PathBasedCacheExpirationFilterStatusTest` runs the filter in an embedded Tomcat behind Spring
Security's header filter. It covers 200 (short, long, empty, `HEAD`, gzip), 206, 304, 404, 412,
416, 503 after a partial write, 500 from an exception, an error page, a forward to an error, and
asynchronous answers. With the old filter, 4 of its
9 tests fail: the 404, the other errors, the error pages and the asynchronous 404 all get
`public, max-age=31536000`.

The webapp's tests had the Servlet 3.1 API in front of the 4.0 one in Tomcat, and a forward failed
with a `NoSuchMethodError`. Tomcat's now comes first, as it does when the portal runs.

## Left

* No filter in `web.xml` supports asynchronous requests, so a file can't be sent that way today.
  If one starts to, Spring Security writes its `no-store` headers before the answer is sent, and
  the file isn't cached. That is safe, but slower.

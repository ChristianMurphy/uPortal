<!-- markdownlint-disable -->

# Tests that send the portal's mail to a mail server

uPortal sends two mails, both with a link to set a password: the one for a forgotten password, and the
one to the contact of a new tenant. Until now no test sent one. The unit tests replace the mail sender,
and uPortal-start's `reset-password.spec.ts` builds the link itself.

## What tests them now

* `PasswordLinkMailTest` (`uPortal-webapp`) starts GreenMail in the JVM. The mail sender comes from
  `userContext.xml` with the settings `org.apereo.portal.email.host` and `.port`. The templates, the
  messages and the URL classes are the portal's own, and the accounts and the layout are stand-ins. The
  test reads the mail from the server, checks its addresses, subject and text, and opens the link with
  `UrlSyntaxProviderImpl`: it leads to the login portlet and sets a password for the account.
* `tests/mail/mail.spec.ts` (uPortal-start) does the same in a browser with the running portal, up to
  the sign-in with the new password. The `Playwright: hsqldb` job runs it on every push of
  `Integration`, after the main suite, because a new tenant leaves fragments and groups behind.
  GreenMail starts only then. The main suite still tests what a user sees when the mail can't be sent.

## The faults that they found

The link in the mail to a new tenant's contact didn't work. Now it does.

Tenant Manager also said that this mail was sent when it wasn't, such as with the mail server down. The
class that sends it logged the error and went on. It now throws the error, and the report shows it. The
log has the fname of the tenant, without the address of the contact. The report still says to wait five
minutes, because the tenant's groups were imported.

## The mail server

The owner asked for a license that the ASF allows with Apache 2.0, then for active maintenance, then for
tests of its own, and last for technology close to uPortal's. The table is from 2026-12-25.

| Tool | License | Last release | Fit |
| --- | --- | --- | --- |
| GreenMail | Apache 2.0 | 2.1.18, 2026-12-13 | Java 8 bytecode, runs in a test's JVM and from one jar with an HTTP API. Built with Angus Mail 2.0.5, the version that uPortal has |
| Apache James | Apache 2.0 | 3.9.1, October 2026 | A whole mail server, with much more to set up than two mails need |
| Mailpit | MIT | 1.35.1, 2026-12-13 | A Go program with a good API. It can't run in the JVM, so uPortal would need a second tool |

GreenMail does both jobs. uPortal takes `com.icegreen:greenmail` for tests only, without its
`org.eclipse.angus:jakarta.mail`, which has the same classes as `angus-mail` and `jakarta.mail-api`.
uPortal-start takes `com.icegreen:greenmail-standalone`, which `tests/mail/start.sh` downloads and
checks against a SHA-256. The jar runs without a container and starts in about a second. GreenMail is under
Apache 2.0, and the jar also has libraries under EPL 2.0 in it (Jersey, HK2 and Angus Mail), which the
owner accepts because the jar is only downloaded for tests and never published.

## Evidence

All of it from local runs, with the portal on HSQLDB and JDK 21, and Chromium 1243 with 15 GB of memory.
CI hasn't run the new steps yet.

* Without the fix, the tenant test failed in both repositories, and the other tests passed. With the
  fix all pass.
* These faults, made on purpose, failed the tests in the table. Up to three were made at once.

| Fault | Fails in uPortal | Fails in uPortal-start |
| --- | --- | --- |
| The link has another name for the token | both link tests | not run |
| The subject is always English | the test in French | not run |
| An unknown user name gets a mail | the test of the unknown name | the test of the unknown address |
| A new password keeps the token | not covered | "the link works once" |
| The account is saved after the mail is sent | the test of the order | not run |
| Forgot Password passes the error of a failed send on | the test that it hides the error | not run |
| The log has the address of the contact | both tests of a failed mail | not run |
| A link that can't be made counts as sent | the test without a link | not run |

* The mail step took 47 seconds here, with about 15 of them in the tests.

## Proposed LOG rows

* MOD-I838: the link in the mail to a new tenant's contact didn't work.
* MOD-I839: the report of Tenant Manager said that this mail was sent when it wasn't.
* MOD-I840: no test sent the portal's mail to a mail server.

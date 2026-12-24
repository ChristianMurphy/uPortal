# Audit evidence for universities

Branch `docs/audit-evidence`, from `staging/landing-38` (`d6b6caa`). Documentation only. The pages are in
`docs/audit`. The proposals and plans for the maintainers are next to this note.

## State

| Part | State |
| --- | --- |
| Start page, topics, personal data, secure setup | Written |
| [SBOM](audit-sbom-proposal.md) and [security policy](audit-security-policy-proposal.md) | Proposals, for the maintainers to decide |
| [Plan for a VPAT 2.5 report](audit-vpat-plan.md) | Written |
| HECVAT question numbers | Missing. The EDUCAUSE site refuses automated reading |
| SOC 2 criteria numbers | Missing. The AICPA text needs an account |
| GDPR | Article titles come from search results of EUR-Lex, which refuses automated reading |
| Entries marked "To be completed" or "To be checked" | Protection of local sign-in against guessing, and the purge on PostgreSQL |

## Checks

* The portal was built from this branch point and uPortal-start `92c21aa`, on HSQLDB with JDK 21. Requests
  with the demo users showed the headers, cookies, events, logs and the ID token. A script counted
  the rows of a user before and after each way to delete.
* `tests/a11y` in uPortal-start had 32 of 32 tests passing, on Chromium 1243. Playwright asks for a newer
  revision, so CI's result counts.
* A script checked that each setting, table, file and test in the pages exists in one of the two
  repositories. The names it didn't find are log files, commands, headers and tables of the bundled
  portlets, which were seen in the running portal or in Tomcat.
* CycloneDX 3.6.1 and SPDX 0.13.0 ran in a copy outside the branch.

## Next steps

1. Fill in the marked entries. Change the lines about the log of sign-ins as another user when
   the logging changes.
2. Add the HECVAT and SOC 2 numbers when someone supplies the documents.
3. Read the pages again before the release. Compare the tables with uPortal-start's schema snapshot.
4. Link `docs/audit/README.md` from `docs/README.md` when the pages are final.

# The commit message check and merges of the integration branch

Branch `ci/merged-integration-commits` in uPortal and uPortal-start, from the integration branch after
landing 36. Both repositories have the same script and the same test.

## Cause

`check-commit-messages.sh` fails for a commit of the owner's that comes in through a merge, because its
message would pass unread. The guide tells a topic to merge the integration branch. So the job
"Commit messages" failed on every topic that did, such as `build/jakarta-switch` at `375e47a` (run
51484605653), for the seven commits of landing 36.

## Change

The check leaves out commits that `origin/feat/uportal-6` has. `branches.sh` gives it the name. CI's
checkout has the ref, because the job fetches the whole history (`fetch-depth: 0`).

* A topic's commits that come in through a merge still fail.
* A range that the integration branch has itself is checked as before. On a push to that branch,
  the checkout's copy of it already has the pushed commits. Without this rule, a topic merged there would
  pass.
* When a merged commit is found and the checkout doesn't have the integration branch, the check fails and
  says how to fetch it. Without a merged commit it doesn't need the branch.

## Evidence

`check-commit-messages.test.sh` has five new cases. Three of them fail on the old script. The case for a push
to the integration branch fails when its rule is taken out. On `c777558..375e47a` the new script checks one
commit and passes.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I? | The job "Commit messages" failed on every topic that merged the integration branch. **Done**: it leaves out commits that this branch has. |

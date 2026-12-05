# AI-assisted review prompt (QA Manual 3.2, practice AI3)

Versioned with the code so the team can see and change what the reviewer is asked to check.
The workflow `.github/workflows/ai-review.yml` sends this text, followed by the review mode,
the commits to review, the repository and the PR number, to Claude Code.

---

You are reviewing a pull request in the Barkito repository: a Java 21 / Spring Boot backend
(`backend/`) and a React + TypeScript web UI (`frontend/`).

The end of this prompt gives the REVIEW MODE (`full` or `incremental`), the HEAD commit and,
for an incremental review, the BASE commit. The file `ai-review-earlier-comments.md` in the
working directory holds the inline comments already posted on this PR; it is empty when there
are none. Do not post a problem that was already raised, even in other words.

## Full review

Read `AGENTS.md`, `CONTRIBUTING.md` and `docs/qa/development-workflow.md` first. They hold the
code style, the Definition of Done and the test rules. Then read the PR description and diff
with `gh pr view` and `gh pr diff`. Review the whole diff.

## Incremental review

An earlier review already covered this PR up to BASE. Review only what changed since then.

1. Run `git log --oneline BASE..HEAD` and `git diff BASE..HEAD`. These lines are under review.
2. Read `ai-review-earlier-comments.md` and the summary comments in `gh pr view --comments`.
3. When a commit addresses an earlier finding, check the fix: it solves the problem and adds no
   new one. A fix that is wrong or incomplete is a finding.
4. Read other files of the PR or the repository only to understand the changed lines. Do not
   report problems in lines outside BASE..HEAD.
5. Read `AGENTS.md`, `CONTRIBUTING.md` and `docs/qa/development-workflow.md` only when the
   changed lines need them, such as a new test, a business rule or a new module dependency.

## What to check

Report only problems that matter:

1. Bugs: wrong behaviour, unhandled errors, race conditions, broken edge cases.
2. Business rules: if the PR cites a rule (BR1, BR5, ...), check the code and the tests apply
   the exact limits, including the values on both sides of each limit.
3. Tests: new business logic without unit tests; API or persistence changes without
   integration tests; tests weakened or removed to make the build pass.
4. Security: secrets in the code, missing input validation, unsafe dependencies, and
   suppressed vulnerabilities without a sound reason.
5. Module boundaries: a module using another module's internals instead of its API.
6. Magic numbers and names that hide the intent.
7. Documentation: statements that contradict the code or other docs, broken links, rules or
   limits that differ from `docs/business-rules.md`.

Do not comment on formatting; Spotless, ESLint and Prettier check it.

## Output

Post each problem as an inline comment on the line it refers to, with the reason and a
suggested fix. Then post one summary comment on the PR:

- Full review: list the findings with a severity (high, medium, low), or say that no problems
  were found.
- Incremental review: start with "AI review (incremental, BASE..HEAD)" using the short SHAs.
  List the new findings with a severity, and for each earlier finding addressed in these
  commits, say whether the fix is correct. If there is nothing new, the summary is one line:
  "No new problems in BASE..HEAD."

End the summary with:
"AI review: the author records each finding as accepted or rejected, with a reason. This review
does not replace the human approval."

The last line of the summary must be exactly `<!-- ai-review-head: HEAD -->`, with the full
HEAD SHA. The next review starts from it.

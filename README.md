# Study Planner

Requires Java 21, Maven, and Python 3. The application runs locally at http://127.0.0.1:8080.

## Update the existing project

1. Extract the ZIP in Downloads, keeping the `study-planner-final` folder together.
2. In the Server tab, press Control+C and wait for the `%` prompt.
3. In a separate Commands tab, run:

```bash
bash "$HOME/Downloads/study-planner-final/install-update.command"
```

The installer backs up existing code and the database before copying the update.
It runs tests and restores the previous code if validation fails. It does not overwrite
your database, saved PDFs, or API configuration. Keep the backup until satisfied.

4. For a first installation or a changed key, configure Gemini in the Commands tab.
If the current app is already connected, skip to step 5:

```bash
bash "$HOME/Documents/study-planner/configure-gemini.command"
```

Use a key from a Google project with **billing disabled**. Type FREE only after checking
that project's billing state. Press Return at the hidden key prompt to reuse the saved key.
This confirmation is tied to the key; changing the key requires reconfirmation.
Google has no per-request free-only switch. The application cannot verify project billing
using an API key and never enables billing. Free-tier submissions may be used to improve products.

5. In the Server tab, run:

```bash
bash "$HOME/Documents/study-planner/start-planner.command"
```

Leave that tab running. Use Command+T for a separate Commands tab before pasting other commands.
The first run installs SymPy in `.math-env` and downloads Maven dependencies. Both are free software.

## Review an assignment

The existing guided exam planner and Mistake Tracker are included. In Mistake Tracker,
save instructions and answers, including full PDFs with diagrams. In the feedback step:

- List every question/subpart ID from the assignment, separated by commas, e.g. `Q1a, Q1b, Q2`.
- Optionally enter the stated marks for **every** listed ID, e.g. `Q1a=2, Q1b=3, Q2=5`.
- Leave the marks field blank when there is no marking scheme. An answer key alone cannot define a score.

The AI must return the exact confirmed question list. Missing or extra items reject the review.
Use the same identifiers as the assignment. List each subpart separately; do not enter ranges.
If the AI misreads the list, check your IDs and choose Read questions again & recheck.

Gemini 4 Hydrogen reads the questions/rubric first without student answers, then compares
the complete answers. Supported calculations are checked with a restricted local SymPy parser.
Ambiguous readings, visual-only evidence, and mathematical disagreements need manual review.
Point allocations prevent invented maximum marks; suggested earned marks still require inspection.
Older Gemini independent reviews without the new scoring safeguards no longer display an overall score.

## Clearer feedback and practice

The feedback overview separates suggested mistakes, unresolved answers, PDF readings to check,
and answers that look correct. Open a group to inspect its items. The AI verdict is shown
separately from source verification; uncertain source readings still prevent a score.
The explanation comes first; source excerpts and checking details are expandable.
Select practice items yourself. The selected-item count updates before saving.

Older reviews did not retain the original AI verdict after a source warning. Those items stay
in "Check this answer"; the update does not infer a verdict from their explanation.
To separate them, open "Check again or change review settings" and choose "Check saved answers again".
This makes a new AI comparison and normally reuses the cached question review. It may encounter
free-service limits. Existing saved mistakes and retry history remain available.

Practice provides three steps: retry the original question, compare the explanation, and save
your self-assessment. Retry buttons do not call the AI. Refresh to see saved attempts and status.

## Free-service limitations

The configured provider is Google's `gemini-4-hydrogen`. There is no paid model fallback.
Free quotas and service failures still apply; this update cannot remove HTTP 429 or 503 errors.
Transient 5xx errors receive at most one retry, within the same three-minute stage deadline.
Known daily/zero-quota errors are not automatically retried. Completed question reviews are cached.
Failed or incomplete requests never become accepted feedback. No live grading accuracy or
provider availability guarantee is made. PDF size/page limits remain visible in the upload form.

## Development

```bash
mvn test
```

The tests use local fixtures and mocked HTTP endpoints, not paid or live model calls.
The math bridge test requires the local SymPy environment installed by the start command.
Never upload API keys, `.math-env`, `target`, or your database to source control.

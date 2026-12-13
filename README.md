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


## Course Schedule Builder

Open http://127.0.0.1:8080/schedule after starting the app.
1. Confirm the Winter 2027 calendar, set actual teaching dates, and enter completed/in-progress course codes.
2. Choose term courses. Review prerequisites, restrictions and section pairings yourself.
3. Add complete allowed lecture/lab/tutorial packages. Add each weekly meeting to its package.
4. Compare, choose and save a clash-free schedule. Print the saved timetable or save it as a PDF.

Program checklist source: uploaded University of Windsor Winter 2027 Undergraduate Calendar,
pp. 575–576; program-wide rules p. 572. Course excerpts include their source page numbers.
The checklist covers the named core/math requirements; electives, exclusions, equivalents,
transfer credit, averages and Co-op conditions still need university review. This is not a degree audit.
Check which calendar applies to the student. No live timetable or university registration connection exists.
Section times are manually entered; offered courses and seats are not inferred from the calendar.
Weekly patterns only: holidays, alternate weeks, travel time and exam periods are not modeled.
Use whole-minute same-day meetings. Adjacent classes are allowed. Explicit asynchronous options have no meetings.
The search returns up to 50 schedules with a 100,000-node limit, in entry order; limits are reported.
A saved selection must include one full option per course. Editing the inputs clears a stale selection.
Data is saved in a separate table in study-planner.db. No existing exam or mistake data is changed.
No AI, API key or paid service is used for this feature. Run mvn test for its automated checks.


### Course cards and transcript import

In Step 1, drag cards between Still to take, Completed and In progress, or use each card's
Move to menu for keyboard/touch access. Search by code or name. Use Add a course for extra subjects.
Transcript PDF upload is optional. It runs locally using PDF text extraction, without AI or external APIs.
Supported format: text-based UWindsor Course/Description/Attempted/Earned/Grade rows, F/W/S year terms.
Choose a PDF up to 5 MB/30 pages. Scanned, password-required or unfamiliar layouts need manual entry.
Preview the detected groups and adjust categories before applying. Failed/withdrawn attempts, future
registrations, old blank grades and ambiguous suffixes are not silently marked completed.
Earned credit is grouped once across repeats; the six-credit final COMP-4990 part can complete the project,
while an unfinished part alone cannot. Confirm course equivalencies and degree applicability yourself.
Applying merges only the categories you select. Leave unchanged preserves existing entries.
Undo restores pre-import categories, including reverting later card moves; confirmation is requested.
Use Save & continue to persist applied categories. The uploaded PDF and personal header are not stored.
The parser does not perform OCR or interpret arbitrary universities' transcript formats.


### Remaining-course suggestions and calendar links

Step 2 shows remaining core/math courses as searchable cards. Completed and in-progress courses
are hidden from suggestions, as are satisfied math alternatives and courses already chosen for the term.
The summary counts named requirement groups only, not graduation completion or remaining electives.
Custom elective entry remains available. Already completed/in-progress courses cannot be added through it.
If progress changes after a course is selected, its selection is flagged for manual removal; existing
section packages are not silently deleted. Removing one of two math alternatives restores the other choice.
Calendar buttons open the exact uploaded Winter 2027 undergraduate calendar locally in a new tab.
Program requirements link to PDF pages 575–576, and course cards link to their own source pages.
Some PDF viewers ignore page fragments; use the displayed page number in the PDF viewer if needed.


### Editing, clashes and elective planning

Step 3 supports Edit/Save/Cancel on individual meetings and inline option renaming.
Choose multiple weekdays to add a repeated meeting in one action. Overlap validation rejects an
entire batch without partially adding days. Changes clear the selected timetable; compare again.
Conflict messages name both courses/options, meeting times and the exact overlap interval.
Examples of excluded combinations remain available even when valid schedules were found.

Step 2 includes a reviewed-credit elective tracker for the page-576 categories: 2 additional COMP,
1 Arts/Languages, 1 Social Science and 13 other courses. Assign a completed non-core course to one
category only. This records the user's reviewed classification, not official category approval.
Unassigned slots do not imply that many new courses are required; classify existing credits first.
Credits moved out of Completed remain listed for review but no longer count in the tracker.
Core/math requirements and COMP-XXX7 in the additional-COMP category cannot be double-counted.

Elective discovery uses 14 course-description entries from the supplied Winter 2027 calendar.
Interest keywords and unassigned categories affect ranking; there are no AI calls or paid services.
Suggestions exclude completed, in-progress and already selected courses. Prerequisites, degree
applicability, current offerings and seats are unverified; read source links and check UWinsite.
Official timetable and UWinsite links open the university's website. There is no account sync,
credential collection, registration automation or live API integration in this release.
University references: https://www.uwindsor.ca/registrar/541/timetable-information and
https://ask.uwindsor.ca/app/answers/detail/a_id/549/ (Browse Course Catalog).


## Assignment Workload Planner

Open http://127.0.0.1:8080/workload after starting Study Planner.
1. Add assignments, their exact local deadlines, estimated remaining minutes, importance and next-action notes.
2. Save usual weekday work hours, an assignment-minute daily budget and preferred block length.
   Optional date exceptions replace the routine for that date, including weekends or days off (0 minutes).
3. Follow the first target and daily list. Log actual time, then review the updated plan.

Earlier deadlines come first. Importance breaks matching-deadline ties. Work fills the earliest usable
windows, with shorter blocks where needed; breaks are not inserted automatically. There is one work
window per day, a 180-day deadline horizon and a maximum of 100 tracked assignments. Unfit and overdue
minutes are shown explicitly. Work is never scheduled after its exact deadline; extensions require editing it.
The total estimate includes logged time after an assignment is added; it cannot be lowered below that time.
Mark complete ends an assignment without inventing work logs. Pause excludes it from planning; archive
retains the assignment and history. Logs can be undone. Refresh reads other tabs' saved changes.

Saved PLANNED/COMPLETED exam sessions and the selected course timetable are avoided. Exam daily limits do not cap assignment targets. Actual assignment logs reduce that date's assignment budget.
These are derived assignment targets, not persistent reservations in the Exam Planner: regenerating exam
sessions can change available time. Refresh this page after changing other schedules. Weekly course
patterns inherit the Course Schedule Builder's date range and holiday/alternating-week limitations.
An out-of-date exam plan is flagged, and its existing saved sessions remain protected until it is rebuilt.
Assignments have their own routine; exam availability windows do not define assignment work hours.

Everything runs locally, without AI, API keys or service fees. Data uses a separate workload_state table
in study-planner.db. Existing exam, mistake and course tables are read but not edited by this feature.
Revision checks reject stale saves from another tab. Run mvn test for model, storage and HTTP checks.


## Simpler study-time setup

In Exam Planner Step 3, pick a date range and weekdays, a clearly labeled AM/PM start time,
and a duration. Preview the actual windows and study sessions, then Save these hours & build my plan.
This uses the same scheduling algorithm as the saved plan; preview alone writes nothing.
Dates are limited to the next 180 days. Starts that have passed and dates on/after the last exam
are skipped with an explanation. There must be at least one eligible selected date.
On selected dates, existing and new windows are merged, and the full saved windows become available:
there is no separate cap to enter in this flow. Other dates and completed history are preserved.
Selected classes are excluded in both previews and newly generated exam plans. Completed exam
sessions continue to consume their day's allowance and occupy their original scheduled time.
Legacy windows and optional smaller exam daily limits remain under advanced controls.
After changing a class timetable, generate an updated exam plan to use its new times.

Assignment work hours are independent of Exam Planner daily limits. No exam setup is required
for assignments. Assignment targets still avoid selected classes and saved exam sessions; actual
assignment logs reduce the assignment day's budget. Refresh targets after changing other schedules.
Assignment targets remain suggestions, not reservations in the exam schedule. No AI or service fees.

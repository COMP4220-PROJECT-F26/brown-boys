# Study Planner

One local website for all eight study tools. Open **http://127.0.0.1:8080/home**.
The left navigation is shared across every page. Your work is saved in `study-planner.db`
in the project folder; restarting the server does not reset it.

## Start the website

Open the **Overview** at [127.0.0.1:8080/home](http://127.0.0.1:8080/home) to see all eight tools,
including Study Plan Rescue, Timed Mock Exam Planner, Group Study Time Finder and Final Grade What-If Calculator.

| What you have | Install first |
| --- | --- |
| Ready-to-run ZIP with `study-planner.jar` | Java 21 or newer |
| GitHub clone or source ZIP | A Java 21 or newer **JDK**. The included Maven wrapper downloads Maven and dependencies on the first build. |

Extract the whole ZIP before running a launcher. Leave the launcher window open while you use the site.

- **Mac:** double-click `start-planner.command`, or open Terminal in the folder and run `bash start-planner.command`.
- **Windows:** double-click `start-planner.bat` after extracting the folder.
- **Linux:** run `bash start-planner.command` in the folder.

If the browser doesn’t open automatically, visit the Overview link above. Press Control+C in the
launcher window to stop the app. If port 8080 is already in use, stop the previous server first so
your browser opens the intended copy.

If you already have study data, keep a backup of `study-planner.db`. Use the same app folder each
time, or copy the database into the new app folder while both copies are stopped.

## What each tool does

| Tool | Start here | Result |
| --- | --- | --- |
| Exam study plan | Add an exam, its topics, and study hours | Study sessions before each exam, with unfit work shown |
| Assignment workload | Add deadlines, estimates, and usual work hours | Daily targets and a clear next task |
| Course timetable | Review progress, choose remaining courses, enter offered sections | Compare combinations and select a timetable |
| Study Plan Rescue | Mark ended sessions completed or missed | Preview and save replacement study time |
| Mistake Tracker | Save questions and answers, as text or PDFs | Review AI feedback and choose practice items |
| Timed Mock Exam Planner | Set up practice, optionally linked to an exam | Persistent timer, answer count, and manually entered score |
| Final Grade What-If Calculator | Enter assessments, weights and known marks | Target calculations and saved hypothetical scenarios |
| Group Study Time Finder | Add members and their weekly free hours | Find shared time and confirm a meeting |

## How the tools connect

- **One calendar:** selected classes, saved exam sessions, confirmed group meetings involving
  you, planned mock exams, and running mock timers are visible from Overview.
- **Keep time clear:** exam planning, Rescue and assignment targets avoid confirmed class,
  group and mock bookings. Group booking and mock scheduling check existing commitments.
  Changing a class timetable or calendar booking flags the exam plan for rebuilding.
- **Real history:** completed and missed exam sessions survive a normal rebuild. Rescue
  replacements retain a link to the missed session, including after restarting the server.
- **Assessments to assignments:** choose **Plan this work** on an ungraded assessment to add
  one linked assignment with its actual deadline and estimate. Reopening it does not duplicate it.
  Removing the grade assessment keeps the assignment and its work logs.
- **Practice to mistakes:** a finished mock links to Mistake Tracker. Upload or type the actual
  questions and answers there; an aggregate score alone cannot identify which answers were wrong.
- **Refresh after other tabs change:** stale saves are rejected instead of overwriting newer work.
  Overview also points out overlapping bookings and ended sessions needing a status.

Assignment targets are suggestions, **not reservations** in the exam calendar. Changing exam
sessions can change the assignment plan; refresh it afterwards. Assignment daily budgets are
independent of exam daily limits. Logged assignment minutes reduce that date's assignment budget;
completed exam minutes consume their exam day's limit. Classes, group meetings and mocks block
clock time but are not counted as completed exam-topic work.

Everything runs in this local app. Group membership is entered manually; this is not an online
shared account system, and it does not send invitations or synchronize other people's devices.
Use the same member name across groups for the same person; use distinct names for different
people. Mark your own member entry as **This is me** to connect those group bookings to your calendar.

## Exam study plan and Rescue

Follow the four steps: exam, topics, study hours, plan. In study hours, choose dates and weekdays,
a labeled AM/PM start and duration, then **Preview these hours**. The preview explains skipped
past starts, dates on/after the last exam, and busy time. Save only after checking the actual sessions.
The range is limited to 180 days. Existing windows merge with new ones on selected dates;
completed history and other dates are preserved. Advanced controls retain optional smaller daily limits.

Earlier exams are scheduled first, then weaker topics. Work is never placed on or after its exam day.
Study estimates include minutes already completed and cannot be reduced below those minutes.

In Rescue, explicitly record ended sessions as **Completed** or **Missed** first. Choose a missed
session or rebuild a week, preview the replacement sessions, then save. Preview alone writes nothing.
Unrelated plans are preserved when rescuing one missed session. A changed plan requires a fresh preview.
Rescue uses the same exam topics, availability, daily limits and history as the Exam Planner.

## Assignment workload

Add assignments with exact local deadlines, estimated total work, importance and a next-action note.
Set usual weekday work hours, assignment minutes per day and a block length. Optional date exceptions
replace the routine, including weekends or days off. Then follow the daily list and log actual work.

Earlier deadlines come first; importance breaks matching-deadline ties. Work fills the earliest usable
windows, with shorter blocks where needed. There are no automatic breaks. Overdue and unfit minutes
are shown explicitly. Estimates cannot drop below logged time. Complete, pause and archive preserve
history; work logs can be undone. There is one work window per day, a 180-day deadline horizon and
up to 100 assignments. No exam setup or AI key is required.

## Course timetable

This is a planning checklist for **Honours Applied Computing**, based on the supplied UWindsor
Winter 2027 undergraduate calendar, not an official graduation audit or registration connection.

1. Confirm the applicable calendar and actual teaching dates. Drag course cards between Still to
   take, Completed and In progress, or use the accessible Move to menu.
2. Choose remaining courses and review prerequisites. Completed and in-progress courses are hidden
   from suggestions. Calendar links open the relevant source page locally.
3. Enter complete allowed lecture/lab/tutorial section packages. Select multiple weekdays to add
   a repeated meeting. Edit times directly; invalid batches do not partially save.
4. Compare combinations and select a timetable. Clashes name both courses and their overlapping
   times. Changing inputs clears a stale selection, so compare again. Print or save the timetable as PDF.

Optional transcript import is local, with no AI or external upload. Supported input is a text-based
UWindsor PDF with Course/Description/Attempted/Earned/Grade rows and F/W/S year terms, up to
5 MB/30 pages. Preview and correct detected categories before applying, then Save & continue.
Scanned, encrypted and unfamiliar layouts require manual entry. The transcript PDF and its personal
header are not retained. Repeated credits are counted once; failed/withdrawn and ambiguous rows are
not silently treated as completed. Confirm transfer credit, equivalents and final-project parts yourself.

Named core/math requirements come from calendar pp. 575–576, with program-wide rules on p. 572.
The elective tracker records reviewed credits against 2 additional COMP, 1 Arts/Languages,
1 Social Science and 13 other-course slots. A course can be assigned to only one category;
core/math credits cannot be counted twice. Classify existing credits before treating empty slots as
courses still needed. Elective discovery ranks 14 source-calendar entries by interests and unassigned
categories; it does not verify offerings, seats, eligibility or degree applicability. Check UWinsite.

There is no account sync, credential collection, registration automation or live university API.
Meetings repeat weekly within the entered date range; holiday exceptions, alternating weeks, travel
and exam periods are not modeled. Meetings use whole-minute same-day times; adjacent meetings are
allowed. Explicit asynchronous options have no meetings. Search returns up to 50 combinations with
a 100,000-node limit, reporting those limits rather than claiming an exhaustive ranking.

## Grades, groups and mock exams

**Grade what-if:** weights may not exceed 100%; an incomplete course outline is clearly flagged.
Actual grades and hypothetical grades are separate. Save named scenarios without replacing actual
marks. Targets above what the remaining weight can achieve are reported as impossible, not rounded
into a misleading pass.

**Group study:** add each member's weekly hours, choose a date range of up to 31 days, and find
options. Confirming creates a booking; merely viewing a suggestion does not. Existing bookings for
the same members are protected across groups. Meetings can be edited or cancelled. Availability
changes do not silently cancel already confirmed meetings.

**Mock exams:** a planned time reserves a calendar slot; only **Start now** starts the timer.
A mock linked to a saved exam must finish before that exam day. The timer keeps running when the
page or server is closed, using saved timestamps; pause explicitly for a break. Only one attempt can
be active. Save answered counts, finish, then enter correct answers yourself. These totals are not
AI grading. Time-outs and results survive reopening. Archive practice to release its planned time
while retaining results; restore it before trying again.

## Mistake Tracker and optional Gemini setup

Only AI feedback needs a provider key. The other seven tools and practice self-checks work without one.
Your existing configuration is kept. To configure a different key, use the Commands tab:

```bash
bash configure-gemini.command
```

On Windows, run `python scripts/configure_gemini.py` from the repository.
Use a Google project with **billing disabled**. Type FREE only after checking that project's billing
state. The app records your confirmation but cannot verify billing using an API key. The key stays
outside the repository in your user configuration folder. Restart the server after configuration.
No paid fallback is enabled. Google may use free-tier submissions to improve its products.

Install Python only if you want the Gemini setup script or the additional local math check. To
enable local math checks, run the commands for your OS from the app folder:

```bash
# Mac or Linux
python3 -m venv .math-env
.math-env/bin/python3 -m pip install sympy==1.14.0 mpmath==1.3.0
```

```bat
:: Windows Command Prompt
python -m venv .math-env
.math-env\Scripts\python.exe -m pip install sympy==1.14.0 mpmath==1.3.0
```

Save instructions and answers as text or complete PDFs with diagrams. Confirm every question/subpart
ID, separated by commas, rather than ranges. Optionally provide stated maximum marks for every ID;
leave them blank for feedback without a score. An answer key alone does not define maximum marks.
The independent question review is cached before comparison with your answers. Missing or extra
question results are rejected. Supported calculations are checked by a restricted local SymPy parser.
Ambiguous source readings, visual-only evidence and mathematical disagreements need manual review.

Inspect feedback before selecting practice items. Saved retries record your **self-assessment**, not
an AI-certified result. Read the original question, try again, compare the explanation, and choose
Got it or Still needs practice. New attempts and earlier attempts remain saved.

Free quotas and provider outages still apply. This integration cannot eliminate HTTP 429/503 or
connection failures. Completed stages remain cached; failed or incomplete responses do not become
accepted feedback. No new paid provider, subscription or live grading request was added by this update.

## Development and compatibility

The root Maven reactor builds the four partner modules followed by `web-app`. Shared website sources
remain under `src/`; web build output remains in root `target/` for the launchers. The partner apps in
`Ayaan's features/` remain available independently. Their old TSV/JSON files are **not automatically
imported** into the website; the website uses the shared SQLite database instead.

```bash
bash start-planner.command --check-only
# Windows: start-planner.bat --check-only
npm ci
npm run test:ui
```

Install Node.js 24 with npm for interface tests. Set up the optional Python environment above to
include the real math bridge test. Java tests use local fixtures or mocked provider responses, and
interface tests use an isolated local server. Maven creates the runnable `target/study-planner.jar`.
Run `python scripts/check_app.py` to check the packaged app from an empty folder.
Run Python math tests with `.math-env/bin/python3 -m unittest discover -s math-tests`
(or `.math-env\Scripts\python.exe -m unittest discover -s math-tests` on Windows).

## GitHub and project evidence

- [Repository and main history](https://github.com/COMP4220-PROJECT-F26/brown-boys)
- [Project board](https://github.com/orgs/COMP4220-PROJECT-F26/projects/44/views/2)
- [Burnup chart](https://github.com/orgs/COMP4220-PROJECT-F26/projects/44/insights)
- [Workload chart](https://github.com/orgs/COMP4220-PROJECT-F26/projects/44/insights/2)
- [Sprint chart](https://github.com/orgs/COMP4220-PROJECT-F26/projects/44/insights/3)
- [Pull requests](https://github.com/COMP4220-PROJECT-F26/brown-boys/pulls)
- [GitHub Actions](https://github.com/COMP4220-PROJECT-F26/brown-boys/actions)

Use a feature, bugfix or patch branch for a focused change. Link its issue in the
pull request. Integrate reviewed work through `develop`, then use a release PR into `main`.
The included workflow builds and checks the app on Linux, macOS and Windows. Tests use sample data and do not require a Gemini key.

Keep `study-planner.db`, uploaded personal work, API keys, `.math-env`, `target`,
`node_modules`, logs and backup files outside source control.

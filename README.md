# Study Planner

COMP 4220 project by Muhammad Ammar and Ayaan Ahmed. Study Planner is a local website for planning study time, assignments, and courses.

## Run the app

1. Extract the ZIP. Install **JDK 21** if you have the source ZIP or a GitHub clone. If your folder already contains `study-planner.jar`, you only need Java 21 or newer.
2. From the extracted folder or repository root, run the launcher for your system.
   - **macOS or Linux:** `bash start-planner.sh`
   - **Windows:** double-click `start-planner.bat`
3. Keep the launcher open and go to [Study Planner Overview](http://127.0.0.1:8080/home). All eight tools are available there.

The source launcher downloads Maven and dependencies on the first build, so it needs internet access.

To try live AI feedback in Mistake Tracker, run `python3 scripts/configure_gemini.py` (`python` on Windows) with a Gemini API key from a project with billing disabled, then restart the app. An API key is optional for everything else.

## Project evidence

[GitHub Project board](https://github.com/orgs/COMP4220-PROJECT-F26/projects/44/views/2) · [Release v1.0.0](https://github.com/COMP4220-PROJECT-F26/brown-boys/releases/tag/v1.0.0) · [Build and test results](https://github.com/COMP4220-PROJECT-F26/brown-boys/actions/runs/49367887654)

"""Check that the packaged app serves all eight tools from an empty data folder."""
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from time import monotonic, sleep
from urllib.error import HTTPError, URLError
from urllib.request import urlopen


def check_app():
    project = Path(__file__).resolve().parents[1]
    jar = project / 'target' / 'study-planner.jar'
    java_home = os.environ.get('JAVA_HOME')
    java = str(Path(java_home) / 'bin' / ('java.exe' if os.name == 'nt' else 'java')) if java_home else 'java'
    base = 'http://127.0.0.1:8080'
    routes = {
        '/home': 'Study Planner',
        '/': 'Your exam',
        '/workload': 'Assignment Workload',
        '/schedule': 'Course',
        '/rescue': 'Study Plan Rescue',
        '/mistakes': 'Mistake Tracker',
        '/mock-exams': 'Timed Mock Exam Planner',
        '/grades': 'Final Grade What-If Calculator',
        '/groups': 'Group Study Time Finder',
    }
    with TemporaryDirectory(prefix='study-planner-check-') as folder:
        server = subprocess.Popen([java, '-jar', str(jar)], cwd=folder)
        try:
            deadline = monotonic() + 30
            while True:
                if server.poll() is not None:
                    raise RuntimeError('The packaged app exited during startup.')
                try:
                    with urlopen(base + '/suite/state', timeout=3):
                        break
                except HTTPError:
                    raise
                except (URLError, TimeoutError, ConnectionError):
                    if monotonic() >= deadline:
                        raise
                    sleep(0.1)
            for route, title in routes.items():
                with urlopen(base + route, timeout=5) as response:
                    html = response.read().decode()
                assert 'data-unified-shell' in html and title in html, route
                assert all(f'href="{tool}"' in html for tool in routes), route
                print(f'OK {route}')
            assert (Path(folder) / 'study-planner.db').is_file()
        finally:
            server.terminate()
            server.wait(timeout=10)


if __name__ == '__main__':
    check_app()

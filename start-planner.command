#!/bin/bash
set -euo pipefail
PROJECT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"
command -v java >/dev/null || { echo "Install Java 21 first."; exit 1; }
command -v mvn >/dev/null || { echo "Install Maven first: brew install maven"; exit 1; }
if [[ ! -x .math-env/bin/python3 ]] || ! .math-env/bin/python3 -I -c 'import sympy; assert sympy.__version__ == "1.14.0"' >/dev/null 2>&1; then
  command -v python3 >/dev/null || { echo "Install Python 3 first: brew install python"; exit 1; }
  python3 -m venv .math-env
  .math-env/bin/python3 -m pip install --disable-pip-version-check 'sympy==1.14.0' 'mpmath==1.3.0'
fi
mvn test org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies
if [[ "${1:-}" == --check-only ]]; then exit 0; fi
echo "Open http://127.0.0.1:8080"
echo "Leave this Server tab running. Use Command+T for a separate Commands tab."
exec java -cp "target/classes:target/dependency/*" com.studyplanner.StudyPlannerApp

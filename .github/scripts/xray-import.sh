#!/usr/bin/env bash
# Imports the backend test results into Xray as one Test Execution (PM5, QA Manual 2.3).
#   1. Cucumber JSON: each scenario carries the key of its Cucumber Test (for example @BRK-170),
#      created in Xray beforehand and linked to the story; Xray rejects scenarios without one.
#   2. JUnit XML of the other tests is added to the same Test Execution as extra evidence. It is
#      written by xray-junit-extensions (target/TEST-<class>.xml), so the @Requirement of each test
#      links its Xray Test to the story it covers.
# The Test Execution belongs to the Test Plan of the CI pipeline and records the commit it tested.
# Run from the backend folder after `mvn verify`. Needs XRAY_CLIENT_ID and XRAY_CLIENT_SECRET.
set -euo pipefail

XRAY_API=https://xray.cloud.getxray.app/api/v2
PROJECT_KEY=BRK
TEST_PLAN_KEY=BRK-1703
REVISION=${GITHUB_SHA:-local}
CUCUMBER_REPORT=target/cucumber.json
JUNIT_REPORT=target/xray-junit.xml

code=$(curl --silent --show-error -o target/xray-auth.txt -w '%{http_code}' -X POST \
  -H "Content-Type: application/json" \
  --data "{\"client_id\":\"$XRAY_CLIENT_ID\",\"client_secret\":\"$XRAY_CLIENT_SECRET\"}" \
  "$XRAY_API/authenticate")
if [ "$code" != "200" ]; then
  echo "::error::Xray authenticate failed: HTTP $code"; cat target/xray-auth.txt; exit 1
fi
token=$(tr -d '"' < target/xray-auth.txt)

test_exec_key=""
if [ -s "$CUCUMBER_REPORT" ]; then
  # The summary names the merge: on develop the subject of a squash commit is the PR title, Jira key included.
  summary="CI ${GITHUB_REF_NAME:-local} ${GITHUB_SHA:0:7} - $(git log -1 --format=%s)"
  python3 - "$PROJECT_KEY" "$summary" "$TEST_PLAN_KEY" > target/xray-info.json <<'PY'
import json
import sys

JIRA_SUMMARY_MAX = 255
project, summary, test_plan = sys.argv[1:]
print(json.dumps({
    "fields": {
        "project": {"key": project},
        "summary": summary[:JIRA_SUMMARY_MAX],
        "issuetype": {"name": "Test Execution"},
    },
    "xrayFields": {"testPlanKey": test_plan},
}))
PY
  code=$(curl --silent --show-error -o target/xray-cucumber.txt -w '%{http_code}' -X POST \
    -H "Authorization: Bearer $token" \
    -F "info=@target/xray-info.json;type=application/json" \
    -F "results=@$CUCUMBER_REPORT;type=application/json" \
    "$XRAY_API/import/execution/cucumber/multipart")
  cat target/xray-cucumber.txt; echo
  if [ "$code" != "200" ]; then
    echo "::error::Xray Cucumber import failed: HTTP $code"; exit 1
  fi
  test_exec_key=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1]))["key"])' target/xray-cucumber.txt)
  echo "Test Execution: $test_exec_key"
fi

# The Cucumber suite is already imported above, so its JUnit report is left out.
python3 - "$JUNIT_REPORT" <<'PY'
import glob
import sys
import xml.etree.ElementTree as ET

merged = ET.Element("testsuites")
for path in glob.glob("target/TEST-*.xml"):
    suite = ET.parse(path).getroot()
    if any(".bdd." in case.get("classname", "") for case in suite.iter("testcase")):
        continue
    merged.append(suite)
ET.ElementTree(merged).write(sys.argv[1])
PY

url="$XRAY_API/import/execution/junit?projectKey=$PROJECT_KEY&testPlanKey=$TEST_PLAN_KEY&revision=$REVISION"
if [ -n "$test_exec_key" ]; then
  url="$url&testExecKey=$test_exec_key"
fi
code=$(curl --silent --show-error -o target/xray-junit.txt -w '%{http_code}' -X POST \
  -H "Content-Type: text/xml" \
  -H "Authorization: Bearer $token" \
  --data @"$JUNIT_REPORT" \
  "$url")
cat target/xray-junit.txt; echo
if [ "$code" != "200" ]; then
  echo "::error::Xray JUnit import failed: HTTP $code"; exit 1
fi

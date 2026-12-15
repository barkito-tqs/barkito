#!/usr/bin/env bash
# Imports the backend test results into Xray as one Test Execution (PM5, QA Manual 2.3).
#   1. Cucumber JSON: each scenario carries the key of its Cucumber Test (for example @BRK-170),
#      created in Xray beforehand and linked to the story; Xray rejects scenarios without one.
#   2. JUnit XML of the other tests is added to the same Test Execution as extra evidence. It is
#      written by xray-junit-extensions (target/TEST-<class>.xml), so the @Requirement of each test
#      links its Xray Test to the story it covers. Only tests with a @Requirement are imported, and
#      the invocations of a parameterized test are merged into one testcase (failed if any failed),
#      so Xray creates one Test per test method instead of one per invocation.
# The Test Execution belongs to the Test Plan of the CI pipeline and records the commit it tested.
# A commit has one Test Execution: a rerun of the same commit updates it instead of creating another.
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

# The summary names the merge: on develop the subject of a squash commit is the PR title, Jira key included.
summary_prefix="CI ${GITHUB_REF_NAME:-local} ${GITHUB_SHA:0:7} - "
summary="$summary_prefix$(git log -1 --format=%s)"

# Looks for the Test Execution an earlier run of this commit created.
test_exec_key=$(python3 - "$XRAY_API/graphql" "$token" "$PROJECT_KEY" "$summary_prefix" <<'PY'
import json
import sys
import urllib.request

url, token, project, prefix = sys.argv[1:]
jql = f'project = {project} AND issuetype = "Test Execution" AND summary ~ "\\"{prefix.strip()}\\""'
query = 'query($jql: String!) { getTestExecutions(jql: $jql, limit: 20) { results { jira(fields: ["key", "summary"]) } } }'
request = urllib.request.Request(
    url,
    data=json.dumps({"query": query, "variables": {"jql": jql}}).encode(),
    headers={"Content-Type": "application/json", "Authorization": f"Bearer {token}"},
)
with urllib.request.urlopen(request) as response:
    body = json.load(response)
if body.get("errors"):
    sys.exit(f"Xray execution lookup failed: {body['errors']}")
found = [r["jira"] for r in body["data"]["getTestExecutions"]["results"] if r["jira"]["summary"].startswith(prefix)]
print(min(found, key=lambda issue: int(issue["key"].split("-")[1]))["key"] if found else "")
PY
)
if [ -n "$test_exec_key" ]; then
  echo "Reusing Test Execution: $test_exec_key"
fi

if [ -s "$CUCUMBER_REPORT" ] && [ -n "$test_exec_key" ]; then
  code=$(curl --silent --show-error -o target/xray-cucumber.txt -w '%{http_code}' -X POST \
    -H "Content-Type: application/json" \
    -H "Authorization: Bearer $token" \
    --data @"$CUCUMBER_REPORT" \
    "$XRAY_API/import/execution/cucumber?testExecKey=$test_exec_key")
  cat target/xray-cucumber.txt; echo
  if [ "$code" != "200" ]; then
    echo "::error::Xray Cucumber import failed: HTTP $code"; exit 1
  fi
elif [ -s "$CUCUMBER_REPORT" ]; then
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
import re
import sys
import xml.etree.ElementTree as ET

# "method(Type, Type)[3]" is the third invocation of a parameterized test: it is reported as "method".
INVOCATION = re.compile(r"(\(.*\))?\[\d+\]$")
VERDICTS = ("error", "failure")


def requirements(case):
    return [p.get("value") for p in case.iter("property") if p.get("name") == "requirements" and p.get("value")]


def merge_invocations(cases):
    """One testcase for the invocations of a method: failed if any failed, skipped if all skipped."""
    merged = ET.Element("testcase", {
        "name": INVOCATION.sub("", cases[0].get("name")),
        "classname": cases[0].get("classname"),
        "time": str(sum(float(c.get("time") or 0) for c in cases)),
    })
    merged.append(cases[0].find("properties"))
    for verdict in VERDICTS:
        failed = next((c.find(verdict) for c in cases if c.find(verdict) is not None), None)
        if failed is not None:
            merged.append(failed)
            return merged
    if all(c.find("skipped") is not None for c in cases):
        merged.append(ET.Element("skipped"))
    return merged


merged_suites = ET.Element("testsuites")
for path in glob.glob("target/TEST-*.xml"):
    suite = ET.parse(path).getroot()
    cases = [c for c in suite.iter("testcase") if requirements(c)]
    if not cases or any(".bdd." in c.get("classname", "") for c in cases):
        continue
    by_method = {}
    for case in cases:
        by_method.setdefault((case.get("classname"), INVOCATION.sub("", case.get("name"))), []).append(case)
    kept = ET.Element("testsuite", {"name": suite.get("name", "")})
    for group in by_method.values():
        kept.append(merge_invocations(group) if INVOCATION.search(group[0].get("name")) else group[0])
    verdicts = [c for c in kept if c.find("failure") is not None or c.find("error") is not None]
    kept.set("tests", str(len(kept)))
    kept.set("failures", str(len(verdicts)))
    kept.set("skipped", str(sum(c.find("skipped") is not None for c in kept)))
    merged_suites.append(kept)
ET.ElementTree(merged_suites).write(sys.argv[1])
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

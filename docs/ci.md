# Continuous integration

QuerySlope needs no service and no credentials on a CI server. The examples assume a Maven project that runs
`queryslope:check` in the `verify` phase, as described in [Maven and Gradle](build-tools.md):

- [GitHub Actions](../examples/ci/github-actions.yml)
- [Jenkins](../examples/ci/Jenkinsfile)
- [GitLab CI](../examples/ci/gitlab-ci.yml)

Each of them runs the tests and the check, keeps the report of successful and failed runs, and passes the
results to the server in the JUnit format where the server can read it. The exit status of Maven decides the
result of the job.

For Gradle, replace the commands with `./gradlew check` and `./gradlew queryslopeCheck`, and the directories
with `build/queryslope` and `build/test-results/test`.

## Failed tests and regressions

Maven does not reach the `verify` phase if a test fails. The report exists in this case, but does not contain
the comparison with the baseline. The examples run `queryslope:check` again after a failure to add it. The job
stays failed, whatever this second command returns.

`junit.xml` contains a failure for each violated limit. After a check, a second suite named
`QuerySlope baseline` contains a failure for each regression and an error for each test that could not be
compared. A test with a violated limit also appears as failed in the results of the test task.

## Baselines

Commit `.queryslope/baseline.json`. Jobs only read it. The operations that write a baseline or start a server
refuse to run if one of the variables `CI`, `JENKINS_URL`, `TF_BUILD` or `TEAMCITY_VERSION` is set, so a job
neither waits for a server nor accepts its own regressions.

Check in the same environment in which the baseline was recorded. A different database product makes the
comparison inconclusive, which fails the check.

## Reading the report

Download the artifact, unpack it and open `report.html`. The page contains all data, loads nothing from the
network and needs no server. To compare the results of two jobs, download both artifacts and pass their
`report.json` files to the [command line](command-line.md):

```bash
queryslope compare --baseline main/report.json --current feature/report.json --serve
```

Jenkins serves archived files with a content security policy that blocks scripts, so `report.html` stays empty
when it is opened from the build page. Download the file instead of relaxing the policy. A
[resource root URL](https://www.jenkins.io/doc/book/security/user-content/#resource-root-url) is the supported
way to show such files in the browser.

Any static web host can serve `report.html`, for example GitLab Pages. Reports contain table, column and class
names, so restrict access to the people who may read the source code.

## Pull request comments

The GitHub example contains an optional job that posts the summary as a comment. It only runs if the repository
variable `QUERYSLOPE_COMMENT` is `true`. The job has write access to pull requests, so it skips pull requests
from forks and neither checks out nor runs code. Do not move these steps into the build job, and do not use
`pull_request_target` to reach forks.

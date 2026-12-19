#!/bin/sh
# Runs the command line, the Maven plugin and the Gradle plugin in new projects outside this build and
# requires that they treat the same reports in the same way.
#
# Usage: scripts/verify-consumers.sh <maven repository> <plugin repository> [version]
#
# The repositories are directories or URLs with the published artifacts. The version defaults to that of
# this build. Nothing is installed into the local Maven repository.
set -eu

if [ $# -lt 2 ] || [ $# -gt 3 ]; then
  echo "Usage: $0 <maven repository> <plugin repository> [version]" >&2
  exit 2
fi

root=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

repository_url() {
  case $1 in
    https://*) echo "$1" ;;
    *) echo "file://$(cd "$1" && pwd)" ;;
  esac
}

artifacts=$(repository_url "$1")
plugins=$(repository_url "$2")
version=${3:-$(sed -n '/<artifactId>queryslope-parent</{n;s:.*<version>\(.*\)</version>.*:\1:p;}' "$root/pom.xml")}
module=$artifacts/me/batuhan/queryslope/queryslope-cli/$version
cli=$work/queryslope-cli.jar
case $module in
  https://*) curl --fail --silent --show-error --output "$cli" "$module/queryslope-cli-$version.jar" ;;
  *)
    # The file names of snapshots contain a timestamp.
    cp "$(find "${module#file://}" -name 'queryslope-cli-*.jar' \
      ! -name '*-sources.jar' ! -name '*-javadoc.jar' | sort | tail -n 1)" "$cli"
    ;;
esac
fixtures=$root/queryslope-cli/src/test/resources/me/batuhan/queryslope/cli

# The operations under test refuse to run on CI servers.
unset CI JENKINS_URL TF_BUILD TEAMCITY_VERSION || true

cp "$root/mvnw" "$work/"
cp -R "$root/.mvn" "$work/"
mkdir -p "$work/cli" "$work/maven" "$work/gradle"

cat > "$work/maven/pom.xml" <<POM
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.example.shop</groupId>
  <artifactId>orders</artifactId>
  <version>1.0</version>
  <pluginRepositories>
    <pluginRepository>
      <id>artifacts</id>
      <url>$artifacts</url>
    </pluginRepository>
  </pluginRepositories>
  <build>
    <plugins>
      <plugin>
        <groupId>me.batuhan.queryslope</groupId>
        <artifactId>queryslope-maven-plugin</artifactId>
        <version>$version</version>
      </plugin>
    </plugins>
  </build>
</project>
POM

cat > "$work/gradle/settings.gradle.kts" <<SETTINGS
pluginManagement {
    repositories {
        maven { url = uri("$plugins") }
        maven { url = uri("$artifacts") }
        mavenCentral()
    }
}
SETTINGS
echo "plugins { id(\"me.batuhan.queryslope\") version \"$version\" }" > "$work/gradle/build.gradle.kts"

# Runs an operation with one tool and prints its exit code.
run() {
  tool=$1
  operation=$2
  directory=$work/$tool
  status=0
  case $tool in
    cli)
      case $operation in
        compare)
          set -- compare --baseline .queryslope/baseline.json \
            --current target/queryslope/report.json --output target/queryslope
          ;;
        check) set -- check target/queryslope/report.json --output target/queryslope ;;
        baseline) set -- baseline target/queryslope/report.json ;;
      esac
      (cd "$directory" && java -jar "$cli" "$@") > "$directory/log" 2>&1 || status=$?
      ;;
    maven)
      (cd "$work" && ./mvnw -B -ntp -q -f maven/pom.xml -Dmaven.repo.local="$work/repository" \
        -Dorg.slf4j.simpleLogger.log.me.batuhan=info "queryslope:$operation") \
        > "$directory/log" 2>&1 || status=$?
      ;;
    gradle)
      case $operation in
        check) task=queryslopeCheck ;;
        compare) task=queryslopeCompare ;;
        baseline) task=queryslopeBaseline ;;
      esac
      "$root/queryslope-gradle-plugin/gradlew" -p "$directory" --no-daemon --console=plain "$task" \
        > "$directory/log" 2>&1 || status=$?
      ;;
  esac
  echo "$status"
}

output() {
  case $1 in
    gradle) echo "$work/gradle/build/queryslope" ;;
    *) echo "$work/$1/target/queryslope" ;;
  esac
}

fail() {
  echo "FAILED: $1" >&2
  for tool in cli maven gradle; do
    echo "--- $tool" >&2
    tail -n 30 "$work/$tool/log" >&2
  done
  exit 1
}

# verify <name> <operation> <baseline or -> <report or -> <exit code of the command line> <output>
verify() {
  for tool in cli maven gradle; do
    directory=$(output "$tool")
    rm -rf "$directory" "$work/$tool/.queryslope"
    mkdir -p "$directory" "$work/$tool/.queryslope"
    [ "$3" = - ] || cp "$3" "$work/$tool/.queryslope/baseline.json"
    [ "$4" = - ] || cp "$4" "$directory/report.json"
  done
  expected=$5

  [ "$(run cli "$2")" -eq "$expected" ] || fail "$1: the command line did not return $expected"
  for tool in maven gradle; do
    status=$(run "$tool" "$2")
    if [ "$expected" -eq 0 ]; then
      [ "$status" -eq 0 ] || fail "$1: $tool returned $status"
    else
      [ "$status" -eq 1 ] || fail "$1: $tool returned $status instead of 1"
    fi
    for file in report.json comparison.json report.html summary.md junit.xml queries.csv; do
      if [ -e "$work/cli/target/queryslope/$file" ] || [ -e "$(output "$tool")/$file" ]; then
        cmp -s "$work/cli/target/queryslope/$file" "$(output "$tool")/$file" ||
          fail "$1: $file of $tool differs"
      fi
    done
    if [ -e "$work/cli/.queryslope/baseline.json" ] || [ -e "$work/$tool/.queryslope/baseline.json" ]; then
      cmp -s "$work/cli/.queryslope/baseline.json" "$work/$tool/.queryslope/baseline.json" ||
        fail "$1: the baseline of $tool differs"
    fi
  done
  for tool in cli maven gradle; do
    grep -qF "$6" "$work/$tool/log" || fail "$1: the output of $tool does not contain: $6"
  done
  echo "Equal results: $1"
}

damaged=$work/damaged.json
echo '{' > "$damaged"

joined=$fixtures/joined.json
lazy=$fixtures/lazy.json
verify "a report without regressions" check "$joined" "$joined" 0 "no regressions."
verify "a regression" check "$joined" "$lazy" 1 "increased from 1 to 2."
verify "a violated limit without a baseline" check - "$lazy" 1 "There is no baseline"
verify "a comparison that ignores limits" compare "$lazy" "$lazy" 0 "no regressions."
verify "a comparison with a regression" compare "$joined" "$lazy" 1 "increased from 1 to 2."
verify "a missing baseline" compare - "$lazy" 2 "baseline.json does not exist."
verify "a missing report" check "$joined" - 2 "report.json does not exist."
verify "a damaged report" check - "$damaged" 2 "Failed to load"
verify "a damaged baseline" check "$damaged" "$joined" 2 "Failed to load"
verify "a new baseline" baseline - "$joined" 0 "Review and commit the file."
verify "an existing baseline" baseline "$lazy" "$joined" 2 "already exists."

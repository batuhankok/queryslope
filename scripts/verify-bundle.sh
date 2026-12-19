#!/bin/sh
# Checks the bundle for Maven Central before it is uploaded.
#
# Usage: scripts/verify-bundle.sh <central-bundle.zip> <version>
#
# The bundle must contain exactly the intended modules, each with a complete POM, sources, Javadoc,
# a signature and checksums. The check does not verify the signatures themselves.
set -eu

if [ $# -ne 2 ]; then
  echo "Usage: $0 <central-bundle.zip> <version>" >&2
  exit 2
fi

version=$2
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
unzip -q "$1" -d "$work"
group=$work/me/batuhan/queryslope

fail() {
  echo "The bundle is invalid: $1" >&2
  exit 1
}

pom_modules="queryslope-bom queryslope-parent"
jar_modules="queryslope-analysis queryslope-cli queryslope-core queryslope-jdbc queryslope-junit5
queryslope-maven-plugin queryslope-reporter queryslope-server queryslope-spring-boot-starter
queryslope-spring-boot-test queryslope-ui"

expected=$(echo "$pom_modules $jar_modules" | tr -s ' ' '\n' | sort)
actual=$(find "$group" -mindepth 1 -maxdepth 1 -type d -exec basename {} \; | sort)
[ "$expected" = "$actual" ] || fail "it contains these modules: $(echo "$actual" | tr '\n' ' ')"

require() {
  [ -s "$1" ] || fail "$(basename "$1") is missing"
  [ -s "$1.asc" ] || fail "$(basename "$1") has no signature"
  [ -s "$1.md5" ] || fail "$(basename "$1") has no MD5 checksum"
  [ -s "$1.sha1" ] || fail "$(basename "$1") has no SHA-1 checksum"
}

for module in $pom_modules $jar_modules; do
  prefix=$group/$module/$version/$module-$version
  require "$prefix.pom"
  for element in name description url licenses developers scm; do
    # The modules inherit these elements from the parent, except for their name and description.
    grep -q "<$element" "$prefix.pom" || grep -q '<artifactId>queryslope-parent</artifactId>' "$prefix.pom" ||
      fail "the POM of $module has no $element"
  done
  grep -q 'SNAPSHOT' "$prefix.pom" && fail "the POM of $module refers to a snapshot"
done

for module in $jar_modules; do
  prefix=$group/$module/$version/$module-$version
  for suffix in .jar -sources.jar -javadoc.jar; do
    require "$prefix$suffix"
  done
  unzip -Z1 "$prefix.jar" | grep -qx 'META-INF/LICENSE' || fail "$module has no license"
  unexpected=$(unzip -Z1 "$prefix.jar" | grep -vE '^(me/(batuhan/(.*)?)?|META-INF/.*)$' || true)
  [ -z "$unexpected" ] || fail "$module contains unexpected files: $unexpected"
done

echo "The bundle contains $(echo "$expected" | wc -l | tr -d ' ') modules of version $version."

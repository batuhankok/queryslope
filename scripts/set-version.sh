#!/bin/sh
# Changes the version of QuerySlope in the build files. A release version is also written to the
# documentation, which therefore always shows the latest release.
#
# Usage: scripts/set-version.sh <version>
set -eu

if [ $# -ne 1 ]; then
  echo "Usage: $0 <version>" >&2
  exit 2
fi
if ! echo "$1" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+(-SNAPSHOT)?$'; then
  echo "The version $1 is not of the form 1.2.3 or 1.2.3-SNAPSHOT." >&2
  exit 2
fi

cd "$(dirname "$0")/.."
case $1 in
  *-SNAPSHOT) set -- "$1" '*pom.xml' ;;
  *) set -- "$1" '*pom.xml' '*.md' ;;
esac
VERSION=$1
export VERSION
shift

git ls-files --cached --others --exclude-standard -- "$@" ':!CHANGELOG.md' | while read -r file; do
  perl -0pi -e '
    my $number = qr/\d+\.\d+\.\d+(?:-SNAPSHOT)?/;
    s{(<artifactId>queryslope-[\w-]+</artifactId>\s*<version>)$number}{$1$ENV{VERSION}}g;
    s{(me\.batuhan\.queryslope:queryslope-[\w-]+:)$number}{$1$ENV{VERSION}}g;
    s{(me\.batuhan\.queryslope["\x27]\)? version ["\x27])$number}{$1$ENV{VERSION}}g;
    s{(queryslope-cli-)$number}{$1$ENV{VERSION}}g;
  ' "$file"
done
echo "The version is $VERSION. Review the changes with git diff."

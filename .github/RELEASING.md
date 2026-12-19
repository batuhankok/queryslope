# Releasing

This guide is for maintainers. A release publishes 13 Maven modules to Maven Central, the Gradle plugin to the
Gradle Plugin Portal and the command line as a GitHub release. Published versions can never be changed or
replaced on Maven Central and in the Plugin Portal.

The tag `v<version>` starts [`release.yml`](workflows/release.yml). It stops for an approval before each registry, and
the upload to Maven Central and the GitHub release stay drafts until you publish them.

The workflow needs the environments `maven-central` and `gradle-plugin-portal` with a required reviewer and the
secrets that `release.yml` names. Extend the signing key before it expires with `gpg --edit-key <key ID>` and the
command `expire`, then send it to `keyserver.ubuntu.com` again.

## Prepare a release

1. Set the version. This also updates the examples in the documentation:

   ```bash
   scripts/set-version.sh 1.0.0
   ```

2. Rename the section "Unreleased" in `CHANGELOG.md` to `1.0.0 - <date>`, for example `## 1.0.0 - 2027-01-31`.
3. For the first release, remove the notes that nothing has been published from `README.md`,
   `docs/installation.md` and `docs/command-line.md`.
4. Refresh the screenshots if the dashboard changed, see [Contributing](../CONTRIBUTING.md#screenshots).
5. Run the checks in the next section.
6. Commit the changes as `chore(release): prepare version 1.0.0` and push them. Wait until the CI workflow of
   this commit succeeds.

## Rehearse it locally

This builds, signs and checks the same bundle without sending it. Use any key for which you know the
passphrase, for example a temporary one:

```bash
export MAVEN_GPG_KEY="$(gpg --armor --export-secret-keys <key ID>)"
```

```bash
read -rs MAVEN_GPG_PASSPHRASE && export MAVEN_GPG_PASSPHRASE
```

```bash
./mvnw clean deploy -Prelease -DskipTests -DskipITs -Dmaven.install.skip=true -DskipUpload=true
```

```bash
scripts/verify-bundle.sh target/central-publishing/central-bundle.zip 1.0.0
```

The last command requires the 13 modules with their sources, Javadoc, signatures, checksums and metadata, and
nothing else. The unpacked bundle is a Maven repository, so the consumers can be checked before the release:

```bash
unzip -q target/central-publishing/central-bundle.zip -d target/rehearsal
```

```bash
(cd queryslope-gradle-plugin && ./gradlew build -Pqueryslope.repository=../target/rehearsal)
```

```bash
scripts/verify-consumers.sh target/rehearsal queryslope-gradle-plugin/build/repository
```

## Publish

1. Tag the commit and push the tag:

   ```bash
   git tag --annotate v1.0.0 --message "QuerySlope 1.0.0"
   ```

   ```bash
   git push origin v1.0.0
   ```

   The job `verify` compares the tag, the version and the changelog, and runs the tests.
2. Approve the job `maven-central`. It uploads the bundle and waits until Maven Central has validated it.
3. Open <https://central.sonatype.com/publishing/deployments>, check the files of the deployment and select
   "Publish". Wait for the status "Published". This step is final.
4. Approve the job `gradle-plugin`. It stops if Maven Central does not serve the version yet. Run the job again
   after a few minutes in this case.
5. Review the draft on the releases page of the repository and publish it. It contains the command line as
   published on Maven Central, its signature, its checksum and the section of the changelog.

## Check the published version

```bash
scripts/verify-consumers.sh https://repo.maven.apache.org/maven2 https://plugins.gradle.org/m2 1.0.0
```

This runs the command line and both plugins in new projects with the published artifacts. Before the Plugin
Portal has approved the first version, the part for Gradle fails.

Continue with the next version afterwards. A snapshot version changes only the build files, so the
documentation keeps showing the released version:

```bash
scripts/set-version.sh 1.1.0-SNAPSHOT
```

## If something fails

| Situation | What to do |
| --- | --- |
| `verify` fails | Nothing was published. Delete the tag, fix the problem and tag the new commit. |
| Maven Central rejects the bundle | Nothing was published. Select "Drop" for the deployment, fix the problem and tag again. |
| A problem is found before step 3 | Select "Drop". The version can still be used. |
| A problem is found after step 3 | The version is used up. Fix the problem and release the next patch version. |
| The upload timed out | Look for the deployment in the portal first. Run the job again only if it does not exist. |
| `gradle-plugin` fails | Maven Central is complete. Run the failed job again. If the plugin itself has to change, release the next patch version of everything. |
| `github-release` fails | Both registries are complete. Run the failed job again after deleting an existing draft. |
| A secret became public | Revoke the token in the portal where it was created and replace the secret. Revoke the signing key with its revocation certificate and send it to the key server. |

Add a note to the GitHub release of a defective version and name the version that replaces it.

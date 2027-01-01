# Club 0.1.8 release checklist

1. Follow [verification](VERIFY.md) on the intended source revision. Include new files in the release tree, including language resources, Java classes, screenshots and tests. Exclude local logs and worlds.
2. Launch the packaged JAR for each version with the [release probe](VERIFY.md#testing-the-built-jar-and-local-multiplayer). Compare the reported hash with the release manifest.
3. Check [the changelog](CHANGELOG.md), [listing](MODRINTH.md) and [.github/discord-release.md](../.github/discord-release.md). Confirm the four filenames, metadata, licences and hashes.
4. Tagging a version can publish a GitHub release and trigger an announcement. Keep that action separate from local verification.
5. For 0.1.8 the release workflow runs the existing Modrinth publisher after verifying that the tag matches main. The manual workflow is available for retries. Review the project copy in `docs/MODRINTH.md` and the gallery filenames and game versions in `docs/modrinth-release.json`. Back up any previous images listed there. For a retry use **Publish to Modrinth** on main with the existing GitHub release tag. The action verifies the release files, skips identical versions, and replaces only the previous gallery entries listed in the manifest after the new covers are verified. Check the public files and Fabric API dependencies.

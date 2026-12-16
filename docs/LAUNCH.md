# Club 0.1.7 release checklist

1. Follow [verification](VERIFY.md) on the intended source revision. Include new files in the release tree, including language resources, Java classes, screenshots and tests. Exclude local logs and worlds.
2. Launch the packaged JAR for each version with the [release probe](VERIFY.md#testing-the-built-jar-and-local-multiplayer). Compare the reported hash with the release manifest.
3. Check [the changelog](CHANGELOG.md), [listing](MODRINTH.md) and [.github/discord-release.md](../.github/discord-release.md). Confirm the four filenames, metadata, licences and hashes.
4. Tagging a version can publish a GitHub release and trigger an announcement. Keep that action separate from local verification.
5. Modrinth uploads are manual. Verify each supported version and its Fabric API dependency before linking players to the files.

# Room schema exports

KSP is configured to export the current Room schema into this directory after the first successful Android build. CoinKeeper 0.3.0 uses schema version 3 and contains migrations 1→2 and 2→3 in `CoinDatabase.kt`.

The archive does not fabricate compiler-generated schema JSON. After a successful build, keep the generated `3.json` in source control. For formal migration tests, retain historical schema JSON exports from the matching older application versions when available.

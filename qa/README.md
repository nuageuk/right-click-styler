# Right Click Styler v1.2.1 regression tests

This branch is the v1.2.1 release plus the regression tests. The release build files, production code and version
remain unchanged; the added checks live only in this QA branch.

## Running the tests

You need Java 11 and network access to `repo.runelite.net` and Maven Central. From the repository root:

```bash
./gradlew -I qa/regression-tests.init.gradle test
```

On Windows, use `gradlew.bat` with the same arguments. Results are written to `build/test-results/test` and
`build/reports/tests/test/index.html`.

Expected result: **368 tests, 362 passed, 6 skipped, 0 failures, 0 errors.**

The six skips are expected. They are the `imageCache=false` cases of the parameterised `NativeSubmenuCycleTest`
(five tests) and `cacheOffNeverLooksUp[imageCache=true]`, each skipped by `assumeTrue` because it only applies to the
other parameter value.

The tests run on **Java 11 against RuneLite 1.13.9**. The init script adds JUnit 4.12, the RuneLite client and
RuneLite's jshell as test-only dependencies, and pins every RuneLite artifact to 1.13.9, including the plugin's own
`compileOnly` dependency, which `build.gradle` leaves at `latest.release` as the Plugin Hub template does. To try
another client, change `runeLiteVersion` in the init script.
The release build itself does not use the init script, so the plugin JAR contains no test classes or dependencies.

## What the tests cover

- Native submenu probing, exact-coverage resolution and the native fallback: `NativeSubmenuCycleTest`,
  `ExactCoverageResolverTest`, `ExactAuthorityGateTest`, `ProbeBufferReuseTest`, `LoggedAmbiguousReplayTest`
- Probe behaviour against golden fingerprints: `ProbeSemanticsGoldenTest` with `ProbeStressCorpus`
- Styled submenu image reuse: `SubmenuImageCacheTest`
- Renderer geometry, clipping, colours and opacity: `MenuRendererGeometryTest`, `MenuHeaderGeometryTest`,
  `RowClipTest`, `MenuRendererColourTest`, `MenuRendererOpacityTest`
- Overlay behaviour, target classification and event handling: `MenuOverlayTest`
- Themes, settings, import/export and upgrades from the released v1.0.0 settings: `ThemeManagerTest`,
  `RightClickStylerPanelTest`, `ReleasedUpgradeCompatibilityTest` (with the in-memory `RuneLiteProfileStore`)
- Mouse tooltip matching: `MouseTooltipOverlayTest`
- Mouse tooltip vertical centring, clipping and icons (issue #9): `MouseTooltipVerticalLayoutTest`
- Independent mouse tooltip font and size (issue #9): `TooltipTypographyTest`
- Upgrading from v1.1.0 to v1.2.0 data, with fixtures written by the v1.2.0 release: `V120UpgradeCompatibilityTest`
- Pixel references for menus (unchanged since v1.2.0) and tooltips (v1.2.1): `RenderingReferenceTest`
- Issue #2 button icons: foreground colours, scaling, copied feedback and rule removal in `RightClickStylerPanelTest`
- The three final v1.1.0 fixes: `SubmenuDirectionLayoutTest` (right-aligned submenu arrows and text alignment),
  `SqueezedTextSpacingTest` (RuneScape-font spacing in narrowed rows) and `WornItemTargetKindTest` (Custom Item
  colours for worn equipment)
- Issue #6 combined targets: `CombinedTargetColourTest` (inventory, worn and ground-item destinations, spell sources,
  third-party overrides, Game mode, copied and nested submenus) and the worn-target cases in `WornItemTargetKindTest`

The fixtures in `src/test/resources/com/rightclickstyler` contain menu geometry, pixel counts and synthetic settings
only. Settings are tested in memory; the tests never read or write a real RuneLite profile.

Pixel references that use the Sans and Serif fonts depend on the platform's fonts. They were captured on Windows, and
on a machine with different fonts the tests that check them are skipped, so the skip count there is higher than six.

## Notes

- `src/test/resources/logback-test.xml` is RuneLite's standard plugin-template logging file. Like any RuneLite
  plugin test run, it also appends to `~/.runelite/logs/client.log`. Some tests deliberately exercise failure
  paths, so warnings and stack traces in that log during a test run are expected.
- `./gradlew -I qa/regression-tests.init.gradle run` starts RuneLite in developer mode with the plugin loaded, as in
  the RuneLite plugin template. It is not needed for the tests.

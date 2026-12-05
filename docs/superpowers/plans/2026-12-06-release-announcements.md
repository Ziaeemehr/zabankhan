# Bundled release announcements

**Goal:** Ship offline announcements with releases; show unread news on Home and keep an archive accessible from Settings.

**Design:** Bundled, localized entries with stable IDs. A DataStore set tracks read/dismissed IDs independently of learning language. No network, push notification, dependency or version bump. Reuse EditorialCard, EditorialTopAppBar and existing locale resources. Opening the archive acknowledges the bundled entries; dismissing Home acknowledges only the displayed unread entries. Existing onboarding and external-open navigation stay intact.

**Implementation:**
- [x] Add announcement catalog and DataStore preferences, with tests for fresh install, persistence, newly added entries, empty catalogs and preservation of other settings.
- [x] Add a Home card and a scrollable archive reachable from Home and Settings, using the existing navigation and UI patterns.
- [x] Add English, Persian and French resources and short instructions for future release authors.
- [x] Review the diff, run the project verification gate with JDK 17, and check the debug app on fr_test if available. The user subsequently authorized committing and pushing this feature.

**Review focus:** Loading must not flash a previously dismissed card. Reading/dismissing must persist; future IDs must remain unread. An empty catalog must show no prompt. Cancellation must propagate and persistence errors must not silently claim success. Content must wrap and support RTL/LTR without horizontal menus.

**Proof:** Full project gate passed after polish with JDK 17: Android debug assembly, 912 Android tests, 906 iOS simulator tests, and iOS device debug-framework link. The four announcement tests passed on both platforms. On `fr_test`, `com.ziaee.zabankhan.debug` showed the Persian Home card, opened the archive from Home and Settings, and kept the prompt hidden after reading and restarting the app. Final APK reinstalled with data preserved. Physical-device and iOS UI testing were not performed.

**Polish:** Release label on Home, accessible section headings, keyed lazy archive entries, and a catalog-ID/label regression test. Final review confirmed unrelated workspace files are excluded from the feature commit.

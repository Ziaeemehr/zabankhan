# Release announcements

Prepend a `ReleaseAnnouncement` to `releaseAnnouncements` in `composeApp/src/commonMain/kotlin/com/ziaee/zabankhan/announcements/ReleaseAnnouncements.kt` for each release announcement. Give it a new, stable ID that is never reused, a release label (for example `1.5.0`), and title/body `StringResource`s. Add matching resource names to the English, Persian, and French Compose resource files. Keep older catalog entries and their resource strings so the in-app archive remains available; IDs already marked read stay read while new IDs appear as unread.

Home shows the newest unread announcement. Dismissing it acknowledges only that entry. Opening the archive acknowledges all bundled entries; the archive stays accessible from Settings. Announcements are bundled in the app, so adding or correcting their text requires a new release. Use a new ID if an updated announcement must be shown again.

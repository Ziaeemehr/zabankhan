# Privacy Policy

_Last updated: 29 December 2026_

Zabankhan is an Android and iOS app for learning languages through reading, listening and review. It has no ads, app-level analytics or crash reporting, and it needs no account. Only the optional weekly league creates one, without personal details unless you connect Google. Android’s bundled ML Kit SDK has its own diagnostics and usage reporting, described below. The developer does not receive your study data, except your weekly points if you join the league.

## What the app stores

Your imported texts, PDFs, videos and subtitles, saved vocabulary and meanings, highlights, reading positions, review history, study statistics, pronunciation results and settings stay in the app's storage. Translations and synthesized audio may be cached locally. An optional LLM API key is stored separately using Android Keystore encryption or the iOS Keychain, bound to this device. Uninstalling removes app storage; exported files and device backups may remain.

## When the app goes online

Services receive the information needed for the selected feature and standard network information, including your IP address. Their own privacy policies apply. Online voice is the initial voice setting; selecting the device voice avoids the Edge service. Translation can send selected text and surrounding context automatically when you open a word's meaning.

| Feature | Recipient | Information sent |
|---|---|---|
| Translation | Google Translate web endpoints, with MyMemory as fallback | Selected words, sentences or paragraphs and language pair |
| Optional LLM translation | The provider you choose: OpenRouter, DeepSeek, Qwen, Kimi or a custom HTTPS endpoint | Translation prompt, text/context, languages, model and API credential |
| Online read-aloud | Microsoft Edge online voice service | Text to speak, voice and language |
| Device read-aloud | The installed system speech engine | Text and language; network use depends on the engine and installed voice |
| Pronunciation/shadowing | Android SpeechRecognizer service or Apple Speech | Microphone audio and recognition language. iOS requests on-device recognition when supported; recognition may otherwise use the platform provider's servers. Android behavior depends on the installed service. |
| Dictionary links | The dictionary selected for the learning language, such as WordReference, B-amooz, Glosbe, Cambridge, Larousse, Linguee, Reverso, Wiktionary, Merriam-Webster, Vajehyab or Abadis | Lookup word in a browser request |
| News and reading content | RFI, franceinfo, VOA, BBC, Vikidia, Simple English Wikipedia and article sources you open | Feed, search or article request; search terms if entered |
| YouTube | YouTube/Google, including the embedded IFrame player and caption endpoints | Video/channel identifiers, playback requests, caption language; the embedded website may use its own storage and network requests |

Android ML Kit may send Google device/app information, installation identifiers and performance/usage metrics for diagnostics and analytics. It processes OCR images and recognition results on-device. See [Google’s ML Kit disclosure](https://developers.google.com/ml-kit/android-data-disclosure). This SDK behavior applies to both Android flavors, independently of the developer.

PDF rendering and OCR use local libraries (Android PDFBox/ML Kit bundled recognition; Apple PDFKit/Vision). Local video and imported subtitles are processed on the device. Microphone audio is used for speech recognition and is not saved by Zabankhan as recordings; recognition services may process it under their own policies.

## Voluntary Android feedback

In Android builds with feedback enabled, you can send a report directly from
the app. Zabankhan sends the message, its category, the app version and a random
report ID to the developer's private Cloudflare inbox. An email address is
included only if you enter one, so the developer can reply. No account is
required. Cloudflare handles network information such as the IP address for
rate limiting. The feedback inbox stores the submitted fields and receipt time.
The Home invitation uses a local visit count.

## Optional weekly league

The league compares your weekly points with other learners. Nothing is sent before you join. You can join with one tap, without an account: the server then creates a random guest account that only your device can open. Or you sign in with Google, at once or later, to keep your league account when you change devices. The app then asks Google only for proof of identity, not for access to your Google Drive or other data. This proof can contain your Google account id, email address, name and picture, depending on the platform. The league server checks it and does not keep it.

The server is run by the developer on Cloudflare. It stores:

- for a guest, a random key; with Google, a keyed hash of your Google account id, not your email, name or picture
- the emblem and color you chose
- a name, only if you write one, and which members of your friend groups have hidden it
- your points for each week, kept for eight weeks
- a hash of your sign-in session, valid for 180 days and renewed while a guest account is in use
- the friend groups you create or join

Other learners in your weekly group and your friend groups see the emblem and the points. A name you wrote is shown only to your friend groups, never to strangers in your weekly group. Any member can hide a name; when two do, nobody else in your groups sees it. Older app versions offered a list of first names instead; a name picked there stays as chosen until you change your profile or join again in a newer version. Your texts, words and review history are not sent. Cloudflare handles network information such as the IP address, also for rate limiting.

You can pause the league or delete your league account at any time under League settings. Deleting removes all of the above from the server at once; Cloudflare's automatic recovery copies of the database expire within 30 days. Leaving the league as a guest also deletes the account. A guest account whose app was removed can no longer be opened by anyone; it is deleted within about a week after its session expires, at most 180 days after its last use. If you removed the app and used Google, install it again, join with the same Google account and delete the account there.

## Backups

Local ZIP backups contain the database (texts, vocabulary, history and statistics, and the last league table with your group codes, but not the league sign-in), settings **excluding the LLM API key**, imported PDFs and videos/subtitles. After restoring, re-enter your API key. They are not encrypted by the app. Keep them private. Automatic local snapshots retain the five newest successful backups; exported copies remain where you put them.

Android's system backup is enabled for eligible app data. Cache/no-backup directories are excluded by Android; our rules also exclude the preferences file and the separate encrypted credential preferences, automatic backup archives and restore staging. Android device backup is managed by the operating system and your chosen backup provider.

On iOS you can share a backup to Files, including iCloud Drive if you choose. Optional direct Google Drive backup is available in the Android Play flavor and configured iOS builds; it is unavailable in the Bazaar flavor. After you connect Google Drive, manual backup sends the same unencrypted ZIP to your own hidden Google Drive app folder. Only the drive.appdata permission is requested: the app cannot browse your other Drive files. The developer cannot access these backups. Google receives the backup contents and normal network information under its own privacy policy. The five newest app backups are retained; older app backups are deleted after a successful upload. Restore downloads a selected backup and asks for confirmation before replacing local data. Disconnect revokes authorization but does not delete existing Drive backups; you can manage the app’s hidden data through Google Drive settings. iOS stores its refresh credential in the device Keychain; this may survive uninstall. Files you export are managed by the destination service; removing the app does not remove those copies. The operating system may also back up app data according to your device settings.

## Permissions

- Internet/network state: online translation, voice, content and video; network state is also used by Android background work.
- Microphone and Apple speech recognition: pronunciation and shadowing, after platform permission is granted.
- Notifications: optional review reminders. Denying permission does not prevent reading or review.
- Receive boot completed: reschedule Android reminders/background work after restart.
- Wake lock and foreground-service permissions inherited from WorkManager: scheduled local backup work. There is no continuous background microphone recording.

Files are selected through system pickers; the app does not request broad storage access. Android does not permit cleartext HTTP connections. No tracking permission is requested.

## Children

The developer collects contact information only when it is voluntarily provided and does not knowingly collect personal information from children. Online services have their own terms and age requirements.

## Changes

Policy updates will be published here with a revised date.

## Contact

Send feedback from the Android app when available, or open a public issue at <https://github.com/Ziaeemehr/zabankhan/issues>. Do not include private texts, API keys or backups in public issues.

The dictionary panel loads the selected provider’s website in an embedded browser; the looked-up word is sent to that provider.

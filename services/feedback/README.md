# Android feedback inbox

The release build enables **Send feedback** on Home and in Settings when the
HTTPS endpoint is configured. The invitation appears on the third distinct day
the Android user visits Home, for that day only. Opening the form or dismissing
the invitation ends the invitation. The visit counter is local.

## Deploy

From this directory, sign in with Wrangler and create a private D1 database.

```sh
npx wrangler login
npx wrangler d1 create zabankhan-feedback
```

Copy the database ID from Wrangler into `wrangler.toml`, then apply the schema
and deploy the Worker.

```sh
npx wrangler d1 migrations apply zabankhan-feedback --remote
npx wrangler deploy
```

Set the repository Actions variable `ZABANKHAN_FEEDBACK_ENDPOINT` to the Worker
HTTPS URL with `/feedback` appended. For a local Android build, set the same
environment variable before running Gradle. The endpoint URL is public and the
Worker's database is accessible through the maintainer's Cloudflare account.

## Review and reply

Open the `zabankhan-feedback` database in the Cloudflare dashboard and run this
query in its console.

```sql
SELECT received_at, category, app_version, message, email
FROM feedback ORDER BY received_at DESC LIMIT 50;
```

Reply directly by email where the sender provided an address. The endpoint
accepts submissions only. The Worker uses the connection IP for rate limiting
and stores the feedback fields, a report ID, and the receipt time in D1.

## Verify

```sh
node --test worker.test.mjs
```

On an Android debug build using a test endpoint, send one report with an email
and another with the email field blank. Verify both rows in D1. With the device
offline, confirm the form keeps its text after an unsuccessful send. Check that
Home still offers feedback after the invitation is dismissed.

# Staging runbook

Both editors now have optional Google sign-in through Supabase Auth. Setup steps are in [docs/AUTH_SETUP.md](../docs/AUTH_SETUP.md) and every request is listed in [docs/NETWORK.md](../docs/NETWORK.md). The `supabase/` folder holds the migration, the `delete-account` Edge Function and CLI config (`supabase --workdir infra â€¦`). The Cloudflare notes below remain an unprovisioned experiment.

## Public edge

1. Record the current zone export, proxied status, TTLs, cache rules, host routing and certificate chain. Obtain a separate approval for a staging zone and check plan limits. Use the existing site origin only if it accepts the staging hostname and proxying. The JSON is an example for review, not an API payload.
2. Replace both .invalid names in a private copy. Validate the origin certificate for the staging host, then enable [Full (strict)](https://developers.cloudflare.com/ssl/origin-configuration/ssl-modes/full-strict/). Require HTTPS. Keep Supabase, mail, native callbacks and private services outside the proxy.
3. Cache only anonymous GET/HEAD requests for the listed public assets. Bypass query strings, credentials, cookies, private responses and Set-Cookie. Do not cache update metadata. Apply plan-supported WAF rules and bounded request rates to the public site. Never challenge OAuth or API traffic.
4. Check TLS, redirects, 404s, all site links, cache hits on assets only and misses on sensitive paths. Before public downloads require a signed package, a signed versioned manifest and verified SHA-256. Require user initiation. No update service ships here.
5. On origin errors, unexpected caching or authentication interference, disable the new rules, purge affected cached objects, restore prior records, proxy settings and routing, and verify certificates and responses again. No paid plans, Workers, R2 or production changes.

## Optional account development

Keep NEXCUT_AUTH_ENABLED=false and NEXCUT_SYNC_PREFERENCES=false. Reserve SUPABASE_URL and SUPABASE_PUBLISHABLE_KEY for future client configuration. No client secrets. For isolated development use a disposable local Supabase stack with anonymous sign-ins disabled. Apply only the migration under supabase/migrations to that local stack. Do not link a hosted project.

Run the isolated SQL test by copying supabase/ into a temporary folder and running these commands there.

    npm install --ignore-scripts --no-audit --no-fund --save-exact @electric-sql/pglite@0.6.3
    node supabase/isolation.mjs

This simulates auth.uid() in an in-memory Postgres instance. Repeat against a disposable local Auth and Data API using a guest, two independent Google users and expired sessions before enabling accounts. Verify opt-out blocks all sync attempts and a logged-out editor retains local projects. See [RLS](https://supabase.com/docs/guides/database/postgres/row-level-security).

A future auth build needs a separately approved Google OAuth client, exact callback registration and an approved provider configuration. Use system browser PKCE with single-use verifier and state on Windows, Credential Manager with nonce checks or verified app links on Android. Use DPAPI or Keystore-backed storage. Test cancellation, refresh, sign-out, wrong state and offline startup. Require separate opt-in for theme and preferred resolution. A reauthenticated server operation must check the current session, revoke sessions, erase owned rows and delete the account. Cascade alone does not revoke a session. Document provider logs and actual retention before activation.

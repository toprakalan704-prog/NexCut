# Sign-in setup

Cutvia signs in through the user's own Home Cloud server, not through a service run by this project. Set up Google,
Microsoft and email there: see `cloud/README.md` in the Ozvia repository. Both apps use the same server, with a
separate data file per app.

- Return links: `cutvia://login` on Android, `http://127.0.0.1:53682` to `53684` on Windows.
- Client secrets and mail keys go only in the server's `config.json`. Never commit them.
- Links for the consent screens: `https://nexcutstudio.vercel.app/privacy` and `/terms`.

The earlier Supabase sign-in is gone from both apps and the website. `supabase/` files, if present, are history.

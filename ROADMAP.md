# Current milestones

**Studio 0.5.0-dev** · Validate keyboard navigation with a screen reader, verify software-only and non-Intel hardware export on a second Windows 11 PC, review worker containment and prepare a signed release process.

**Mobile 0.1.0-alpha03** · Test on physical Android hardware using owned media (`docs/TESTS.md`). Cover transient and persisted document grants, live scrub, trim, original/music audio levels, HDR-to-SDR tone-mapping, rotation during active render, cancellation, low storage, draft recovery and MP4 playback. Keep production signing and public APK distribution pending explicit approval.

**Website** · Static status and documentation pages are live at `https://nexcutstudio.vercel.app/` with strict CSP (`style-src 'self'`) and no binary downloads. Finalize custom domain, distribution license and signed checksum verification before publishing any release links.

# Milestones

**Ongoing · W1 hardening.** Test on a second Windows 11 machine, including a system without Intel graphics. Verify retry on physical non-QSV hardware. Evaluate lower-latency previews, measure display presentation, check VFR sync, real disk exhaustion, cross-drive interruption, scaling, contrast and screen-reader navigation. Improve relinking, stacked undo and long titles. Test isolation and output handling before accepting untrusted media.

**W2 · implemented in 0.3.0.** See docs/AUDIO.md. Further work includes gain automation beyond linear fades, relinking, and playback tests with more codecs.

**W3 · local preview 0.4.0.** See docs/BROWSER.md. Version 0.4.1 tested live search, cookie revocation, pointer navigation and cleanup after editor termination. Version 0.4.2 covers credit persistence, consent, native Save and cancellation. Extend coverage to direct reader termination, managed networks, screen readers and keyboard navigation. Review worker isolation before wider adoption.

**W4–W5 · privacy controls.** Separate the private browser from the acquisition workflow. Verify session isolation, permissions, strict cookies and temporary exceptions. Add read-only adapter diagnostics and browser-first filtering with maintained lists, scope, rollback and clear failure states. Require consent and tested restoration for encrypted DNS. Defer packet drivers and GoodbyeDPI pending separate review. Keep Creator, Gaming and Protection modes on demand.

**W6–W7 · performance and distribution.** Extend installer coverage, optimize memory and graphics, complete SBOM and licensing, decide name and signing. Prepare static documentation, privacy, release information and verified links for approved GitHub hosting. Check CI budget before enabling. Do not publish or buy certificates without approval. Keyframes, masks, compositing, chroma key, grading, captions, 60 fps and 4K remain later work.

// Account deletion on the website: Google sign-in through Supabase (OAuth with PKCE), then
// the same delete-account Edge Function the apps call. No libraries, no cookies. The PKCE
// verifier sits in sessionStorage only until the redirect comes back; tokens stay in memory.
"use strict";
(() => {
  const config = window.NEXCUT_ACCOUNT;
  const $ = (id) => document.getElementById(id);
  if (!config || !$("start")) return;

  const home = `${location.origin}/delete-account`;
  const storeKey = "nexcut.pkce";
  const panels = ["start", "confirm", "done", "busy", "problem"];
  let accessToken = null;

  function show(id) {
    for (const p of panels) $(p).hidden = p !== id;
    const heading = $(id).querySelector("h2");
    if (heading) { heading.tabIndex = -1; heading.focus(); }
  }

  function fail(message) {
    $("problem-text").textContent = message;
    show("problem");
  }

  function base64url(bytes) {
    let s = "";
    for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
    return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  }

  async function api(path, options) {
    const response = await fetch(config.url + path, {
      ...options,
      headers: { apikey: config.key, "Content-Type": "application/json", ...(options.headers || {}) },
      cache: "no-store",
      credentials: "omit",
      referrerPolicy: "no-referrer",
    });
    let body = null;
    try { body = await response.json(); } catch { /* empty body */ }
    return { ok: response.ok, status: response.status, body };
  }

  async function signIn() {
    const verifier = base64url(crypto.getRandomValues(new Uint8Array(48)));
    const challenge = base64url(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier)));
    sessionStorage.setItem(storeKey, verifier);
    const query = new URLSearchParams({
      provider: "google",
      redirect_to: home,
      code_challenge: challenge,
      code_challenge_method: "s256",
    });
    location.assign(`${config.url}/auth/v1/authorize?${query}`);
  }

  async function finishSignIn(code) {
    const verifier = sessionStorage.getItem(storeKey);
    sessionStorage.removeItem(storeKey);
    if (!verifier) return fail("This sign-in link has expired. Start again.");
    show("busy");
    const result = await api("/auth/v1/token?grant_type=pkce", {
      method: "POST",
      body: JSON.stringify({ auth_code: code, code_verifier: verifier }),
    });
    if (!result.ok || !result.body?.access_token) return fail("Sign-in didn’t complete. Start again.");
    accessToken = result.body.access_token;
    $("who").textContent = result.body.user?.email || "your Google account";
    $("understand").checked = false;
    $("delete").disabled = true;
    show("confirm");
  }

  async function deleteAccount() {
    if (!accessToken || !$("understand").checked) return;
    show("busy");
    try {
      const result = await api("/functions/v1/delete-account", {
        method: "POST",
        headers: { Authorization: `Bearer ${accessToken}` },
        body: "{}",
      });
      if (!result.ok) {
        return fail(result.status === 401
          ? "Your sign-in expired. Start again and sign in once more."
          : "We couldn’t delete the account. Nothing was changed. Try again later or email us.");
      }
      accessToken = null;
      show("done");
    } catch {
      fail("We couldn’t reach the server. Check your connection and try again.");
    }
  }

  async function cancel() {
    const token = accessToken;
    accessToken = null;
    if (token) {
      try { await api("/auth/v1/logout?scope=local", { method: "POST", headers: { Authorization: `Bearer ${token}` } }); }
      catch { /* signing out is best effort; the token expires on its own */ }
    }
    show("start");
  }

  $("sign-in").addEventListener("click", () => signIn().catch(() => fail("Couldn’t start sign-in.")));
  $("understand").addEventListener("change", (e) => { $("delete").disabled = !e.target.checked; });
  $("delete").addEventListener("click", deleteAccount);
  $("cancel").addEventListener("click", cancel);
  $("retry").addEventListener("click", () => show("start"));

  // Coming back from Google: ?code=… on success, ?error=… (or #error=…) otherwise.
  const params = new URLSearchParams(location.search);
  const hash = new URLSearchParams(location.hash.slice(1));
  const code = params.get("code");
  const error = params.get("error") || hash.get("error");
  if (code || error || location.hash) history.replaceState(null, "", "/delete-account");
  if (code) finishSignIn(code).catch(() => fail("We couldn’t reach the server. Check your connection and try again."));
  else if (error) fail(error === "access_denied" ? "Sign-in was cancelled." : "Sign-in failed. Start again.");
  else $("start").hidden = false;
})();

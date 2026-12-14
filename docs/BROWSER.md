# Media Hub · Windows preview 0.4.2

Open **Media Hub** from the bin or press **Ctrl+D**. Choose a public HTTPS address or type search terms. Search uses DuckDuckGo's HTML endpoint. Interactive results, challenges, sign-in pages, non-UTF-8 content and dynamically generated links may fail. Paste a direct media URL if you already have one. Check the displayed domain. Only use trusted sources.

1. Follow a direct media link or paste one and press Enter. Select **Send to Studio**. The reader closes.
2. Choose the original format or a conversion. Optionally record the creator, license and allowed uses. Confirm that you own the file or have permission to download and reuse it. Keep the original license evidence separately. A creator-enabled save alone does not grant remix or commercial rights. Use official exports for protected services.
3. Click **Choose destination** and choose a new filename. Cancelling the picker returns to the review window. Existing files cannot be replaced. Supported originals are MP4, MOV, MP3, WAV, FLAC, M4A, JPEG and PNG. The format menu offers WAV or MP3 conversion for other audio-bearing formats and 720p MP4 for MOV. Conversion uses the editor's 16:9 render settings. No archive, stream extraction or DRM support.
4. Cancel with Escape. Pause appears when the server advertises byte ranges and a strong ETag. On resume the server must return a matching identifier, 206 response, exact byte interval and total length. Retry starts over. Transfers time out after 15 minutes including pauses.
5. A successful import adds a bin item. An empty timeline receives the first clip. Save the project and keep the downloaded file in place. Dismissing the recovery replacement prompt preserves the existing draft and leaves the validated local file available for manual import.

## Credit records

Select a media bin item and click **Project credits** or press **Ctrl+K**. Add or edit attribution, license and permitted uses for a local or downloaded asset. Saving a credit updates the recovery draft. Undo and redo apply to these changes. Save a project copy to keep the notes. Media Hub records the source domain only. No automatic rights verification takes place. Enter required credits in the work or accompanying materials as the license requires. Studio leaves them out of exported media.

## Boundaries

Discover runs in another user process. AngleSharp parses at most 1 MiB of uncompressed HTML without fetching resources. The app encodes selected text and creates opaque link IDs. Only the app-built document and a blank page are permitted in the WebView2 control. An intentional link activation is routed through the native host. Network resources, scripts, permissions, context menus, popups, external scheme launches, frames, browser downloads, host objects and web messages are disabled. The host reads no project. Standard output carries the selected address to Studio, which checks policy again. Neither host has a restricted Windows token. Use only trusted material.

Transfer checks public DNS results and connects to the checked addresses. It accepts HTTPS on port 443 with system certificate validation, no proxy, user information or ambient authentication. At most four redirects are allowed. Media must keep its original authority and extension. Downloads require a known length up to 256 MiB, allowed MIME and signature, local probe, and decode or conversion. Server filenames are ignored. The user selects a new local path. NTFS destinations receive Internet zone metadata. Staging uses random names and a non-overwriting rename. Failures after the rename can leave an approved file without a project entry.

Clear session discards tabs, page cookie exceptions and history and requests WebView2 data clearing. Sessions use a fresh InPrivate profile. Page exceptions apply to one authority across tabs and can be revoked. Media transfers never use those cookies. Search and sites see network requests. This reader does not guarantee anonymity or eliminate tracking within a page. See PRIVACY.md and SECURITY.md.

[Microsoft WebView2 security guidance](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/security) · [WebView2 user data](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/user-data-folder)

The results view lists distinct HTTPS destinations and available descriptions from DuckDuckGo HTML results. Search is best effort. Typed terms go directly to that service. The reader watches an editor-owned input pipe for closure so an unexpected editor exit triggers normal profile cleanup. An abrupt exit of the reader itself or a locked profile can still leave temporary data.

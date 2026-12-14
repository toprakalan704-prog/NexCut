# Local preview privacy

NexCut has no account, analytics SDK, advertising, cloud processing, AI worker or upload feature. The optional Media Hub makes network requests. Media stays on the selected disk. The app starts FFmpeg and FFprobe only for local jobs. Windows itself and any independently configured backup or sync software can process files. Select a non-synced folder for sensitive work.

Projects contain absolute source paths, media metadata, titles and edit decisions. Treat them as private. The latest applied edit is stored under %LOCALAPPDATA%\NexCut\Studio\recovery.nexcut. Closing the app leaves recovery available. To erase it, close NexCut and delete that one file. The installer leaves user projects and recovery alone. A temporary proxy and worker files can remain after interruption. Startup removes recognized scratch files. For exports on a different drive, check export folders for orphan .nexcut-<id>.mp4 files after a crash. Check ownership before removal.
No automatic external diagnostics. Review filenames and paths before sharing errors. Windows can cache extracted runtime components. Network isolation has not been verified with packet capture.

Audio Lab stores mix settings and source references in the same local project. A temporary stereo WAV for the preview is read locally for waveform display. It is removed on close or during the next startup cache sweep. Temporary room coefficients and procedural overlays are created only for a render. Exports remain where you save them.

## Optional Media Hub

The reader opens a local introduction. Search terms go to DuckDuckGo. Browsing and importing expose the IP address, requested path, query and headers to the chosen servers and redirect destinations. Avoid private links, signed URLs, credentials and sensitive search terms. Embedded requests and page scripts are blocked. First-party cookie permissions are off by default and last only in that reader session. The selected URL passes over a local pipe to the editor. Studio records the source domain in project credits and omits the full download URL. Anything you type in the optional creator, license and reuse fields is stored verbatim after trimming in the project and recovery draft. Avoid private links or secrets. Credit notes are excluded from media exports. The downloaded file and its path remain local. No upload is needed. The WebView2 Runtime and Windows have their own settings and service traffic.

Clear session resets the reader. Closing disposes the temporary WebView2 profile and attempts to remove its random NexCut-GUID folder under the Windows temporary directory. A crash or locked files can leave remnants, including incomplete .nexcut-…-import files at your chosen destination. Review ownership before removing anything. Private mode does not hide network requests from providers.

Since 0.4.1 a reader opened from Studio also exits if the editor process disappears. The crash test verified removal of the test profile. Direct reader termination or a system crash can still interrupt cleanup.

## Local processing in 0.4.3

The editor starts a temporary worker with a minimal environment for local probes and renders. Inputs remain on disk. No remote processing or new tracking was introduced. The worker can still read accessible local files. Network isolation has not been independently established. No system DNS, proxy or filtering settings change.

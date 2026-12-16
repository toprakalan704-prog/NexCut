# NexCut UI/UX audit and plan · 16 December 2026

Inputs: the owner's reference pack (6 Alight Motion and 6 CapCut tablet captures, `Reference_Index.csv`, `NexCut_Visual_Reference.pdf`) and the brief `Claude_Opus_5.5_Prompt.md`. The pack lives outside the repository. No reference image, logo, layout or asset is copied into NexCut.

## Baseline (inspected before any change)

| | NexCut Mobile | NexCut Studio |
|---|---|---|
| Root, stack | `app/` + `core/`; Kotlin, Compose Material 3, Media3 (ExoPlayer preview, Transformer export) | `windows/`; .NET WPF, bundled ffmpeg engine, separate Media Hub process |
| Version found | 0.2.0-alpha03-rev3, versionCode 10 (brief said 0.1.0-alpha02: outdated) | 0.5.0-dev (matches the brief) |
| Branch | `claude/rev3-foundation`, clean except the owner's uncommitted `site/release.config.json` | same |
| Build and tests | `verify.ps1` passed on the previous commit (clean worktree) | `windows/Test.ps1` 121 PASS earlier on 16 Dec |

### What the references suggested, against what NexCut had

| Reference principle | NexCut before this pass | Verdict |
|---|---|---|
| Project-first home, obvious create action (AM 01, 03) | Home with New project, local project cards, empty state | Already met on phones. Landscape tablet showed a 640 dp strip |
| Dark workspace, playback strip, clear playhead (AM 05) | Matches, gold playhead | Met in portrait |
| Contextual drawer that keeps the workspace visible (AM 06) | A tool panel **replaced** the timeline | Gap |
| Adaptive tablet landscape (brief) | Phone column stretched: preview about 512 dp wide on a 1280 dp screen | Gap |
| Phone landscape (brief) | **Bug:** the timeline was not reachable at all (zero-height scroll area) | Broken |
| Settings hierarchy with help, licences, cache, version (CapCut 05, 06) | Account, Updates, Projects, a version line | Partial: no storage figures, help or licences |
| No AI hub, credits, promo inbox, profile-first navigation, renewal prompt, default ending, auto upload (CapCut 01–04, 06) | None present | Met; keep it that way |

## This pass: implemented and verified

1. **Adaptive editor** (`EditorScreen.kt`, `editorLayout()`):
   - Portrait: unchanged.
   - Wide (landscape and ≥ 720 × 560 dp): the preview fills its pane, the tool inspector opens beside it (380 dp), and the timeline stays full width underneath.
   - Side (landscape below that): preview and transport on the left; timeline or tool and the tool bar on the right. Fixes the unreachable timeline on phones held sideways.
   - `EditorLayoutTest` pins the thresholds.
2. **Playhead survives rotation** (`EditorSession.kt`): the position is saved and restored after the new player loads the media. Edits and undo history already lived in the ViewModel.
3. **Settings** (`SettingsSheet.kt`), reorganised:
   - Account: optional, unchanged.
   - Privacy & network: plain statement of when the app goes online; the update switch now lives here.
   - Projects & storage:
     - sizes measured from disk (projects folder, temporary folder);
     - Clear temporary files: refuses while a render or check runs, keeps a finished render that is waiting for review, never touches projects or source media (core `clearTemporary`, `StorageTest`).
   - Help: six offline how-tos for existing tools only.
   - About: version, and open-source licences read from each library's POM (`Notices.kt`). `NoticesTest` fails if a dependency group is added without a notice.
4. **Home on wide screens:** project cards two per row from 840 dp.
5. **Version:** 0.2.0-alpha03-rev4, versionCode 11, so test builds can be told apart.

## Capability matrix (Mobile)

| Area | State | Evidence |
|---|---|---|
| Create, open, duplicate, delete, earlier versions | Implemented | Home renders, `Drafts` tests |
| Trim (handles and slider), split, delete clip, undo, redo | Implemented | core tests (`SplitRedoTest`, `RemoveClipTest`), renders |
| Text title, music, levels, speed, fit or fill | Implemented | unit tests, renders |
| Portrait phone, landscape phone, landscape tablet layouts | Implemented, render-verified only | `editor*.png`, `EditorLayoutTest` |
| Rotation keeps edits, undo and playhead | Implemented, not device-tested | code review, ViewModel |
| Storage figures and safe clearing | Implemented | `StorageTest` |
| Export 480p, 720p, 1080p, 4K, 24–120 fps, gated by the phone's encoder | Implemented, **not tested on a physical phone** | `ExportPlan` tests |
| Export 1440p | Planned (Windows has it, Android does not) | `ExportPlan.sizes` |
| TalkBack labels on new controls | Implemented, not tested with TalkBack running | semantics in code |
| Stylus, keyboard, mouse | Untested | |

Windows capability is recorded in `STATUS.md` (Rev 3 foundation section). Studio code was not changed in this pass.

## Backlog (prioritised)

| # | Item | Effort | Risk | Acceptance |
|---|---|---|---|---|
| P0 | Physical-device pass of this build: rotate mid-edit, landscape trim drag, export and A/V check on a mid-range phone and a tablet | 1 day (owner hardware) | Layout looks right in Robolectric but feels wrong to the touch | Checklist in `docs/android/README.md` passes; findings filed |
| P1 | Android 1440p export tier behind the same encoder check | S | Encoder claims support but fails mid-render | Option appears only when supported; 1440p file verified with ffprobe on a device |
| P1 | Settings render test with a fake account (no network) | S | None | `settings.png` in `docs/renders` |
| P1 | Windows: about box with licences and storage/cache figures, matching Mobile | M | Touching dialogs covered by `Test.ps1` | `Test.ps1` still 121+ PASS; new check for the about box |
| P2 | Optional first-run tips (dismissable, offline), replacing nothing | S | Nagging | Shown once, never blocks editing |
| P2 | Wide layout for the export sheet (two columns) | S | | Render at 1280 × 800 |

## Stage 2 proposals (not implemented, need a separate go-ahead)

In order of fit with the current renderer:

1. Contextual "add layer" sheet (text, music; later shapes).
2. Per-layer transform: position, scale, opacity.
3. Keyframes with easing for those properties.
4. Transitions between split clips.
5. A reusable local preset format.
6. A documented NexCut project interchange file.

Alight Motion XML compatibility is not promised: it needs a feasibility and licensing review first. Masks, blending and motion blur come after keyframes. Any tutorials or samples must use original media.

# NexCut brand tokens

Source of truth for both apps and the website. Windows reads them from `windows/App.xaml`.

| Token | Hex | Use |
|---|---|---|
| Signature Gold | `#F2C36F` | Primary action (Export, Apply), selected clip, playhead, section labels on dark |
| NexCut Purple | `#8545E8` | Secondary action (Import, Play), selection in lists, progress |
| Deep Purple | `#24123F` | Text on gold, brand surfaces |
| Workspace Dark | `#11111B` | Window background (dark theme) |
| Primary White | `#F4F3F7` | Text on dark |
| Utility Cyan | `#38BDF8` | Audio waveforms, keyboard focus |

Contrast notes:
- Gold on Workspace Dark and Deep Purple on Gold both pass WCAG AA for normal text.
- Gold on white does not pass. The light theme uses `#6B3FC4` for section labels instead.

Logo: the Studio title bar uses a two-part N mark (gold left stroke and diagonal, purple right stroke) drawn as vector paths (`MarkGold`, `MarkPurple` in `App.xaml`). It is never burned into exported video.

Open decision: the Android launcher icon on the rev2 branch is gold scissors on deep purple (reference 08), while Studio uses the N mark. Pick one symbol for both before release.

# Cutvia brand

Source of truth for both apps and the website: white, green, black and dark blue. Ozvia uses the same palette.
Values live in `windows/App.xaml`, `app/.../ui/theme/NexCutTheme.kt` and `site/site.css`.

| Token | Dark | Light | Use |
|---|---|---|---|
| Ground | `#05080F` | `#EEF2F8` | Window background |
| Panel | `#0B1424` | `#FFFFFF` | Cards and panels |
| Field | `#17253F` | `#E3EAF4` | Inputs and quiet buttons |
| Line | `#2B4066` | `#D3DDEB` | Borders |
| Ink | `#F6F9FD` | `#0B1424` | Text |
| Muted | `#A3B3CC` | `#4A5B76` | Secondary text |
| Green | `#2FD08C` | `#087F52` for text | Main action, selection, playhead |
| On green | `#04160E` | `#04160E` | Text on green |
| Navy | `#1D4A86` | `#1D4A86` | Second action, title clips |

**Fonts:** Manrope for headings, Inter for everything else. Both are SIL OFL 1.1 and ship with their licence text.

**Logo:** a cut frame (white) and a play triangle (green) on a navy tile. `design/icon/make_icon.py` draws every
size for Android, Windows and the website from one set of shapes. It is never burned into exported video.

**Sample footage:** `docs/sample/*.jpg` are our own drawings, used in tests and screenshots.

Cutvia was called NexCut until December 2026. The package name `dev.nexcut.studio`, the `.nexcut` file type and
`%LOCALAPPDATA%\NexCut\Studio` keep the old name so existing projects still open.

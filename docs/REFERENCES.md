# Cutvia v2 — Product & Interaction References

Studied directly from official CapCut and Alight Motion documentation, UI walkthroughs, and YouTube tutorials before designing Cutvia v2 (`redesign/editor-v2`).

**Originality Policy:** Cutvia studies workflow ergonomics, information hierarchy, and motion-editing patterns from these references. Cutvia **never** copies icons, logos, brand colors, illustrations, preset artwork, or exact screen layouts from any other app. Every asset, glyph, palette, and component in Cutvia is original, free, local-first, and ships with zero Pro crowns, paywalls, watermarks, or ads.

---

## 1. Official CapCut References (Mobile & Desktop)

| # | Area | Source | Concrete Ideas Adapted for Cutvia |
|---|---|---|---|
| 1 | **Desktop 4-Zone Studio Architecture** | [CapCut Desktop Tutorial: Edit Videos on PC (2026 Guide)](https://www.capcut.com/resource/capcut-desktop-tutorial) | Four clear panes without form clutter: **Media & Creative Assets** (top-left), **Program Monitor** with ratio/guides/transport (top-center), **Context-Sensitive Tabbed Inspector** (top-right, hiding irrelevant controls until a clip is selected), and **Full-Width Multi-Track Magnetic Timeline** (bottom). |
| 2 | **Keyframe Workflow & Diamond Triggers** | [How to Add Keyframes in CapCut for Controlled Movement](https://www.capcut.com/features/how-to-add-keyframes-in-capcut-capcut-workflow) & [CapCut Keyframe Animation Guide](https://www.capcut.com/tools/keyframe-animation) | Place a diamond keyframe trigger directly next to animatable properties (Position, Scale, Rotation, Opacity, Volume, Color). Moving the playhead and adjusting a value automatically inserts a new keyframe and draws diamond markers directly on the clip. Provide prev/next keyframe step controls so users never drop accidental off-by-one-frame duplicates. |
| 3 | **Speed Curves (Velocity Ramping)** | [CapCut Speed Ramp / Speed Curve Guide](https://www.capcut.com/tools/speed-ramp) | Offer both Constant Speed and **Speed Curves** with instant curated presets (*Montage*, *Hero*, *Bullet*, *Jump Cut*, *Flash In*, *Flash Out*) plus editable curve control points on a visual speed graph (`0.25x`–`4x`), evaluated identically in preview and exported output. |
| 4 | **Chroma Key (Green / Blue Screen)** | [How to Remove Green Screen in CapCut (Desktop & Mobile)](https://www.capcut.com/resource/how-to-remove-green-screen-in-capcut) & [CapCut Chroma Key Tool](https://www.capcut.com/tools/chroma-key-online) | Let users pick a key color (preset green/blue or custom color), then tune **Intensity/Strength**, **Feather/Smoothness**, and **Spill/Shadow suppression** with live preview updates over the background track. |
| 5 | **Shape & Gradient Masks** | [Show One Moving Detail with a Mask in CapCut](https://www.capcut.com/resource/show-one-moving-detail-with-a-mask-still-and-motion-layering-in-capcut) & [CapCut Mask Video Guide](https://www.capcut.com/tools/mask-video-online) | Provide geometric and linear masks (Rectangle, Circle, Linear, Split/Mirror, Vignette) with center X/Y, width/height, rotation, corner radius, **Feather**, and **Invert** controls—all GPU-rendered identically in preview and export. |
| 6 | **Mobile Contextual Editing & PC Shortcuts** | [How to Use CapCut: Get More Creative with Video Edits](https://www.capcut.com/resource/how-to-use-capcut) & [CapCut PC Professional Video Editor](https://www.capcut.com/resource/pc-professional-video-editor) | On mobile: preview stays visible on top, timeline slides beneath a **fixed center playhead**, two-finger **pinch-to-zoom** scales the timeline cleanly, filmstrips and audio waveforms act as visual anchors, a **`+` button at the end of the clip track** appends new clips directly, and the **bottom toolbar switches contextually** from global add tools to clip tools when a clip is tapped. On Windows: full keyboard shortcuts (`Space`, `J`/`K`/`L`, `S`/`Ctrl+B`, `I`/`O`, `M` marker, `Ctrl+Z`/`Y`, `N` snap, `Ctrl+Wheel` zoom). |
| 7 | **Keyframes vs. Timeline Speed & Privacy Trust** | [CapCut vs Alight Motion (2026)](https://www.capcut.com/resource/capcut-vs-alight-motion) & [PCMag CapCut Review](https://www.pcmag.com/reviews/capcut) | Combine fast direct-manipulation timeline editing with precision per-property motion curves—while keeping 100% of editing, probing, and exporting offline on the user's own device with zero account lock-in or paywalled basics. |

---

## 2. Official Alight Motion References (Help Center)

| # | Area | Source | Concrete Ideas Adapted for Cutvia |
|---|---|---|---|
| 8 | **Animation Easing Curves & Copy/Paste Curves** | [Alight Motion Help Center — Animation Easing Curves](https://support.alightmotion.com/hc/en-us/articles/10536934703889-Animation-Easing-Curves) | Between every pair of keyframes, provide a dedicated **Easing Curve Graph Editor** where X = normalized time and Y = remapped progress (steeper slope = faster motion). Support both one-tap presets (*Linear*, *Ease In*, *Ease Out*, *Ease In-Out*, *Snap*, *Overshoot*) and directly draggable cubic-Bézier handles, plus **Copy Curve**, **Paste Curve**, and **Paste Curve to All** across intervals and properties. Visually distinguish active-property keyframes (filled diamonds) from other properties. |
| 9 | **Layered Composition Stack & Blend Modes** | [Alight Motion Quick Start Guide](https://support.alightmotion.com/hc/en-us/articles/10536777320337-Alight-Motion-Quick-Start-Guide) & [Motion Blur / Move & Transform Guide](https://support.alightmotion.com/hc/en-us/articles/10537118778129-Motion-Blur) | Treat overlays (Video/Image PiP, Text, Stickers/Shapes, Timed Effects, Audio) as first-class independent timeline layers with clear z-order stacking, visibility toggles, per-layer transforms/keyframes, and categorized **Blend Modes** (Normal, Multiply, Screen, Overlay, Add, Darken, Lighten). |
| 10 | **Reusable Effect & Style Transfer** | [Alight Motion Help Center — Copy and Paste Effects](https://support.alightmotion.com/hc/en-us/articles/13725250940689-How-do-I-copy-and-paste-effects) & [RGB Split Effect](https://support.alightmotion.com/hc/en-us/articles/10537122341521-RGB-Split) | Keep effect parameters lightweight and repeatable (timed RGB split/chromatic shift, soft glow, vignette, film grain, scanline/glitch) so creators can layer visual effects onto timeline tracks and reuse motion curves without repetitive manual setup. |

---

## 3. YouTube Tutorials Studied

| # | App | Tutorial | Key UX Takeaways |
|---|---|---|---|
| 11 | **CapCut Mobile** | [CapCut Mobile Tutorials — Zero to Hero Beginners Course (Playlist)](https://www.youtube.com/playlist?list=PLn5zXzLdT3OJY7-eAlMgr-eEaXTHGqemV) | Shows the real mobile rhythm: tap clip → bottom bar morphs into clip actions (`Split`, `Speed`, `Animation`, `Mask`, `Chroma Key`, `Filters`); tap empty timeline → returns to top-level add bar (`Edit`, `Audio`, `Text`, `Stickers`, `Overlay`, `Effects`). |
| 12 | **CapCut Mobile** | [How to Use Keyframes in CapCut Mobile (Lesson 13)](https://www.youtube.com/watch?v=xa04INU7zbA) & [CapCut Keyframe Mastery](https://www.youtube.com/watch?v=4eLZq5VgkBk) | Demonstrates scrubbing the timeline under the centered white playhead, tapping the diamond+ button, moving forward, and adjusting scale/position/color/volume with immediate visual diamond feedback on the clip bar. |
| 13 | **CapCut Mobile** | [How to Use the Mask Feature in CapCut Mobile (Lesson 83)](https://www.youtube.com/watch?v=FRlKUxVuP84) | Demonstrates switching mask shapes (circle, rectangle, linear/split), tuning feather and invert, and keyframing mask movement cleanly without blocking the video preview. |
| 14 | **CapCut Mobile** | [How to Remove Green Screen / Chroma Key in CapCut Mobile (Lesson 20)](https://www.youtube.com/watch?v=YcpVI4TQmjA) | Demonstrates selecting green/blue screen key color on an overlay track and dialing Intensity + Shadow/Spill sliders while watching the live composite above. |
| 15 | **CapCut Mobile** | [How to Use the Speed Curve Feature in CapCut](https://www.youtube.com/watch?v=q8U3Bd0InWA) & [Graph Editor Tutorial](https://www.youtube.com/watch?v=km1_lRYHjI8) | Demonstrates velocity curve presets (Montage, Bullet, Hero) and dragging speed points up/down on a compact graph tray that leaves the video preview fully visible. |
| 16 | **Alight Motion** | [How to Use Animation Easing in Alight Motion](https://www.youtube.com/watch?v=Zi5OM7W4s3g), [Master Alight Motion Graphs in 5 Minutes](https://www.youtube.com/watch?v=F81ZRAuYoh8), & [Alight Motion Keyframes & Graph Explained](https://www.youtube.com/watch?v=NevtxgtLkIY) | Demonstrates placing the playhead between two keyframes, opening the curve graph, dragging handles (including overshoot), switching presets, and copying/pasting curves across layers for cohesive motion feel. |

---

## 4. User Pain Points & Reliability Lessons (What Cutvia Deliberately Fixes)

- **Zero fake controls:** Every slider, filter thumbnail, chroma key toggle, mask, blend mode, transition, speed curve, beat marker, and keyframe easing curve shown in Cutvia's UI is executed by the real rendering pipeline in **both** the preview and the exported MP4.
- **No forms covering the timeline:** Tool trays stay compact beneath the preview with live visual previews (filter thumbnails, curve graphs, waveform fades) instead of full-height settings forms.
- **Real device limits upfront:** Android `EncoderCaps` / `ExportPlan` and Windows `ExportPolicy` / `BenchmarkCache` surface real hardware resolution, frame-rate, and bitrate limits honestly before export starts.
- **Zero monetization friction:** No Pro crowns, no subscription locks, no ads, no forced watermarks, no required cloud sign-in.

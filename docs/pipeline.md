# Pipeline overview

Roto turns footage into a palette draft, hands it to you to paint over, then publishes your painting.
Every automatic step is a deterministic algorithm: the same footage and parameters always give
byte-identical output. Every other step is your own hand.

For how to shoot the footage, see the [filming guide](filming-guide.md).

## The steps

| # | Step | What happens | You decide |
|---|---|---|---|
| 1 | Film | Phone video of the motion, or a photo, against a plain wall | The footage |
| 2 | Import | The video or photo is copied into the profile's `sources/`; `ffprobe` reads its duration, frame rate and rotation | The profile |
| 3 | Trim | `ffmpeg` extracts the range you chose as frames at a working height of 480 px | The range, the action and the facing |
| 4 | Clean plate | The empty wall: a range you marked, a photo of the wall, or the per-pixel median of the clip's own frames | Which of the three |
| 5 | Mask | Each frame is compared with the plate in OKLab; hysteresis threshold, open and close, largest region, hole fill | Brush fixes on key frames |
| 6 | Stabilise | The figure's root (the median x of its hip band) is smoothed and held still horizontally; the vertical bob stays as filmed | Nothing |
| 7 | Key frames | The walk cycle's period and foot contacts are found, and evenly spaced markers are proposed from a contact | Drag, add and remove markers; spacing becomes frame duration |
| 8 | Frame box and scale | The project's canvas is centred on each frame's root with the ground row on the clip's ground line | Mark head-top and feet on one standing frame, once per profile; optional vertical squash; tick "Walks toward or away from the camera" on a north or south clip to scale each frame to the figure and follow its feet |
| 9 | Zones | Every figure pixel takes the nearest zone prototype in OKLab | Click samples for each zone and assign it a ramp; brush overrides on key frames |
| 10 | Draft | Shading from clip-wide lightness percentiles, downscaled by majority vote, with outline and orphan cleanup | Optional Bayer dither at ramp edges, off by default; optional hold (0 to 8, off by default) |
| 11 | Handoff | One layered `.ase` per clip | Paint on the `art` layer |
| 12 | Publish | Your `art` frames and a manifest are written by the project's templates, with any engine files it asks for, then `afterPublish` runs | Optional per-clip mirroring |

Photos take steps 2, 4 (a photo of the empty wall), 5 and 8 to 12 on a one-frame clip.

## Where things live

Roto keeps two kinds of folder apart:

- **The consuming project** holds a `roto.json` that tells Roto the palette, ramps, facings, actions,
  canvas size, output paths and post-publish command. Roto knows nothing about any one game; every
  name, size and path comes from this file. The app's project wizard (or `roto init`) writes it, with
  `roto/palette.hex` and `roto/ramps.json`, from a preset: palette and ramps first, `roto.json` last,
  never over an existing file.
- **Presets** are everything in a setup except the project's id, folder and `afterPublish`. Built-in
  presets ship inside Roto; yours live in `presets/` beside `settings.json`.
- **The library**, chosen once and kept outside every repository, holds one folder per profile:

A preset travels as a **bundle**, one `<name>.rotopreset` file (a ZIP of `preset.json`,
`palette.hex` and `ramps.json`). Export writes the same bytes for the same project. Import accepts
only those three entries, caps their sizes, validates each, and imports nothing if any part fails.

```text
<library>/<project id>/<profile>/
  profile.json    the clips, markers, zones, scale and every other setting
  sources/        the original videos and photos, never modified
  cache/          stage outputs; always regenerable, safe to delete
  models/         finished animations imported as read-only references, one <action>_<facing>/ each
  handoff/        one <action>_<facing>.ase per clip
  exports/        animated exports; regenerable, safe to delete
```

## The handoff file

`handoff/<action>_<facing>.ase` is an indexed-colour sprite with the project palette embedded and one
frame per key frame, each with its duration. Palette entry 0 is transparent. It has three layers, or four when the clip has a model, plus `roto seed` once seeded:

| Layer | Contents | Re-render |
|---|---|---|
| `model` | The clip's model, one model frame per key frame, at 40 % cel opacity; only with a model | Rewritten |
| `reference` | The footage, palette-mapped, at 40 % cel opacity | Rewritten |
| `draft` | The generated pixel-art draft | Rewritten |
| `roto seed` | Proposed art for unpainted frames, locked; only after `roto seed` | Kept, or removed with a note |
| `art` | Yours | Never touched |

Re-rendering after a palette, zone or marker change rewrites `reference` and `draft` and keeps
everything you painted, remapping your colours to the new palette. If the file cannot be read, or the
painting cannot be kept intact, Roto refuses and leaves the file alone rather than alter your art.
The file opens in both LibreSprite and Aseprite.

## The seed layer

`roto seed` proposes art for the frames that have none, on a locked layer `roto seed` between `draft` and
your layers. Copy its cels to `art` and correct them. A frame with any painted pixel is never seeded, and
each run rebuilds the layer, so a frame you painted since loses its seed. A run changes no other layer and
reads no earlier seed: the same file and settings give the same bytes. It does not overwrite a file that
changed while it ran. Lint, publish, export and the flipbook ignore the layer. A render keeps it, remapped
by colour, or removes it with a note when a colour left the palette or the canvas changed. Close the file
in your editor before you seed or render: saving an open tab overwrites the new file.

### Half-cycle

Frame `i` and frame `i + N/2` of a walk of `N` key frames show the same pose with the legs exchanged, so
either half seeds the other. A clip turns it on in `profile.json`:

```text
"seed": { "halfCycle": "swap", "pairs": [ { "near": "trousers", "far": "trousers_far" } ] }
"seed": { "halfCycle": "flip" }
```

- `swap`, for a side view: far colours become near everywhere, and near colours become far where you
  marked the near limbs on a layer named `near`. A painted frame with no mark changes every near colour.
  A colour in both a near and a far ramp must stay as it is, or the run refuses.
- `flip`, for a front or back view: the art is mirrored and no colour changes.

Only `swap` reads `pairs`. They stay in the profile when you turn the shortcut off or choose `flip`.

The key frames must cover two steps. By default they cover one repeat of the silhouette, which for a
side-view walk is one step. Set **Steps per cycle** to 2 in clip setup (`"cycle": { "repeatsPerCycle": 2 }`
on the clip in `profile.json`), then render again.

It is skipped, with the reason, when the clip does not loop, `N` is odd, or the draft silhouettes of the
two halves overlap by less than 70 % on average.

### Part stamps

A layer `part <name>`, such as `part head`, holds a part drawn once; the layer is the switch. Each cel with
pixels is a pose, and a frame uses the pose of the nearest frame, around the loop if the clip loops; a tie
takes the earlier frame. Roto compares the draft in the part's bounding box, grown by 2 px, with the draft
of the frame at whole-pixel offsets: a pixel costs 1 for two different figure colours and 4 for figure
against background. The search moves outward from the pose's frame, within 1/8 of the canvas height of the
neighbour's offset. A best cost over 35 % of a full mismatch places nothing, and the report names the frame.
A stamp is clipped at the canvas edge.

### Carry-over

A frame without art takes painted pixels from the nearest frame with art, by the rule that picks a pose.
One offset of at most 2 px on each axis, matched as a part is, moves the whole figure and absorbs the bob.
A pixel is copied when it and its 8 neighbours have equal draft labels in both frames at that offset, and
at least one of the 9 is figure. Connected regions under 8 px are dropped, and so are the pixels that a
part covers on the source frame when that part is stamped on the target. A higher draft **Hold** gives more
unchanged pixels. It is on unless `profile.json` says `"seed": { "carryOver": false }`.

### Part library

A clip without a layer `part <name>` takes it from the first other clip of the same profile and facing,
in profile order, whose handoff has a cel on that layer. An empty layer of that name opts out. The pose
is the lender's first, matched against the lender's draft, and colours are matched by value. The frames
are searched in order: within 1/4 of the canvas height of no offset until a match succeeds, then within
1/8 of the last match. Borrowed parts lie under the clip's own. A lender that cannot be read, has another
canvas size or uses a colour this file's palette lacks is skipped and named. The report names each lender:

```text
idle_side: 5 of 6 frames seeded: 5 parts, 5 carry-over; head from walk_side
  frame 4: head not found (cost 48 %)
```

Zone names and ramps should match between the clips, or the drafts differ and the match fails.

### Order

A half-cycle seed with a painted partner is used alone. Otherwise the carry-over is laid down and the parts
over it, in layer order, bottom to top.

## Models

A **model** is a finished animation, imported into a profile as read-only reference: an `.ase` or
`.aseprite` file, a folder of PNG frames, or a libGDX `.atlas`. Each animation of the source becomes
a folder `models/<action>_<facing>/` holding `model.json` (action, facing, loop, durations) and the
frames `000.png`, `001.png` and so on. Every frame must be the project's canvas size; a rotated atlas
region is refused. Importing the same source twice gives byte-identical folders, and an existing model
is replaced only on consent. Roto never edits or publishes a model.

Roto measures a model (figure box per frame, body height, feet row, root, ramp and step usage; alpha
below 128 is background) and offers, never applying anything silently:

- its frame count and durations as key frames of a clip, placed along the detected cycle;
- its body height as the profile's `bodyHeight`, and its ground line;
- the ramps it uses, to mark on the profile.

A clip can name a model. The handoff then gets a `model` layer below `reference`: key frame `i` of `k`
shows model frame `round(i * (n - 1) / (k - 1))` of `n`, in integer maths. It is a pose guide for your
painting. If the model cannot be read, the offers hide and other work continues.

## Publishing

Publish reads the `art` layer and writes each frame as a PNG at the path the project's `output`
template gives, plus a small manifest per clip at the `manifest` template: the frames, their durations
in milliseconds, whether the clip loops, and the source clip. Frames left over from an earlier
publish with more frames are removed.

A clip can opt in to **mirroring**, which also writes a mirrored copy into the paired facing named in
`mirrorPairs`. It is off by default and never overwrites a facing you filmed yourself.

Last, after any [engine files](#engine-files), the project's `afterPublish` command runs in the
project's root, with `{profile}` available to it. Anything specific to your game, such as updating a skin
file, belongs there.

## Engine files

`formats` in `roto.json` asks for files beside the published frames. Without it, publish writes frames and
manifests only. The types are `sheet`, a sprite sheet with Aseprite-style JSON, and `godot-frames`, a
Godot `SpriteFrames` resource. The wizard's **Sprite sheet with JSON** and **Godot frames** boxes add the
entries below, under the chosen output folder.

```json
"formats": [
  { "type": "sheet", "path": "art/{profile}/{action}_{facing}_sheet", "layout": "array", "maxWidth": 2048 },
  { "type": "godot-frames", "path": "art/{profile}/{profile}", "resRoot": "" }
]
```

`path` has no extension; Roto adds `.png` and `.json` for a sheet and `.tres` for Godot frames. It may use
`{profile}`, `{action}` and `{facing}`, and clips whose paths expand to the same text share the files. Each
clip is one animation, named `<action>_<facing>`, after `<profile>_` when the path has no `{profile}`. The
order is profile id, then `roto.json` action and facing order.

A sheet's cells are canvas size, placed row by row, as many across as fit in `maxWidth`: nothing is
trimmed, rotated or padded. A side over 16384 px is refused. `layout` is `array` (frames as a list) or
`hash` (frames keyed by name). Each animation is one frame tag, and frame names start with its name.

A `SpriteFrames` resource references the published PNGs, so it needs no sheet. A `res://` path is the
frame's path from the project root. When the Godot project is a subfolder, `resRoot` names it and is
removed from the start of each path; a frame outside it is refused. An animation's `speed` is 1000 divided
by the greatest common divisor of its durations. When that is not a whole number, the app's handoff screen
asks for the speed; the speed is the clip's `godotSpeed` from `profile.json`, else the value rounded half
up and at least 1. Each frame's duration keeps the timing exact. A mirrored facing uses the filmed clip's
speed, a variant its base's. The file has no `uid`.

A publish rebuilds the engine files that hold a clip it published. Each is built from the published frames
and manifests of every current clip and opted-in mirrored facing that shares it, so publishing one clip
never drops the others. A variant's files hold its base's clips under the variant's id. A finished clip
that was never published is missing, and the publish names it. A file no longer asked for stays where it
is.

The publish stops, with the frames already published, when an engine file would replace a published file or
another engine file, when a profile that shares it cannot be loaded, when a sheet is too large or one of
its published frames cannot be read or is not canvas size, or when a frame is outside `resRoot`.

## Animated export

A clip can be exported as one animated file, GIF, APNG, WebP or `.ase`, to share and review. The frames are those the
flipbook shows: art where painted, else draft, else reference, mirrored if asked and retimed as a
publish would. A variant exports its base's clip with its ramps swapped. The clip's `loop` flag decides
whether the file repeats.

The file is scaled by a whole factor with nearest-neighbour, on a transparent background or one colour.
A colour outside the palette is mapped to the nearest palette colour. It is written to the profile's
`exports/<action>_<facing>.<ext>`, with `_draft` after the facing when any frame is not painted yet. An
APNG has the extension `png`.

A model exports the same way, frame for frame as it is stored, with its own durations and loop flag, to
`exports/<action>_<facing>_model.<ext>`.

An `.ase` export is indexed, with one `art` layer: entry 0 transparent, then the project palette, then any
colours the frames hold beyond it, each with its own alpha. More than 256 entries is refused. It holds no
tag, so the loop flag is not kept.

GIF, APNG and `.ase` are written by Roto itself. WebP is lossless and written through `ffmpeg`'s `libwebp_anim`
encoder; without that encoder it is refused with the reason, and the other formats still work. WebP bytes
depend on the `ffmpeg` version: it is the one format that is deterministic only for a fixed `ffmpeg`.

## Authoring aids

These read your work and never change the `art` layer.

- **Coverage.** One cell per action and facing: not filmed, mirrored, model only, setup, painting n/m,
  finished, published, out of date or unreadable. A cell is published only when the published PNGs equal
  the (retimed, mirrored) art pixel for pixel. Next picks the clip with the most frames painted, then out
  of date, finished, setup, and last not filmed, in `roto.json` order. `roto status` prints it.
- **Flipbook.** Plays a handoff at its durations: art where painted, else draft, else reference. It has
  onion skin, a loop-seam diff and the model ghost, and a mirrored clip plays flipped.
- **Lint.** Rules `OffPalette`, `StrayPixel`, `OutlineGap`, `GroundDrift`, `Flicker`, `ModelDrift` and
  `LoopSeam`, in a fixed order. A finding is advice and never blocks a publish. `roto check` prints them
  and exits 1 when there are any.
- **Retime.** A clip's `retime` sets a speed (25 to 400 %) and which handoff frames to publish. Only the
  published durations and frames change; the handoff stays as painted. Resampling picks existing frames
  and never blends. A mirror uses the filmed clip's retime.
- **Variants.** A profile with `variant` instead of clips publishes the finished art of its base with
  ramps swapped for others. Unswapped colours and transparency pass through. A base cannot be a variant.
  Unfinished base clips are skipped and listed.
- **Hold.** `hold` in the draft settings keeps a 4x4 block as it was in the previous key frame unless the
  picture changes by more than `hold` samples of 16. 0 leaves the draft as before.

## Running it

The desktop app first creates the project with the wizard, then walks the same steps in order: trim, clip setup, draw, handoff and publish. The command
line runs the stages that need no judgement:

```bash
roto init <folder> --preset <name> --id <id>   # create a project from a preset
roto export <name.rotopreset>                  # write the project as a bundle
roto import-model <profile> <source>  # import a model clip (--action, --facing, --pattern, --duration, --replace)
roto render <profile>     # write every clip's handoff, keeping what you painted
roto publish <profile>    # write the art frames, manifests and engine files, then run afterPublish
roto status <profile>     # what is filmed, painted and published, and what to do next
roto check <profile>      # lint the painted art; exit 1 on findings
roto seed <profile>       # propose art for the unpainted frames (--clip)
roto animate <profile>    # export clips or a model as animated files (--clip, --model, --format, --scale, --background)
```

`roto animate` exports every filmed clip that has a handoff (for a variant, the base's clips) and names
those it skips. `--clip <action_facing>` exports one, which may be the mirrored facing of a clip that
opted in to mirroring. `--model <action_facing>` exports that model instead. The defaults are `--format gif`, `--scale 4` and a transparent background. It
prints each file written, a note when the background was mapped onto the palette, and the painted count of
a draft. An invalid option exits 2 with the usage. It exits 1 with the reason when a clip cannot be
exported, and also when nothing was exported.

Because stage outputs are cached under each parameter set, changing the palette and re-rendering only
redoes the stages that palette reaches.

## Core types

The pipeline is built from a few types of `roto-core`:

- `Project` and `ProjectConfig` describe a project and its settings.
- `ClipPipeline` runs the stages on a `Clip`.
- `IndexedRaster` and `Palette` hold the pixel art.
- `AseSprite` is the Aseprite file the pipeline writes.

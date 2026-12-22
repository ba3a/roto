# Roto

Roto turns reference footage — a phone video or a photo — into a pixel-art draft you finish by hand in
[LibreSprite](https://libresprite.github.io/) or [Aseprite](https://www.aseprite.org/), then publishes
the finished frames into your game's source tree.

Every step is either a deterministic algorithm or the artist's own hand: no machine learning, no
generative models, no "AI upscaling". The same inputs and parameters always produce byte-identical
output.

> **Status:** early development. The pipeline runs end to end from the command line and from the
> desktop app, which creates projects with a wizard, manages profiles, imports and trims video, imports photos, sets
> up plates, masks and key frames, draws live drafts, opens handoffs in your editor, and publishes the
> finished art. The app and the command line export clips and models as animated GIF, APNG, WebP or `.ase` files.

## Quick start

1. Start the desktop app (`./gradlew :roto-app:run`) and choose **Start from a preset**.
2. Click through the wizard: pick a preset, name the project and its folder, set facings, actions,
   canvas, colours, where published frames go and whether sprite sheets or Godot frames go with them.
   Roto writes `roto.json`, `roto/palette.hex` and `roto/ramps.json` for you; you never edit them by
   hand.
3. Import a clip, set it up, draw, then hand off and publish (see below).

Already have a project folder with a `roto.json`? Choose **Open a project folder**. To share your
setup, use **File > Export as preset...**: it writes a `.rotopreset` bundle that a
teammate picks with **Import a preset bundle**. A bundle never carries an `afterPublish` command.

## How it works

1. Film the motion against a plain wall, one clip per facing.
2. Import the clip, trim it on a filmstrip, pick its action and facing. A single pose can be a photo
   instead, with a second photo of the empty wall; it runs through the same steps as a one-frame clip.
3. Roto separates the figure from the wall, re-centres walk cycles, proposes key frames, and maps the
   figure onto your palette's colour ramps.
4. It hands you one layered `.ase` file per clip — a faded reference, the generated draft, and an
   empty `art` layer for your polish. A finished animation you import as a model can add a pose guide layer.
   **Seed** in the app, or `roto seed`, can then propose the second half of a walk from the half you painted, place a part you drew once, such as a head, on every frame, and copy your pixels where the draft did not change.
5. The overview shows what is left to film, paint or publish; a flipbook plays the handoff and a lint
   lists mistakes in your art before you publish.
6. Publish writes your `art` frames wherever your project's config says, plus a small manifest and, if
   the config asks, [sprite sheets with Aseprite-style JSON or Godot `SpriteFrames`
   resources](docs/pipeline.md#engine-files), then runs your own post-publish hook.
7. To share or review a clip, **Export animation…** beside the app's flipbook, or `roto animate`,
   saves it as an animated GIF, APNG, WebP or `.ase`: scaled up by a whole factor, transparent or on one
   colour. No screen recording. **Export model…** on a model card does the same for an imported model. WebP is written through `ffmpeg`, so its bytes are the same only with
   the same `ffmpeg` version.

Everything game-specific — action names, facings, canvas size, output paths — lives in a `roto.json`
in the consuming project, never in Roto itself. The wizard writes that file for you.

- [Filming guide](docs/filming-guide.md) — how to shoot footage Roto can work with
- [Pipeline overview](docs/pipeline.md) — every step, the handoff file and what publish writes
- [App help](docs/help/index.md) — every screen and control; the app bundles the same pages (press F1)

## Modules

| Module | What it is |
|---|---|
| `roto-core` | Pure Kotlin library: rasters, every pipeline stage, palettes, `.ase` IO, project and profile models |
| `roto-cli` | Headless runner: `roto init`, `roto export`, `roto render <profile>`, `roto publish <profile>`, `roto status <profile>`, `roto check <profile>`, `roto seed <profile>`, `roto animate <profile>` |
| `roto-app` | Compose Desktop UI: profiles, timeline, clip setup, handoff and publish |

## Requirements

- JDK 21 (the Gradle wrapper provisions it automatically if missing)
- [`ffmpeg` and `ffprobe`](https://ffmpeg.org/) on `PATH`

## Building

```bash
./gradlew build          # Linux / macOS
./gradlew.bat build      # Windows
./gradlew :roto-app:run  
# launch the desktop app
```

## Installers

Each tag `vX.Y.Z` (or `vX.Y.Z-rc.N`, a pre-release) builds the `.msi`, `.dmg`, `.deb`, the CLI zip and a
`SHA256SUMS` file, and attaches them to a [GitHub release](https://github.com/ba3a/roto/releases)
(`.github/workflows/release.yml`). The tag must match `version` in `build.gradle.kts`. The installers are
not signed.

To build one yourself: Compose packages the desktop app as a native installer for the system it runs on:

```bash
./gradlew :roto-app:packageDistributionForCurrentOS   # .msi, .dmg or .deb
./gradlew :roto-app:createDistributable               # an unpacked app folder, no installer tooling needed
```

Output lands in `roto-app/build/compose/binaries/`. The `.msi` needs [WiX Toolset 3](https://wixtoolset.org/)
on `PATH`; the `.deb` needs `dpkg-deb` and `fakeroot`. An installed Roto still needs `ffmpeg` and `ffprobe`
on `PATH`.

## Command line

```bash
roto render <profile> [--project <folder>] [--library <folder>]
roto publish <profile> [--project <folder>] [--library <folder>]
roto status <profile> [--project <folder>] [--library <folder>]
roto check <profile> [--project <folder>] [--library <folder>]
roto seed <profile> [--clip <action_facing>] [--project <folder>] [--library <folder>]
roto init <folder> --preset <name> --id <id>
roto import-model <profile> <png folder|file.ase|file.atlas> [--action <name>] [--facing <name>]
                  [--pattern <name pattern>] [--duration <ms>] [--replace]
roto export <name.rotopreset> [--project <folder>]
roto animate <profile> [--clip <action_facing> | --model <action_facing>] [--format gif|apng|webp|ase]
             [--scale <n>] [--background <#rrggbb>] [--project <folder>] [--library <folder>]
```

`status` prints one row per action and one column per facing with the state of each cell (not filmed,
setup, painting n/m, finished, published, out of date) and the next cell to work on. `check` lints the
painted `art` layers (off-palette and stray pixels, outline gaps, ground drift, flicker, model drift, loop
seam), prints one line per finding and exits 1 when it finds any; it never edits the art. `import-model` imports a finished animation into a profile as a read-only model clip; `--replace` allows replacing an existing one. `init` creates a project in `<folder>` from a preset (`blank`, `side-view`, `top-down-4`, `top-down-8`
or one in your presets) with no edits; `export` writes the project given by `--project` as a
`.rotopreset` bundle.

`seed` proposes art for the frames you have not painted, on a locked `roto seed` layer above the draft;
copy its cels to `art` and correct them. It never changes your `art`. The second half of a walk comes
from the first when the clip's half-cycle shortcut is Swap or Flip (`seed.halfCycle` in `profile.json`).
A part drawn once on a layer named `part <name>`, such as `part head`, is placed on the other frames where
the draft under it moved. A clip without that layer borrows the part from another clip of the same facing,
and the report names it (`head from walk_side`).
Painted pixels are also carried over to the frames where the draft did not change, unless the clip's
**Carry over** is off (`seed.carryOver` in `profile.json`).
The app's handoff screen sets it and has a **Seed** button for each clip. The key frames must cover two
steps: for a side view, set **Steps per cycle** in clip setup (`cycle.repeatsPerCycle`) to 2 and render again
([the rules](docs/pipeline.md#the-seed-layer)). Close the file in your editor first: an open tab does not
reload, and saving it overwrites the new file.

`animate` saves each filmed clip as one animated file in the profile's `exports/` folder, showing per
frame the art where you have painted, else the draft. `--clip` names one clip, or the mirrored facing of a
clip that mirrors on publish. `--model` exports one of the profile's models instead, frame for frame as
it is stored, to `<action>_<facing>_model.<ext>`. The format is `gif` (the default), `apng`, which writes a
`.png` file, `webp`, or `ase`, an indexed `.ase` file with one `art` layer that does not keep the loop flag.
WebP is lossless, needs an `ffmpeg` with the `libwebp_anim` encoder (the command exits 1 with the
reason without it), and gives the same bytes only with the same `ffmpeg` version.
`--scale` is 1 to 16 (default 4); a side over 4096 px is refused. Without `--background` the file is
transparent; a colour outside your palette is mapped to the nearest palette colour, with a note. A clip
with unpainted frames gets `_draft` in its file name and a note with the painted count. A clip with no
handoff yet is skipped; the command exits 1 when it exports nothing.

`render` writes every clip's handoff `.ase`, keeping whatever you have painted in it; `publish` writes
your `art` frames and manifests where `roto.json` says, rebuilds the sprite sheets and Godot `.tres` files
its `formats` ask for (warning about finished clips that were never published and so are missing from
them), then runs its `afterPublish` hook. The project
is the folder holding `roto.json` (the current folder by default); the library is the folder holding
your profiles (`ROTO_LIBRARY` by default, otherwise the one you chose in the app). From a checkout,
run it through Gradle:

```bash
./gradlew :roto-cli:run --args="render worker --project ../my-game --library ../roto-library"
```

## License

[Apache License 2.0](LICENSE)

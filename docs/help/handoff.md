# Handoff and publish

## Purpose

This screen is the way out of Roto and back. Roto renders one layered `.ase` file for each clip. You paint on its `art` layer in your editor. Roto then publishes the finished frames into your project.

## Steps

1. Press Render all, or Render on one clip. Roto writes the handoff file. Beside the buttons, a line shows how many clips are done. From the third clip it also shows the time left. A render cannot be cancelled. A failure shows in the same place.
2. Press Open in editor on a clip. Paint on the `art` layer. Save the file.
3. Come back to Roto. The progress line shows how many frames you painted.
4. Optional: tick Publish mirrored on a clip whose facing has a mirror pair.
5. Optional: get a proposal for the frames you have not painted. Painted frames are enough while Carry over is on. You can also choose the clip's Half-cycle shortcut under Shortcuts, and draw a part such as a head on a layer named `part head`. Then close the file's tab in your editor and press Seed. Open the file again and copy the cels of the locked `roto seed` layer to `art`: select the cels in the timeline, press Ctrl+C, select the first target cel, press Ctrl+V. Keep `roto seed` locked. Then correct the copies.
6. Optional: press Show flipbook on a clip to play it. Check the loop seam and the onion skin.
   The art lint under the player lists what looks wrong in your painting. Press a finding to see it.
7. Optional: under the player, set Retime speed or Use frames to publish a clip faster, slower or with fewer frames.
   The Retimed player shows the result. Press Save retime to keep it.
8. Optional: to share a clip, press Export animation… beside the flipbook title. Choose the format,
   the scale and the background, then press Export. Show in Explorer, or your system's name for it, shows the file.
9. If a clip shows Godot speed, keep the suggested number or type your own, then press Save speed.
10. Press Publish when every clip you want is ready.
11. Press Done.

## Controls

| Control | What it does |
|---|---|
| Done | Goes back to the home screen. |
| Render all | Renders the handoff file of every clip. A progress line beside it shows the clips done and, from the third, the time left. It never changes the `art` layer you painted. |
| Publish | Publishes the clips that have art on every frame. The label shows how many clips are ready. A line beside it says how many files it wrote. |
| Show in folder | Opens the folder the last publish wrote into. It shows after a publish. |
| Render | Renders the handoff file of this clip for the first time. |
| Render again | Renders the handoff file again after a change in setup or draw. It rewrites the `reference` and `draft` layers only. |
| Open in editor | Opens the clip's handoff file in your editor. It is off until the clip is rendered. |
| Publish mirrored | Also publishes this clip, flipped, as the facing it mirrors. It never replaces a facing that you filmed. |
| Godot speed | Sets the frames per second of this clip's Godot animation. It shows only when the project writes Godot frames and the clip's durations, after its retime, give no whole number. It starts at your saved number, else at the exact value rounded half up, at least 1. Your frame timing stays exact at any speed. |
| Save speed | Stores the typed speed in the profile, so the next publish uses it. Enter in the field does the same. A number below 1, or text that is no whole number, is refused and not saved. |
| Seed | Proposes art for this clip's unpainted frames on a locked `roto seed` layer above the draft. It never changes your `art`, and each run replaces the earlier proposal. A line under the clip says what it did. It is off until the clip is rendered and a frame or a part is painted. A part on another clip of the same facing counts. |
| Half-cycle | Chooses how the second half of a walk is made from the first: Off, Swap for a side view or Flip for a front or back view. Swap exchanges the near and far limb colours of your ramp pairs. Flip mirrors the art. The ramp pairs are kept when you choose Off or Flip. It is saved in the profile. |
| Remove pair | Removes a ramp pair from the swap. |
| Near ramp | Chooses the ramp that the near limb is painted in. |
| Far ramp | Chooses the ramp that the far limb is painted in. Use this ramp for far limbs only. |
| Add pair | Adds the near and far ramps as a pair of the swap. It is off while both are the same ramp, or when the swap already has the pair. |
| Carry over | Copies painted pixels to the frames without art where the draft did not change. The pixels come from the nearest painted frame, and part stamps lie over them. It is on for a new clip and is saved in the profile. |
| Show flipbook | Plays this clip at its real frame durations. Each frame shows your art where you painted, else the draft, else the reference. |
| Close | Closes the flipbook. |
| Play | Plays or pauses the clip with Space. A clip that loops starts again after its last frame. |
| Previous | Steps back one frame with Left, and pauses. |
| Next | Steps forward one frame with Right, and pauses. |
| Speed | Plays at 25 %, 50 % or 100 % of the frame durations. |
| Zoom out | Shrinks the frame by one whole-number step. It has no key. |
| Zoom in | Enlarges the frame by one whole-number step, with sharp pixels. It has no key. |
| Fit | Shows the frame at 1x, its canvas size. It has no key. |
| Show handoff folder | Opens the folder that holds this clip's handoff file. It has no key. |
| Background | Sets what shows behind the frame: a checker, mid grey or a colour from your ramps. |
| Onion skin | Shows the previous frame in red and the next frame in blue behind the current one, at 30 % opacity. |
| Loop seam | Marks in magenta the pixels that change when the clip jumps from its last frame to its first, and counts them. A large count shows a pop in the loop. |
| Model ghost | Shows the clip's model frame behind the current frame at 40 %. It is off when the clip has no model. |
| Show mirrored | Plays the clip flipped, as it publishes for the facing it mirrors. It shows only for a clip that is published mirrored. |
| Lint finding | Shows the frame of this finding in the flipbook and marks its pixel with a magenta box. The lint only reports: it never changes your art and never blocks a publish. |
| Retime speed | Sets how fast the clip publishes, from 25 % to 400 %. It changes the published durations only: the handoff file and your art stay as they are. |
| Use frames | Publishes only this many frames, spread evenly over the clip with the first and last kept. Roto picks existing frames and never blends them. |
| Reset retime | Goes back to the painted speed and every frame. It does not save. |
| Save retime | Stores the retime in the profile, so the next publish uses it. A published clip then shows as out of date until you publish it again. |
| Export animation… | Opens the dialog that saves the watched clip as an animated file to share. The file shows what the flipbook shows, mirrored and retimed with the saved retime. |
| Export format | Sets the file format: GIF, APNG, WebP or ASE. An APNG file has the extension `.png`. ASE writes an indexed `.ase` file with one `art` layer to edit in Aseprite or LibreSprite; choose scale 1 to keep one file pixel per art pixel. It does not keep whether the animation loops. WebP needs an `ffmpeg` with the `libwebp_anim` encoder; without it the WebP choice is off and its tooltip says why. WebP bytes depend on the `ffmpeg` version: it is the one format that is deterministic only for a fixed `ffmpeg`. |
| Export scale | Enlarges every pixel by a whole number from 1 to 16, with sharp edges. It starts at 4, then at your last choice. A side over 4096 px is refused. |
| Export background | Sets what lies behind the figure in the file: transparency or a colour of your palette. |
| Background colour | Takes any background colour typed as #rrggbb. Leave it empty for transparency. A colour outside your palette is exported as the nearest palette colour. |
| Add to palette | Adds the typed colour to the project palette, so the export uses it exactly. It shows only for a colour outside the palette. It is off when the palette cannot take the colour. |
| Export | Writes the file into the `exports` folder of the profile. It replaces an earlier export of the same name. |
| Show exported file | Shows the file that was just written in your system's file manager. Its label names that file manager, and it shows after an export. |
| Close export dialog | Closes the export dialog. It has the label Close. |

## Gestures

| Gesture | What it does |
|---|---|
| Space | Plays or pauses the flipbook. |
| Left, Right | Steps the flipbook to the previous or next frame. |
| Enter | Exports, in the export dialog. In the Godot speed field, saves the speed. |
| Esc | Closes the export dialog. |

## Tips and problems

- Close the file's tab in your editor before you press Seed or Render again, then open the file again. LibreSprite does not notice the change, and saving the old tab overwrites the new file without a warning.
- For Swap, paint a rough stroke of any colour over the near limbs on a layer named `near`, on each painted frame. Only near colours under the stroke become far, so the torso keeps its colours. Without a stroke, every near colour changes.
- To draw a part once, paint it on a layer named `part <name>`, such as `part head`, on one frame or more. Seed moves it by whole pixels to where the draft under it moved on every frame without art. Draw another cel where the part turns: each frame uses the nearest one. Parts stack in layer order, and a half-cycle copy replaces them. A part that Roto cannot find is named with the frame; move a misplaced one by hand.
- A part drawn for one clip also serves the other clips of the same facing. A clip without a layer of that name takes the first drawing from the first such clip in the profile, and the report says `head from walk_side`. Add an empty `part head` layer to take none. Use the same zone names and ramps on these clips, or the part is often not found. A clip that cannot lend is named in the report.
- Carry over moves the whole figure by up to 2 px, so a bob does not stop it. It copies a pixel only where the draft under it and around it is the same, so it helps the torso and still limbs and gives nothing on fast ones. A higher [Hold](draw.md) gives more unchanged pixels. A half-cycle copy replaces it.
- The half-cycle seed needs a looping clip whose key frames cover two steps: set [Steps per cycle](clip-setup.md) to 2 for a side view, then render again.
- Roto reads the handoff files again when you return to its window. You do not need a refresh button.
- The flipbook reads the handoff file each time you open it. Open it again after you save in your editor.
- The lint checks the frames you painted and lists the others as not checked. It is off when the handoff cannot be read.
- An export works with unpainted frames. The dialog says how many are painted, the rest show the draft, and the file name ends in `_draft`.
- You never name an exported file. It is `<action>_<facing>` in the profile's `exports` folder.
- Most browsers play a GIF frame shorter than 20 ms as 100 ms. The dialog warns; use APNG or WebP to keep short frames.
- GIF, APNG and ASE give the same bytes on every machine. WebP is written through `ffmpeg`, so it gives the same bytes only with the same `ffmpeg` version.
- A clip with unpainted frames is not published. Its progress line shows how many frames are left.
- Re-rendering never touches your painting. If Roto cannot keep it safe, Roto refuses and leaves the file as it is.
- Render again keeps your tags. A tag that ends after the last key frame then ends on it. A tag that starts after it stops the render.
- Roto does not read a file with a layer blend mode other than Normal, slices, a cel z-index, or user data with text, a colour or properties. A tag colour is allowed. Roto names the feature and leaves the file as it is. Remove the feature in your editor, then save.
- Publishing writes the frames and a manifest by the project's templates, and the engine files if the project asks for them. Then it runs the project's after-publish command, if there is one.
- Engine files are the extra files a project asks for, such as sprite sheets or Godot `SpriteFrames` files. A shared file misses a finished clip that was never published. The line beside Publish names it as `profile/action_facing`. Publish that profile to add it.
- The editor is set on the [home screen](home.md). Without a choice, the system's default program opens the file.

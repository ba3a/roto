# Handoff and publish

## Purpose

This screen is the way out of Roto and back. Roto renders one layered `.ase` file for each clip. You paint on its `art` layer in your editor. Roto then publishes the finished frames into your project.

## Steps

1. Press Render all, or Render on one clip. Roto writes the handoff file. Beside the buttons, a line shows how many clips are done. From the third clip it also shows the time left. A render cannot be cancelled. A failure shows in the same place.
2. Press Open in editor on a clip. Paint on the `art` layer. Save the file.
3. Come back to Roto. The progress line shows how many frames you painted.
4. Optional: tick Publish mirrored on a clip whose facing has a mirror pair.
5. Optional: press Show flipbook on a clip to play it. Check the loop seam and the onion skin.
   The art lint under the player lists what looks wrong in your painting. Press a finding to see it.
6. Optional: under the player, set Retime speed or Use frames to publish a clip faster, slower or with fewer frames.
   The Retimed player shows the result. Press Save retime to keep it.
7. Press Publish when every clip you want is ready.
8. Press Done.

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

## Gestures

| Gesture | What it does |
|---|---|
| Space | Plays or pauses the flipbook. |
| Left, Right | Steps the flipbook to the previous or next frame. |

## Tips and problems

- Roto reads the handoff files again when you return to its window. You do not need a refresh button.
- The flipbook reads the handoff file each time you open it. Open it again after you save in your editor.
- The lint checks the frames you painted and lists the others as not checked. It is off when the handoff cannot be read.
- A clip with unpainted frames is not published. Its progress line shows how many frames are left.
- Re-rendering never touches your painting. If Roto cannot keep it safe, Roto refuses and leaves the file as it is.
- Publishing writes the frames and a manifest by the project's templates. Then it runs the project's after-publish command, if there is one.
- The editor is set on the [home screen](home.md). Without a choice, the system's default program opens the file.

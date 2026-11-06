# Automated shots

Open the cinematic editor with T, then **Auto shots [G]**. The modal fills the
window and generates original camera paths inside the existing saved-path format.
It does not depend on ReForgedPlay or ReplayMod Cinematics.

1. Fly toward the vehicle before opening Auto shots. An aimed MCHR vehicle is
   selected automatically where possible. Click the target button to cycle nearby
   loaded vehicles and MCHR's distant tracked vehicles, or choose a fixed point.
   **Pick aimed / nearby** refreshes the list and uses the camera's centre, falling
   back to the nearest vehicle origin within 12 blocks when nothing is aimed at.
2. Choose **Orbit**, **Follow**, **Fly-by**, or **Mounted**. Orbit defaults to a full turn.
   Follow keeps a chosen distance/bearing.
   Fly-by travels from a negative along-track offset to a positive one while
   looking at the vehicle, with a separately editable sideways offset.
   Mounted holds a local camera position on a vehicle and follows its full body
   rotation. See the wing camera setup below.
3. Set video duration and replay In/Out. **Set action 1x** advances the action by
   exactly the video duration; **Freeze action** holds the recorded moment while
   the camera moves. The draft reports the resulting action speed.
4. Adjust distance/sideways offset, height, bearing or sweep, focus height and
   roll. Every start/end value is editable. Follow bearing 0 is ahead of the
   vehicle and 180 behind it. Fixed-point bearings use world heading zero (+Z).
   Easing changes camera offsets, independently of recorded-action speed.
5. Choose **Reference: Vehicle relative** (the default) or **World relative**.
   Vehicle relative moves and turns the entire path with the recorded vehicle's
   position and heading for Orbit / Follow / Fly-by. Aircraft pitch and bank do
   not tilt those camera paths;
   camera roll stays under the existing roll controls. World relative anchors
   the path at the target's position at Replay In. Follow/Fly-by also freeze the
   starting heading; world-relative Orbit uses world heading zero. Both modes
   continue aiming at the moving target, independently of the path's reference.
   With a fixed target or frozen action, neither reference follows new movement.
   Mounted instead uses the full body rotation; its World relative option freezes
   both the mount position and its reference rotation at Replay In.
6. The draft updates after typing pauses briefly. Blue is camera travel; green
   is the target's recorded route. Fixed points can be entered as XYZ. Vehicle
   motion is read in the background and cached for the selected vehicle.
   Drag the five numbered path points to refine the curve. **View: Top (X/Z)**
   edits horizontal position; **View: Side (X/Y)** edits height and X. Use both
   views to edit every axis. The selected point is gold; **< / >** select points
   when they overlap, including an orbit's start/end. **Add after point** inserts
   at the midpoint of the following time interval; **Remove point** removes an
   interior point. Keep 2-16 points with at least 1% of video time between them.
   **Reset path** restores five unadjusted points without resetting other fields.
   **Ctrl+Z** / **Undo** restores the preceding spline edit; **Ctrl+Y** or
   **Ctrl+Shift+Z** / **Redo** restores an undone edit. The draft retains the
   latest **32 actions**, including point drags, additions/removals and Reset path.
   A whole drag counts as one action. Clicking without moving or a rejected drag
   does not consume history. A new spline edit clears redo. Shortcuts also work
   while a text field has focus, without changing its contents or the placed
   timeline. History survives view/reference changes and resizing within this
   panel; closing Auto shots discards its draft history.
   **Fit view** fits both routes; the scale stays fixed during dragging.
   Point adjustments survive changes to fields, reference, view and window size
   within the draft. Switching reference reinterprets adjustments in that space:
   world XYZ for World, right/up/forward relative to heading for Vehicle.
   Points refine the generated route with a smooth offset spline, so an untouched
   orbit remains circular. Point times refer to video time and do not retime the
   action. Invalid drags, including crossing the focus, retain the last valid draft.
7. **Place shot** inserts the reviewed path; **Place & preview** also plays it in
   the main camera viewer. Placement refuses occupied ranges, including ranges
   inside an existing interpolated segment, and refuses backwards replay clocks.
   The default output location is zero for an empty path or 50 ms after its last
   key. **Append** restores that output location.
8. Placement is one Ctrl+Z undo step. The generated path appears as one timing
   range, with its start/end listed. **Samples: On** exposes individual camera
   samples for manual edits. Dragging the ending boundary retimes the whole
   generated move; Timing / speed also controls its entire range. Deleting a
   boundary with Samples off removes the generated shot as one undoable edit.

## Editing a placed auto shot

Select either boundary of an auto shot (or put the video cursor inside it with
no other key selected), then click **Edit auto shot** beside **Use camera** in
the inspector. Its settings, target, reference, rotation toggles and path points
are restored. Adjust them and click **Apply shot** or **Apply & preview**.
**Back to editor** cancels without changing the placed shot. Applying replaces
the shot as one Ctrl+Z undo step and preserves neighbouring shots. If the changed
duration would overlap the next shot, shorten it or use Timing / speed to make room.
The new Replay In/Out must also run forward across neighbouring shots.

Settings survive saved paths, clipboard export/import, undo/redo and timing
edits. Reopening reads the current shot duration and Replay In/Out, including
changes made through Timing / speed. Applying regenerates all its camera samples
and a constant action speed; it replaces any manual sample or variable-speed
clock edits inside that range.

Older auto shots contain baked keys but no original settings to recover. For
these, turn **Samples: On**, select an individual key, change its camera values
in the inspector, then **Apply values / update shot**. **Timing / speed** edits
their whole range without deleting them. Newly placed shots save their settings
and support **Edit auto shot**.

Point handles edit the draft before placement. Placement bakes the reviewed path
into ordinary saved camera keys, including a sample at each point's video time
(rounded to milliseconds). Refined camera motion therefore survives save/load,
retiming, playback and export. **Auto shots [G]** starts a new draft;
**Edit auto shot** reopens the existing one.

Tracking uses the chosen entity's MCHR server snapshots in `recording.tmcpr`.
Snapshots include vehicles outside vanilla tracking distance. The reader validates
packet framing and bounds, skips chunk bodies without retaining them, caps retained
samples, checks missing/destroyed entities and rejects gaps over 500 ms. Heading,
pitch and bank interpolation crosses +/-180 degrees by the short route. It never drives a vehicle
or advances a hidden second world. Ordinary source-time interpolation keeps slow
motion, freeze and export deterministic. Cancellation interrupts background reads.

Generated cameras use up to 600 samples at a nominal 60 samples/second, with a
shared smooth spline between the already eased samples. Short 60 FPS trailer
shots retain fast target motion more accurately than the older 20 Hz sampling.
The 600-sample bound reduces sampling density on shots longer than about ten
seconds. Regenerate older coarse auto shots to benefit from the higher detail;
existing saved camera keys remain unchanged. Orbit / Follow / Fly-by aim at the
target's focus height; Mounted uses its configured viewing direction. All modes
save ordinary camera keys. The First person option below saves spectator
keyframes for the selected recorded player. Paths do not
perform terrain or obstacle avoidance; inspect the main viewer before exporting.
Grouping is editor-only metadata saved on camera keys, and survives normal saved
paths, clipboard export/import, timing edits and undo/redo. Broken group boundaries
reveal the remaining samples rather than hide them.

Choosing Follow creates a draft. Use **Place & preview** to see it follow during
path playback. Flying close to a vehicle or clicking it in free flight does not
attach the camera; use Mounted and Place & preview for an attached camera shot.
The free-flight spectator controls accept players.
For moving follow shots, select a vehicle, keep Target motion On, and choose Replay
Out after In. See the [follow vehicle audit](follow-vehicle-audit.md) for findings
and the remaining in-game checks.

## Wing camera setup

1. Select a recorded aircraft and choose **Mounted**. Keep **Target motion: On**
   and **Reference: Vehicle relative**. Set Replay In/Out to the desired action.
2. Adjust **Side offset**, **Up** and **Forward** in aircraft-local blocks. The
   starting preset is Side 8, Up 1, Forward 0; aircraft sizes differ, so inspect
   the main viewer and adjust it to sit just above the wing. Use a negative side
   offset for the opposite wing, or negative forward for a tail camera. Equal
   start/end offsets keep the mount fixed; different values slide it along the body.
3. **Look yaw** 0 / **Look pitch** 0 looks forward along the aircraft. Look yaw
   180 looks backward; positive pitch looks down. Roll start/end add view tilt.
   These rotations are composed in the aircraft frame, so an angled wing camera
   follows the bank correctly.
4. **Follow yaw / pitch / roll: On** follows the full body rotation. Each toggle
   removes that aircraft axis from the view transform. To keep the view level
   while following heading, disable pitch and roll and leave the look pitch and
   roll offsets at zero. The camera's *position* always follows the full body
   rotation so it stays on the aircraft even when view axes are disabled.
5. Click **Place & preview**, then check a turn, steep climb and bank before
   export. Save/load, undo/redo and rendering use the generated ordinary camera
   path. Changing the source replay range after placement does not regenerate
   its attachment; use **Edit auto shot** and Apply to regenerate the mount for
   the new aircraft maneuver.

## First-person combat and vehicles

For a player's view, open **Auto shots [G] > First person**. Click the target
button to cycle loaded recorded players, including pilots and gunners. Set
**Replay In**, **Replay Out**, **Video duration** and **Video start**, then use
**Place & preview**. Camera offsets and diagram points are disabled for these
shots: the recorded player's aim and action define the camera. Seek to a time
when the player is loaded before picking them. Reopen with **Edit auto shot**
to change the player or range later.

Player-view playback selects first person even if you previously used F5. Render
updates copy held items, item-use state, swing and arm aim while paused and during
export as well as normal playback. Forge item renderers receive the recorded
player so they can read that player's weapon animation state. For MCHR pilots
and passengers, the view uses the seat's configured camera position attached to
the recorded body pose and bank. The player's body is hidden in first person.
Leaving the view restores the ordinary camera roll; no observer mount or pilot
controls are applied to the recorded vehicle.

For a rigid vehicle camera, select a loaded vehicle in the other shot modes and
click **Cockpit preset**. This fills Mounted side / up / forward and look angles
from the vehicle definition, enables target motion and follows all three body
rotation axes. Adjust the offsets if needed, then **Place & preview**. This view
does not include player hands. For a distant-only vehicle, move to where it is
loaded to read the preset, or enter Mounted offsets manually.

Only actions present in the replay can be reproduced. Mod-specific ADS, scope,
reload and HUD effects still depend on what the weapon mod records and exposes;
the full Wargames modpack needs an in-game combat/cockpit preview and export check.

Mounted tests cover local body offsets, composed view rotations, independent
view axes, full loops and barrel rolls, diagram dragging in both references,
frozen action, saved-path playback, and control bounds at four window sizes.
An in-game visual check of wing clearance, preview and export remains required.

Automated verification covers orbit radius/focus, all three shot types, moving
target headings, camera easing independent of action speed, frozen action, angle
wrap, bounds and invalid parameters, collision rejection against existing timeline
segments, atomic placement/undo/redo/delete, grouping serialization/retiming, parser
framing, cancellation, missing/destroyed entities, and actual PlaneTest F-16 motion.
Reference-mode tests cover all three shot types with a translating, climbing,
turning target. Curve tests check nonuniform point tangents, exact saved handles,
the 600-key limit, and dragging in both spaces/views, including millisecond
rounding on 101 ms shots. Native-control tests check layout at four window sizes,
draft-only editing, overlapping endpoint selection, and retained adjustments.
Opt-in GPU tests check path/handle drawing and diagram clipping in Top/Side at
three window shapes with a doubled framebuffer scale. Full in-game preview and
export still require a visual check in the complete Wargames instance.

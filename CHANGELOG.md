# Changelog

## 2.8.0 (Minecraft 26.4)

- The RPG view now stays on. If it was on when you left a world, quit the game or died, it switches back on by itself when you join again or respawn. Press **0** to turn it off and it stays off.

## 2.7.2 (Minecraft 26.4)

- Walking into a room in the RPG view now switches to the room view in one clean step. Before, the world could show half cut away for a moment, and with shaders the whole screen could flash white or show the rock under the house while the room was still being drawn.
- The room view now turns on while you stand in an open doorway, so the house no longer flashes up cut flat at door height on the way in.
- Inside a room the sky shows straight away instead of fading in over the rock and the hills around the house.
- With Sodium, the world around a room sometimes stayed in view instead of fading into the sky, depending on the launch. It now fades every time.
- Underground in the RPG view the screen could go black, covered by a dark stone texture, and stay that way. Minecraft 26.4 darkens the screen when the camera is inside a block, and the RPG camera sits up in the ground it cuts away.

## 2.7.1 (Minecraft 26.4)

- The freecam panel now starts in the middle of the left edge instead of the top-left corner, so it stops covering your minimap (Xaero's and most others live up there). If you already moved it with `/zocular hud`, it stays where you put it.
- **H** now goes full, compact, hidden, then back to full, so you can clear the panel off the screen completely while you fly. A short message tells you how to bring it back.

## 2.7.0 (Minecraft 26.4)

- Zocular now runs on Minecraft 26.4, with everything from 2.7.0 below: the white outline on whatever you aim at in the RPG view, and all the earlier RPG view, room view and camera work.

## 2.7.0 (Minecraft 26.3)

- The RPG view has no crosshair, so the mob, player or thing you're aiming at now gets a white outline, the same outline as the Glowing effect. It only shows when it's close enough to hit, and never on anyone who's invisible. Turn it off with Outline your target under Camera > RPG view.

## 2.6.2 (Minecraft 26.3)

- Underground, the RPG view now shows only the cave you're in, open at the front like a room and with the lights on, while everything around it fades into the sky. Before, the view sliced the rock flat around you, so ores and other caves showed all around. Ores in your cave's own walls still show, the same as standing there. Turn it off with Room view under Camera > RPG view.
- With Room view off, the rock the view cuts through underground is drawn as plain stone instead, so ores and other caves stay hidden there too.
- Mining or placing a block in the room or cave you're in updates the view straight away. Particles in the rock the view hides, like a spawner's flames or the crumbs of a block someone breaks there, are no longer drawn floating in the sky.

## 2.6.1 (Minecraft 26.3)

- Your character no longer jitters on screen in the cinematic camera, the RPG view or the overhead view when you move fast, like flying straight up in a close shot. These cameras now follow you on the game's own clock, so the picture stays smooth at any frame rate.
- With Entity Culling installed, mobs, NPCs, chests and modded blocks like furniture no longer vanish in the RPG view when the roof is cut away. Entity Culling still counted the hidden roof as a wall.
- Chests, beds, signs and modded furniture in a room now get the room's lights instead of staying dark, and the ones on a cut-away roof or upper floor are hidden with it instead of floating in the sky.

## 2.6.0 (Minecraft 26.3)

- New room view for the RPG view. Step inside a closed room and only the room is drawn, open at the front like a doll's house and with the lights on, while everything around it fades into the sky, like walking into a house in the handheld games. Walk back out and the world comes back. Turn it off with Room view under Camera > RPG view.
- Roofs are cut away a new way: the blocks above you are left out of the chunks instead of being clipped by the camera, so the sky no longer shows through the cut, and it works the same with Sodium. The tops left showing are lit like open ground.
- Mobs standing on a cut-away roof, or outside the room you're in, are hidden with it, rain doesn't fall around a room, and no block outline floats where blocks are hidden.

## 2.5.0 (Minecraft 26.3)

- The RPG view now works indoors. Under a roof, a floor above you, leaves or behind a hill, everything above your head is cut away, so you see yourself and the room from above, like indoors in the handheld games. The camera no longer jumps in or gets stuck against ceilings. Turn it off with Cut away roofs under Camera > RPG view.
- Zocular now comes in 14 more languages and follows your Minecraft language: Spanish (Spain and Mexico), Brazilian Portuguese, Italian, French, German, Polish, Russian, Ukrainian, Turkish, Chinese (Simplified and Traditional), Japanese and Korean.

## 2.4.0 (Minecraft 26.3)

- New RPG view (<kbd>0</kbd>): a top-down camera like a handheld RPG. North stays at the top of the screen, <kbd>W</kbd> <kbd>A</kbd> <kbd>S</kbd> <kbd>D</kbd> walk up, left, down and right on the screen, and you turn to face the way you walk. The mouse still aims, so you can mine and build what is in front of you. <kbd>[</kbd> and <kbd>]</kbd> turn the camera a quarter at a time, and holding Zoom while you scroll raises or lowers it. Walking under a roof or a tree doesn't make the camera jump in. Height, angle and lens are under Camera > RPG view.

## 2.3.0 (Minecraft 26.3)

- New League mode (<kbd>=</kbd>): the overhead camera with League-style controls. Right-click somewhere to walk there (hold it to steer), left-click to mine or hit (out of reach, you walk over first), and Shift + right-click to place blocks or open things. <kbd>R</kbd> switches between three cameras: Follow, Free (push the mouse against a screen edge to pan, middle-click brings it back) and Auto-turn (swings round behind the way you walk). A box in the corner shows which camera is on.
- Fixed the screen bouncing when you held Zoom in third person. Minecraft counts a held key as many presses, which flicked the far view on and off; every Zocular key now reacts once per press.
- The far view now goes to a set Pull-back distance (12 blocks to start, under Camera) and stays there until you press Zoom again. Scroll still moves it in or out.
- The overhead view moved from <kbd>U</kbd> to <kbd>-</kbd>, because Xaero's Minimap uses <kbd>U</kbd> for waypoints. If you were still on <kbd>U</kbd>, it moves over by itself.

## 2.2.0 (Minecraft 26.3)

- New overhead view (<kbd>U</kbd>), like a strategy game: the camera hangs above you at a fixed angle and a mouse cursor appears. Click what the cursor is on to mine, build, open chests or hit mobs, within your normal reach (the block outline shows when you can). <kbd>W</kbd> <kbd>A</kbd> <kbd>S</kbd> <kbd>D</kbd> move you up, left, down and right on the screen, <kbd>[</kbd> and <kbd>]</kbd> turn the camera, and holding Zoom while scrolling raises or lowers it. Height, angle and lens are under Camera > Overhead view. The new Zocular title shows for a moment when it switches on (Show the title turns that off).
- New blue Zocular title and icon, and the settings screen and HUD panels are blue to match.
- Far third-person view is back: in F5, press Zoom (<kbd>C</kbd>) to swing the camera far out behind you, scroll to take it as far as 96 blocks (up to 256 in the settings) or back in, and press Zoom again to come back. You keep playing normally the whole time, and fog is pushed out with the camera so the world doesn't vanish. Turn it off under Camera > Zoom key pulls the camera back.
- Camera paths can now play while you keep playing: turn on Camera Path > Play while it runs, set your keyframes in freecam and press Use. During the shot, your movement, mouse and clicks go to your player, so you can walk, build or fight on camera. Freecam (<kbd>F4</kbd>) stops the shot, and when it ends the camera comes back to you.

## 2.1.0 (Minecraft 26.3)

**Cinematic camera**

- A new Auto style directs the scene for you: it tracks alongside you, chases low behind you, leads from the front, sets up roadside cameras you ride past and pulls out for wide shots, cutting between them like a film. Tripod, chase, side and orbit are still there if you want one kind of shot.
- Fixed the cinematic camera shaking: walking bob, hurt tilt and sprint FOV changes no longer reach it, and pulling in from walls is smoothed.
- Cinematic shots have their own lens (field of view) setting.
- Next Shot (<kbd>R</kbd>) always cuts to a different angle.

**HUD**

- Every Zocular HUD element can be dragged to a new spot in the new HUD editor (Interface > Move HUD elements, or `/zocular hud`).
- The zoom level moved to the top right and steps below any potion effect icons.
- The freecam panel shows a Hide button: <kbd>H</kbd> switches it between full and compact, and it can be turned off completely in the settings.
- The camera path progress bar sits above the hotbar.

**Other changes**

- New default keys: Zoom <kbd>C</kbd>, Freecam <kbd>F4</kbd>. If you were still on the 2.0 keys (Z and K), they move over automatically; keys you picked yourself are left alone.
- The settings screen links to the Banana Sandwich website (bananasandwich.us), Discord, the bug tracker and donations.

## 2.0.0 (Minecraft 26.3)

Zocular 2.0 is a complete rewrite. Settings from 1.x are not carried over; the new config lives in `config/zocular.json`.

- New settings screen with pages for zoom, the cinematic camera, freecam, camera paths, third person, the interface and controls. Every option explains itself, and changed values can be reset one at a time or a page at a time.
- Smoother zoom from 1.1× up to a configurable maximum of 100×, with mouse speed that follows the zoom and optional look smoothing.
- Cinematic camera with tripod, chase and orbit shots, letterbox bars, vignette and optional Iris shader switching.
- Freecam that collides with blocks by default, with sprint boost, scroll-wheel speed and an automatic exit when you take damage.
- Camera paths recorded with the mouse in freecam and played back along a smooth spline.
- Third-person distance, shoulder view and camera roll.

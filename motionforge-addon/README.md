# MotionForge — standalone model/action framework scaffold

MotionForge is a separate Forge addon intended to work alongside the supplied `DamageOverhaul` project. It does **not** depend on a third-party animation mod. Its intended direction is to capture supported Minecraft model poses, normalize them into its own rig format, and edit/play animation clips itself.

## Target configured
- Minecraft 1.20.1
- Forge 47.2.6
- Java 17
- Official Mojang mappings

## Implemented in this scaffold
- Separate Forge mod entry point (`motionforge`)
- JSON-facing combat action template with validation
- Creation/loading of `config/motionforge/actions.json`
- Neutral rig data types: `RigBone`, `BoneTransform`, `PoseFrame`, and `AnimationClip`
- `ModelCaptureAdapter<T>` boundary for renderer/model-specific capture implementations

## Important limits
These are data contracts, not a finished in-game animation system. No renderer adapter has been implemented yet; no model geometry is extracted at runtime; no pose playback or in-game editor exists yet; and hitbox keyframes are not yet evaluated against entities. A generic adapter for arbitrary third-party models cannot be promised because Minecraft renderers do not expose one universal editable skeleton API. Support will be added by model family, starting with vanilla player/biped models, then armor and selected entity/item model types.

## Intended implementation order
1. Implement a client-only capture adapter for the vanilla player/biped model and verify it in a dev client.
2. Add a pose-recording session and save clips to JSON.
3. Add debug rendering for rig bones and moving hitboxes.
4. Add server-authoritative action playback/hitbox evaluation and interruption rules.
5. Build the in-game timeline editor and item-to-action assignment UI.
6. Add additional model adapters and support for armor, mobs, and weapon-specific models.

## Build
Use JDK 17, then run `gradlew.bat build` on Windows or `./gradlew build` on Linux/macOS. The first Gradle build requires network access to download ForgeGradle and Minecraft/Forge dependencies.

## Config
The first launch creates `config/motionforge/actions.json`. The action and animation data structures are not yet wired into one persisted animation library; that is a next implementation step.

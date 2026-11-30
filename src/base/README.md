# cyan_potion_base

cyan_potion_base is the base part of cyan_potion.

## Logic and presentation rates

Set a positive `commonSettings.logicFPS` in X8l for fixed logic updates and use `maxFPS` for the independent
presentation cap. The engine advances at most five missed logic steps on one pass and presents at most once.
The default `logicFPS=0` keeps the existing cadence for older settings. With a fixed logic rate, a nonpositive
`maxFPS` lets presentation run without a software cap.

Native windows use display synchronization by default. Set `vSync=0` to exercise a presentation cap above
the display refresh rate. Scenes can use `GameWindow.shouldSimulate()` to honor `pauseWhenHidden=1` while
continuing input and automation servicing when minimized. Gameplay clocks with an elapsed-time accumulator
should reset that accumulator on an intentional suspension.

## Window video recording

Native games can opt in by setting `-DcyanPotion.video.output=path/to/gameplay.mp4` before the Java main class.
The recorder captures the rendered game framebuffer before presentation. It records video only, at 30 FPS by default.
Set `-DcyanPotion.video.fps=24` to select a rate from 1 to 60. FFmpeg with the `libx264` encoder must be available
on PATH, or set `-DcyanPotion.video.encoder` to its executable path.

`GameWindow.stopVideoRecording()` ends capture without closing the game. Closing the window also finalizes the file.
The encoder runs off the game thread and accepts frames through a bounded pool. The initial framebuffer sets the
recording size. Resized frames fit inside that canvas with their aspect ratio preserved. Long gaps while minimized
or stalled are omitted. Existing MP4 files are preserved. Encoding errors appear in the game log and the
`<video-name>.ffmpeg.log` file next to the destination.

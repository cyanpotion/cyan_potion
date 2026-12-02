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

Standalone GLFW applications that use Java2D for buffered images can call
`OffscreenJava2D.configureWindowsPipeline()` before AWT initializes. On Windows this defaults Java2D
to its software pipeline, keeping AWT available for the system clipboard and leaving GLFW presentation
on OpenGL. The standard `sun.java2d.d3d` JVM property and `J2D_D3D` environment variable take precedence.

## Performance probe

Set `-DcyanPotion.performanceProbe=path/to/log-directory` to collect startup milestones, frame percentiles,
window and framebuffer sizes, content scale, JVM memory, and resource counts. The probe logs a stage breakdown
for frames of 50 ms or more. Stage totals can overlap. For example, a canvas upload can also be part of scene
drawing. The watcher writes the logs off the game thread and retains a bounded history.

Each sample counts all frame intervals since the previous sample. Its percentiles, maximum frame time and
count of frames over 50 ms use up to the latest 2,048 intervals from that sample.

The Heroic and Ember Weir scenes report canvas rendering and texture uploads. The probe also reports
framebuffer readback, presentation, and game save writes when they occur. Heroic records terrain demand loads,
background prefetch and cancellation. Window recording adds captured frames, drops, peak queue depth and
the time from a stop request to publication.

Rotating saves report staging file creation (`SAVE_STAGE_CREATE`), serialization and writing (`SAVE_STAGE_WRITE`),
successful and failed lock acquisition (`SAVE_SLOT_LOCK` and `SAVE_SLOT_LOCK_FAILURE`), status reads
(`SAVE_STATUS_READ`), generation moves (`SAVE_GENERATION_MOVE`) and obsolete generation deletion
(`SAVE_GENERATION_DELETE`). Inside `SAVE_STAGE_WRITE`,
`SAVE_STAGE_FILE_WRITE` counts and times individual writes to the staging file after batching. The remaining time
covers encoding, buffering and the stream lifecycle. Atomic file writes, including
the rotating save status, report preparation of the directory and temporary file (`ATOMIC_FILE_PREPARE`), writing
and closing the stream (`ATOMIC_FILE_WRITE`) and the final move (`ATOMIC_FILE_MOVE`). These timings appear in
`workMs` for long frames and in the `work` totals for the run.

On Windows, a thread waiting for a rotating save slot can be interrupted while another thread or process holds
the lock. Cancelling a save while it waits keeps the published generation readable and discards its staging file.

Screenshot capture reuses one direct readback buffer per window. A framebuffer resize or window close
releases the buffer. The returned image owns separate pixels and can be encoded on a worker after later captures.
Use `FramebufferCapture.encodePng(image)` for in-memory lossless PNG encoding of detached RGB or ARGB images.
It applies a faster compression setting and uses segmented storage for the encoded byte stream.
The probe reports total capture (`SCREENSHOT_READBACK`), pixel readback (`SCREENSHOT_PIXELS`) and the
top-down image copy (`SCREENSHOT_IMAGE_COPY`).

Set `-DcyanPotion.imageDecodeDiagnostics=true` to log the active resource names and worker stacks
when a parallel classpath image batch is still pending after five seconds. The Silt Canal CI smoke
step enables this option and preserves the engine log with its other artifacts.

## Window coordinates

`GameWindow.viewport()` reports the logical canvas, GLFW client area and physical framebuffer extents on
the game thread. Mouse callbacks convert client coordinates with the client dimensions and preserve
positions outside the edges. `WindowViewport.scissor(...)` uses the framebuffer dimensions and returns a
bottom-left OpenGL rectangle, including pixels based on their centers. Use the scissor result to clip
logical UI or world views before framebuffer readback.

## Desktop input in native automation

Launch with `-DcyanPotion.window.disableDesktopInput=true` to keep a native window while isolating it
from desktop keyboard, pointer, text, and file drop input. The window still processes resize and close
events. Scene code that polls the window pointer can check `GameWindow.isDesktopInputEnabled()` and
continue to route automation commands through its usual controller. Desktop input is enabled by default.

## Retained ARGB canvases

`ArgbCanvas` keeps a Java2D image across frames. Use `draw(painter)` for a full redraw or
`draw(rectangle, painter)` for a change with known bounds. The painter uses canvas coordinates and the
backing raster clips drawing to the rectangle. For a moving object, include its previous and current
footprints so the painter can erase the old pixels.

On the render thread, `uploadTo(texture)` merges a pair when its bounding rectangle costs no more pixels than
two separate uploads. Other regions are submitted individually.
The ninth separated region collapses the pending set into its bounding rectangle. One temporary direct buffer
holds the largest region for that submission. The method returns the sum of submitted bytes, or zero for an
unchanged canvas. First use, replacement storage, or a separate engine texture upload triggers one full refresh.
Use a dedicated destination texture and the ordinary texture draw path to present it. The performance probe
splits Java2D painting from staging and texture upload.

Callers that already own an ARGB buffer can use `Texture.updateArgbPixels(x, y, width, height, pixels)`
with tightly packed rows. The engine restores the caller's unpack and texture binding state. Upload and readback
also preserve the caller's compatibility-context color scales, biases, and mapping while copying raw pixels.
For consecutive same-size RGBA uploads, use `Texture.RgbaUploadBatch` on the context thread with
try-with-resources. It reuses pixel transfer snapshots on compatibility contexts. Leave pixel unpack and
color transfer settings untouched between calls. Each built-in
upload restores those settings before returning and leaves its texture bound. A custom bake uses the normal
method, after which the batch reads the current settings again.
`RgbaUploadBatch.consecutive(width, height)` also reuses the last binding on a compatibility context.
Use it when each upload follows the previous one without other changes to the active unit or its 2D binding.
[Native framebuffer comparison](../demo/README.md#windows-原生发布验证)

## Transient resources

`ResourceManager` keeps a descriptor registered after a normal resource close so callers can load the
same instance again. For a scene-owned temporary descriptor that will never be reused, close the resource
on its owning thread and call `unregisterIfUnused(descriptor, instance)` after retiring all uses of it.
This removes the cache reference once the instance is nonresident and has no queued or running preload.
A replacement for the same descriptor and a resource that failed to close remain protected.

`ResourceInfo.of` shares reachable descriptors within each resource class. Later lookups clear collected
descriptors from the interner in small batches. File-based loaders resolve the VFS object on the first
`getFileObject()` call, so generated resources and descriptors used only as keys skip file resolution.
VFS shares file handles that callers still hold and allows the garbage collector to reclaim idle file handles.

`ImageDecoding.readResource(Anchor.class, resourceName)` decodes bundled images using the installed ImageIO readers.
Seekable local picture textures use a read buffer of up to 32 KiB. Bundled images of up to 4 MiB use a memory
cache per image. With disk caching enabled, larger images in an expanded classpath directory use the local file
as the seekable input, and larger JAR entries cache encoded bytes on disk in 64 KiB blocks. Picture textures
loaded through VFS ZIP and JAR providers use the same size-based caches. The stream fallback for local pictures
uses the same size limit. Other resources use the configured ImageIO cache.

`ResourceManager.usage()` reports registered keys, resident instances and tracked resident bytes
separately. The native release suite checks repeated OpenGL texture and OpenAL buffer release.
[Native resource validation](../demo/README.md#windows-原生发布验证)

## Window video recording

Native games can opt in by setting `-DcyanPotion.video.output=path/to/gameplay.mp4` before the Java main class.
The recorder captures the rendered game framebuffer before presentation. It records video only, at 30 FPS by default.
Set `-DcyanPotion.video.fps=24` to select a rate from 1 to 60. FFmpeg with the `libx264` encoder must be available
on PATH, or set `-DcyanPotion.video.encoder` to its executable path.
At 4K and 30 FPS or above, the recorder uses six x264 slice threads when the JVM reports at least 16 available processors.

`GameWindow.stopVideoRecording()` ends capture without closing the game. Closing the window also finalizes the file.
If saving stalls for 35 seconds after a stop request, the recorder terminates the encoder and removes the unfinished MP4.
The encoder runs off the game thread and accepts frames through a bounded pool. The initial framebuffer sets the
recording size. On OpenGL 3.2 or later, captures of at least 2,073,600 pixels can use one asynchronous pixel buffer
while the encoder has spare buffers. A stop request includes an in-flight capture if its GPU transfer has completed.
Resized frames fit inside the initial canvas with their aspect ratio preserved. Long gaps while minimized or stalled
are omitted. Existing MP4 files are preserved. Encoding errors appear in the game log and the
`<video-name>.ffmpeg.log` file next to the destination.

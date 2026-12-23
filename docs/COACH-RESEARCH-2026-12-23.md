# Bidik 2.0 local AI coach — release gate

**HOLD — research candidate, not a release.** Based on feature/bidik-2-camera
at f0129d2; existing camera and editor work preserved. No new public tag, release, or production model is justified by these results.
The maintainer requested integration to main specifically for phone testing.

## Changes
- Actual camera-view RGB sampling honoring crop, rotation and YUV strides.
- Optional local ONNX encoder and validation-selected nonlinear crop ranker:
  pooled spatial features, candidate ranking, face-preserving geometry,
  feasible zoom restrictions, conservative keep-frame decision.
- No external API needed for this model. The production, QA and debug builds
  deliberately do not load unapproved research weights. Research variant
  accepts locally prepared model files in its private sandbox only.
- Keep tracking separate from initial visual inference; deliver initial
  result promptly, reject stale sessions, improve reduced-motion behavior,
  scan pulse, shutter feedback, zoom selection and reticle transitions.
- Existing editor, preview, aspect ratios and controls remain intact.

## Evidence (2026-12-23)
- Rust host tests: 19 passed.
- Full Android Gradle debug JVM tests: 33 passed, zero failures.
- Research, QA and Release Kotlin compilation: passed.
- FCDB: 299 train, 74 validation, 59 held-out photos downloaded successfully.
  Train/validation/test IDs separate; sample is not the entire benchmark.
  Selection performed on validation only; research photos and learned
  weights not included. Dataset terms are research-only.
- Camera viewport simulation: padded YUV420 -> actual Kotlin sampler ->
  desktop ONNX Runtime CPU -> actual Kotlin spatial pooling and ranker;
  native face/crop CLI in the same viewport.
  This is a host simulation, not CameraX timing on a physical Android device.

| Method | Mean crop IoU |
| --- | ---: |
| Original V2 composition with or without face guard | 0.5838 |
| Whole center viewport | 0.5958 |
| RGB-only fallback | 0.5958 |
| Research semantic model | 0.6125 |

Against center, model better on 28, worse on 18, tied on 13.
Mean improvement +0.0167; exploratory paired bootstrap 95% interval
approximately +0.0019 to +0.0331. This does not establish Framed parity.
The RGB-only fallback produced the center viewport on all 59 photos.

| Host stage | P50 (ms) | P95 (ms) |
| --- | ---: | ---: |
| Kotlin YUV sampler | 1.23 | 6.94 |
| Native face guard / composition | 23.96 | 42.64 |
| Desktop ORT encoder | 4.91 | 13.12 |
| Kotlin rank head | 9.35 | 39.55 |
| Sum per photo | 42.89 | 78.93 |

No camera-open latency, tap-to-overlay delay, phone thermal throttling,
tracking accuracy during movement, or live capture/edit UX was measured.
No independent matched Framed benchmark or original proprietary model is
available. Its public materials do not establish an equivalent offline
algorithm.

## Release requirements still open
1. Obtain a distributable model and appropriately licensed training data;
   preserve separate model/documentation provenance.
2. Improve composition quality on a fresh, representative held-out suite
   covering people, groups, landscapes, streets, objects, clutter and low
   light; compare against simple center baseline and human preference.
3. ARM64 physical camera: measure cold start, tap-to-first-visible guidance
   (P50/P95), tracking, zoom, shutter and editor; test thermal stability,
   orientation and camera lifecycle. Verify motion and accessibility visually.
4. Build and verify signed production APK/AAB and release evidence only
   after gates pass. No release or replacement of existing installations now.


## Follow-up: tracking and varied zoom
Additional creator demos were visually observed on TikTok (Instagram's reels
grid prompted for sign-in before playback):
- https://www.tiktok.com/@shootframed/video/7698539871811505422 :
  architecture framed within palm trees, narrow outlined candidate positioned
  on the glass facade, followed by a centered framing transition and editor.
- https://www.tiktok.com/@shootframed/video/7710304334319226125 :
  broad coast preview -> tighter composition featuring palms and path, rather
  than cropping around the brightest object (the sun); editor follows capture.
  These are edited demos, not controlled timings or evidence of the private model.

The fallback uses border-color contrast and existing geometry to avoid treating
uniform background as an equally salient subject. This is still a heuristic,
not a semantic model. On the 64 available masked FCDB previews without face
guard it selected 8 tighter frames (width .70–.85); the other 56 were kept.
This exploratory evaluation is not an independent release gate.

Short tracking gaps now enter a recovery state: stop auto zoom, remove ready
state and direction cues, fade last valid outline for up to 420 ms; reacquire
against the immutable anchor using the measured absolute lens zoom ratio.
Bounded recovery ends after 850 ms or 18 misses, avoiding false lock on a
different scene. The selected crop spans 0.4–1.0 normalized width before
hardware zoom limits, allows physical movement on a fixed-zoom lens, and is
not constrained to one hardcoded zoom size.

Main's CI uploads separate QA and research APKs only after build and package
audit. No GitHub Release is created. Research uses local separately prepared
weights only, never included in the repository or CI artifact.

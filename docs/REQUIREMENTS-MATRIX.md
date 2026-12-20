# Verifikasi Bidik

Status berlaku untuk seluruh kriteria per baris. NOT RUN mencakup tes parsial. Periksa kolom catatan dan log untuk bagian yang sudah diuji. Path relatif terhadap root proyek.

|ID|Kriteria|Status|Implementasi|Perintah|Bukti|Catatan|
|---|---|---|---|---|---|---|
|AC-01|Repo utuh, toolchain pinned, clean build dari checkout baru|NOT RUN|README.md, gradle/wrapper, Cargo.lock|./scripts/verify.sh|docs/verification/clean.log|Local std rebuilt from source. Full NDK path untested|
|AC-02|Permission deny permanent deny settings dan recovery|PASS|MainActivity.showCamera|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|API 26 emulator deny, permanent deny and Settings recovery verified|
|AC-03|Preview CameraX aktual, focus exposure flash zoom capability|NOT RUN|MainActivity.bind, gestures, toolbar|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|OEM capability and control response unverified|
|AC-04|Pause dan resume 20x, busy, rotate saat capture dan scan|NOT RUN|CameraTest.recreateAndPause|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Busy and rotation during capture require lab|
|AC-05|JPEG native decodable, orientasi, viewport chart dan ukuran foto|NOT RUN|Photos.capture, MainActivity.bind|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Need chart, native dimensions and EXIF|
|AC-06|Storage penuh, MediaStore pending, SAF lama, thumbnail dan share|NOT RUN|Photos.kt, review|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Disk full, interrupted writes, SAF and MediaStore need lab|
|AC-07|UV alias, stride, offset, bounds, truncated buffer, close dan lifetime|NOT RUN|frame-jni sample, stride|./scripts/verify.sh host|docs/verification/host.log|Only Y accessed. No UV code. Proxy close in finally|
|AC-08|Worker bounded, generation/request ID dan stale frame rejected|NOT RUN|Pipeline.process, MainActivity.render|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Latest-only, session and ID gates. Race stress outstanding|
|AC-09|Format, clippy, unit tests, workspace Android dan desktop|PASS|crates/*|./scripts/verify.sh host|docs/verification/host.log|Rust workspace including JNI|
|AC-10|External checker 6 kasus via CLI production core|PASS|frame-cli, tests/external/check_crops.py|./scripts/verify.sh host|docs/verification/host.log|Unmodified external checker|
|AC-11|Property test aspect, integer output, integral vs naive dan inverse transform|PASS|frame-core geometry, geometry_and_groups, integral|./scripts/verify.sh host|docs/verification/host.log|Normalized properties, raster ratios, direct sums and inverse|
|AC-12|Subject guard, low info, no-op, diversity, protected group|PASS|frame-core localized_detail, geometry_and_groups|./scripts/verify.sh host|docs/verification/host.log|Includes guards, dark, no-fit, keep and diversity|
|AC-13|Scan ke 1–3 thumbnail asli, pilih, manual box, cancel dan retry|PASS|Pipeline.process, edit, render|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Luma thumbnail, manual lock, retry and countdown cancellation verified|
|AC-14|Panduan satu arah dengan sign benar dan aksesibilitas|NOT RUN|frame-tracking timing, MainActivity.render|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Synthetic signs tested. Verify real directions and TalkBack|
|AC-15|ID/EN, TalkBack, scale font, insets, portrait dan landscape|NOT RUN|res/values*, MainActivity|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Test font scales, insets, both orientations, screen readers|
|AC-16|Reference saat user memilih tidak stale, real visual motion|NOT RUN|Pipeline.ref and Frame.agrees|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Synthetic reference test. Need moving camera and stale selection|
|AC-17|Translation scale rotation error dan inliers tercatat|PASS|frame-tracking motion|./scripts/verify.sh host|docs/verification/host.log|Known translation, scale, rotation. See inliers, residual and max corner|
|AC-18|Occlusion, scene cut, parallax, low texture dan Lost|NOT RUN|reference_and_occlusion, motion|./scripts/verify.sh host|docs/verification/host.log|Synthetic cut, occlusion and flat rejection. Parallax not validated|
|AC-19|Gyro hilang, UNKNOWN timestamp, visual-only mode|NOT RUN|Pipeline cameraTime|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Visual only. No IMU used. UNKNOWN source not separately controlled|
|AC-20|Zoom pending atau lens switch tidak memalsukan Ready|NOT RUN|MainActivity.zoomTo|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Pending guard, no verified lens switch detection|
|AC-21|Ready dwell, one-shot haptic, auto opt-in, cancel dan cooldown|NOT RUN|AutoTest, StabilityTest, render|./gradlew testDebugUnitTest|docs/verification/android.log|JVM dwell and cooldown tested. Physical haptic and auto disabled in production|
|AC-22|Izin bobot data dan kode, manifest serta hash verified|BLOCKED|models/manifest.json, docs/ML.md|sha256sum student_best.pth|docs/verification/model.txt|Pinned SHA and size matched. Underlying rights not cleared|
|AC-23|Training pairwise, split dan export dengan smoke test sintetis|PASS|tools/train.py, frame-infer|./scripts/verify.sh host|docs/verification/host.log|Synthetic smoke only, split 25/3/2|
|AC-24|Model nyata di perangkat, golden parity, kualitas dan latency|BLOCKED|Research build and manifest|sha256sum student_best.pth|docs/verification/model.txt|No approved model, parity or mobile benchmark|
|AC-25|Fallback pada model gagal, timeout, nan dan asset missing|NOT RUN|frame-infer, frame-cli, MainActivity.model|./scripts/verify.sh host|docs/verification/host.log|Invalid and absent fallback tested on host. No neural runtime timeout|
|AC-26|A/B blinded real images, ties dan per-category CI|BLOCKED|tools/blind.py|python3 tools/blind.py score votes.csv|docs/verification/../ML.md|No licensed holdout or blinded human votes|
|AC-27|UI instrumentation dan screenshot semua state utama|NOT RUN|CameraTest, scripts/lab.sh|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Need complete state matrix|
|AC-28|Airplane mode clean install, scan, lock, shutter, review|PASS|MainActivity|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Offline QA x86_64 scan, select, ready, capture and review verified|
|AC-29|Kamera fisik nyata, bukti overlay dibanding JPEG|BLOCKED|docs/LAB.md|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|No authorized physical phone|
|AC-30|Stress captures 100x di lab, no duplicate dan no leak|NOT RUN|docs/LAB.md|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|100 unique synthetic JPEG captures passed. Long-term leak analysis pending|
|AC-31|Warm dan cold percentiles, FPS, jank, age, peak PSS|NOT RUN|tools/regression.py|./scripts/verify.sh host|docs/verification/host.log|100 CLI launches are not camera performance|
|AC-32|Sesi 15–20 menit, thermal adaptation, battery dan baseline|NOT RUN|Pipeline, PowerManager, docs/LAB.md|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Long session and battery baseline outstanding|
|AC-33|Final permissions, secrets, app export, backup, delete temp dan privacy|NOT RUN|AndroidManifest, scripts/audit.sh|./scripts/audit.sh|docs/verification/audit.log|Static permission and archive checks. Verify process death and backup|
|AC-34|Debug APK terinstal dan bisa diluncurkan|PASS|debug APK|./scripts/verify.sh device + docs/LAB.md|docs/verification/device.md|Install and launch verified on x86_64 API 26 only|
|AC-35|QA release-like R8 dengan JNI dan real camera|NOT RUN|QA APK, app/rules.pro|./scripts/audit.sh|docs/verification/audit.log|R8 and test signature. QA x86_64 launch, lock and capture passed. Real camera outstanding|
|AC-36|Produksi AAB dan APK, version/ID, ABI, size report|PASS|app/build.gradle, production artifacts|./scripts/audit.sh|docs/verification/audit.log|Unsigned by design, local ID and version|
|AC-37|16KB ELF semua libs, ZIP alignment, bundle check dan 16KB runtime|NOT RUN|scripts/audit.sh, tools/package.py|./scripts/audit.sh|docs/verification/audit.log|Static only. Need 16 KB runtime|
|AC-38|Signed production verification dan approved fingerprint|BLOCKED|scripts/distribution.sh|./scripts/distribution.sh|docs/verification/../../RELEASE.md|No approved upload key or owner fingerprint|
|AC-39|Bundletool validate, split generation dan installation|NOT RUN|scripts/audit.sh|./scripts/audit.sh|docs/verification/audit.log|Validate and generate lab split only. Physical install pending|
|AC-40|Privacy ID/EN, support, rights, Data Safety dan store metadata|BLOCKED|store/privacy.html, store/listing.md|review RELEASE.md|docs/verification/../../RELEASE.md|Owner contact, rights and declarations pending|
|AC-41|Adaptive icon, PNG, feature graphic dan real screenshots|BLOCKED|tools/artwork.sh, res/drawable/mark.xml|review RELEASE.md|docs/verification/../../RELEASE.md|Art generated. Need authorized photographs for real screenshots|
|AC-42|Current Play requirements, account testing dan rollout runbook|NOT RUN|RELEASE.md|review RELEASE.md|docs/verification/../../RELEASE.md|Policy checked. Account eligibility and execution require owner|
|AC-43|Source ZIP clean, lockfile, wrapper, scripts, CI, licenses, SBOM|NOT RUN|Source ZIP, CI, inventories|./scripts/verify.sh|docs/verification/clean.log|CI workflow supplied, not remotely run. Final notices review required|
|AC-44|Evidence matrix, release notes, mapping, symbols dan hashes|NOT RUN|docs/verification, symbols, CHANGELOG.md|./scripts/audit.sh|docs/verification/audit.log|Keep symbols and mappings private|
|AC-45|Semua link/path dibuka dan checksum diverifikasi|PASS|SHA256SUMS|sha256sum -c SHA256SUMS|docs/verification/../../../SHA256SUMS|Archive and published paths checked locally|

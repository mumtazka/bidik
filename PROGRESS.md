# Bidik 1.0.0
- [x] Audit 6 files
- [ ] Rust, CameraX, tests, packages
- Device absent. Next: build locally.
- [x] CLI release passes six external cases. Synthetic tracker rotation/scale/translation pass.
- [ ] Android toolchain downloads in progress. Next integrate luma and capture.
- [x] CameraX and Kotlin pipeline compiled after correcting symbol shadowing. JVM stability tests executed.
- [x] Synthetic pairwise training, holdout, Rust inference parity smoke passed. Pinned external checkpoint hash matched, distribution approval missing.
- [ ] Arch rustc E0514. Rebuilding std from verified upstream source. Next assemble and inspect.
- [x] Verified ARM64 and x86_64 Rust linkage using std from source. Repaired linker dispatch. Added correlation check, synthetic occlusion case, inverse mapping tolerance fix.
- [x] Debug APK and instrumentation package compiled. Lint retry completed without errors, three JVM tests passed.
- [ ] Rebuild all variants after ABI filter, UI changes and new JNI signature. Check emulator and release packaging.
- [x] ARM64 debug, minified QA, production APK/AAB and research built. Lint 0 errors. Fixed stale ABI output. Bundle validated and split generation finished.
- [ ] Verify clean checkout and emulator API 26. Physical camera, legal ML clearance and production signing blocked.
- [x] Android API 26 x86_64 lab with synthetic camera, debug and QA launched in airplane mode. Two instrumentation tests passed including 20 lifecycle cycles. Corrected preview ratio and thumbnail sampling. 100 debug JPEGs decoded. QA reached Ready, review and cancel/auto paths after host load fell.
- [x] Rebuilt the Rust library with path remapping after private-path inspection. Earlier Gradle clients disconnected during R8. Final retry completed with two active processors, all four builds, lint, tests, AAB validation and ARM64 splits. See docs/verification/android.log, audit.log, manifest.log and clean.log.
- [ ] Remaining gates and ownership decisions in ACCEPTANCE.csv. Physical testing, photo quality, runtime 16 KB, production model and identity/signing outstanding. Do not publish.

# Bidik 1.1.0
- [x] Basis 3703bf6, pembanding CLI dan profiler sebelum perubahan.
- [x] 64 gambar CC0, 44 latih, 8 validasi, 12 evaluasi. Rank8 telah dijalankan pada foto. Skor numerik dan cakupan region diuji oleh tools/rank/validate.py.
- [x] Pencarian piramida, konfirmasi acuan, pooling JNI, timeout pemulihan, gyro dan kontrol AI.
- [x] Uji ulang setelah timestamp negatif. Uji JNI golden dan emulator 26 lulus. QA menyimpan JPEG chart. Dua kegagalan vendor kamera virtual pada foto 819 dicatat.
- [x] Tambahan 12 foto evaluasi, ONNX Runtime tiga presisi dan stress 100 JPEG.
- [x] ARM64, audit bundel dan APK, lihat docs/v11.
- [ ] Perangkat fisik, runtime 16 KB, studi preferensi manusia, hak dan proses distribusi. Lihat ACCEPTANCE.csv.
- [x] Gradle 9.9.4 offline 187 tugas, audit paket dan split. Dua peringatan deprecation dan hambatan strip ulang dicatat.

# 1.2.0 · feature/bidik-vision-v2
- [x] Audit awal di docs/v12/AUDIT.md. Basis v1.1.0 dipertahankan.
- [ ] Vision V2, evaluasi independen, kamera dan pengujian.
- [x] Adaptasi corner dengan satu lintasan memulihkan kasus 824 gelap. Uji Rust tracking lokal lulus.
- [x] Pengujian JVM dan lint pertama lulus. Harness Infinix tersedia, tidak ada perangkat fisik di ADB.
- [x] Hasil 24 foto belum mengungguli Rank8. V2 dipisahkan dari produksi. Belum ada preferensi manusia.
- [ ] Sedang menguji ABI, antarmuka dan paket.
- [x] Emulator API 26 mode pesawat, instrumentasi 5/5 termasuk Vision, warna dan lanskap. Input 819 mematikan provider di setParameters, Retry memulihkan pratinjau. Ulang pada 960×1280 juga gagal.
- [x] Clean host dari git archive a12cca1 lulus. Klien Gradle terputus saat R8. Build dilanjutkan pada checkout bersih yang sama.
- [x] ARM64 dan audit paket selesai. Chart 100/100 JPEG, 13 JVM, 15 Rust, lima instrumentasi. Bukti di docs/v12/tests.
- [x] Enam sel kode notebook CPU lulus, bobot identik. Eksperimen 509 foto tambahan terpisah. Paket dan checksum lokal. Tidak ada publikasi.
- [ ] Lihat BLOCKERS.md untuk syarat yang belum terverifikasi.

# Bidik 2.0.0 · kamera

Basis fb133fb di feat/bidik2-baseline. Branch feature/bidik-2-camera. Bukti relatif terhadap artefak-lokal/v2. Tidak dipublikasikan. Laporan 1.x bersifat historis.

- Baca dua reel dan blueprint. Lihat docs/reference.md. Bidik 1.2 di ui/base2.png. Alur baru langsung dari viewfinder ke satu target lalu editor.
- CameraChrome, Touch, MainActivity, ShotPlan, Pipeline, Overlay, Editor, Cloud, service dan Rust. Penyunting menyimpan salinan. Pemilihan lokal memakai heuristik konten. QA memuat detektor wajah tambahan. Angka pilot tanpa detektor bukan pengukuran AI online.
- Perintah host menggunakan cargo test --workspace --locked, python3 -m unittest discover tools/lab, python3 -m unittest discover tools dan (cd service && cargo test --locked). Bukti host.log, tools.log, server.log. Pilot 24 foto CC0 di pilot/README.md. 17 asli, 7 potongan. Tiga kasus kehilangan konteks/detail. Penilaian buta manusia belum ada.
- Server pilot dan prosedur resmi di service/README.md. Belum ada izin biaya, API key, server TLS dan token sesi. Jangan tanam kunci di APK. P2 dan paritas fitur lama ditunda sampai kamera tervalidasi.

## Reproduksi

JDK 21, Android SDK 36, Build Tools 36.0.0, NDK 28.2.13676358, Rust dengan target aarch64-linux-android. Build di sini memakai linker lokal NDK r28c dan build-std. Jalankan dari akar proyek.

```sh
./gradlew testDebugUnitTest lintDebug assembleQa assembleRelease assembleDebug assembleResearch assembleDebugAndroidTest bundleRelease
BUNDLETOOL=/path/bundletool.jar scripts/audit.sh
```

Infinix X6833B Android 14 ARM64 — pasang APK QA dan beri izin kamera. Uji dalam mode pesawat dengan pemandangan bertekstur. Tahan lalu seret kotak atau sudut kanan bawah. Lepas, arahkan kamera, tunggu zoom dan ambil foto. Bandingkan batas target dengan JPEG, coba tutup lensa dan pindah aplikasi. Tekan bintang untuk saran lokal. Pilih tampilan dan Simpan untuk salinan. Untuk profil dengan ADB yang sudah diizinkan jalankan `python3 tools/device.py --variant qa --serial SERIAL --authorized --seconds 60 --out hasil`. Tambahkan --chart --capture hanya untuk chart yang boleh direkam. PreviewView mengukur pembaruan tekstur bila data SurfaceFlinger tidak ada.

## Temuan dan verifikasi

Emulator khusus API 26 x86_64, kamera imagefile dengan chart, 720×1280 @2×. ADB hanya ke emulator-5586. Pengujian APK via adb install -r, grant CAMERA, am instrument -w dev.bidik.camera.debug.test/androidx.test.runner.AndroidJUnitRunner dan input ADB. Versi debug dan QA lab memakai JNI x86_64 yang sama hasil kompilasi scripts/native.sh. APK untuk ponsel menggunakan ARM64.

- Putaran pertama, ui/idle.png dan ui/draw0.png. Bidang gambar terlalu kecil dan ruang kosong di bawahnya berlebih. Kini tinggi menyesuaikan ketersediaan baris zoom, lebar dari 75% menjadi 82% pada layar ringkas 1×. Kontrol gambar sebelumnya buntu di 1×. Kini target dapat digeser dan dilacak, tanpa indikator hijau palsu. Lihat ui/pass2.png, ui/edit2.png dan ui/guide2.png.
- Putaran kedua, ui/editor0.png dan ui/look0.png. Tab berat ke kiri, penanda centang menggeser teks dan label kecil rapat dengan thumbnail. Tab kini tersebar merata, pilihan memakai border dan warna, ukuran teks dinaikkan. Uji 390×844, 412×915 dengan font 130% dan lanskap di ui/large.png, ui/tall.png, ui/landscape.png.
- Masalah lain yang diperbaiki meliputi penundaan anchor manual, persetujuan alignment saat roll di atas 2°, scope Compose editor dan API internal CameraX yang ditolak lint. Timer, RAW, pose, kontrol tingkat lanjut, perpindahan sensor fisik dan transisi shared bounds penuh belum tervalidasi atau belum tersedia.
- Alur sesi memakai generation ID. Menggambar, menekan ×, mengubah rasio, menjeda aplikasi dan memotret membatalkan permintaan sebelumnya. Timeout atau respons tidak valid kembali ke lokal. Target hilang menghentikan ramp. Rana mengambil kondisi aktual. CameraX memegang zoom dan viewport, tanpa pemotongan kedua di editor.
- Replay empat arah dengan gerak terkendali pada street.y dan food.y lewat cargo test -p frame-tracking --test pan -- --nocapture. 32 langkah per foto. Drift akhir 0,020 dan 0,056 piksel pada lebar 320. Ini bukan evaluasi gerak kamera fisik. Pola berulang dan benda bergerak terpisah masih berisiko.
- Interval debug 13,874 detik saat kompilasi bersamaan, 133 observasi tracking, p95 komputasi 6,77 ms, 9,51 Hz, pembaruan tekstur 9,61 Hz. Kamera emulator memiliki epoch negatif dan satuan stempel yang tidak andal. Profil menggunakan waktu kirim log monotonik, bukan hardware presentation. Lihat debug-metrics.log. Jangan gunakan angka ini sebagai acuan Infinix.

## Penerimaan P0

PASS dibatasi pada lingkup yang tercantum. Bukti di delivery/evidence. Uji host scripts/verify.sh host, integrasi service, Gradle dari arsip Git terpisah dan audit bundletool 1.18.2. 23 tes JVM lulus. Lint debug bersih pada build offline. Verifikasi foto beruntun memakai python3 tools/stress.py --synthetic-only pada debug emulator sebelum perubahan pemeriksaan roll dan telemetri. Tidak ada klaim 100 foto pada ponsel.

| ID | Status | Bukti dan lingkup |
|---|---|---|
| C01 | PASS | Kamera virtual aktif, ui/final.png, ui/review.png, install.log |
| C02 | PASS | ui/edit2.png, resize2.png, guide.png, cancel.png dan ShotPlanTest. Batal via ×, injeksi ACTION_CANCEL sistem belum diuji |
| C03 | BLOCKED | airplane.log, ui/guide.png dan review.png. Kamera virtual hanya 1× sehingga zoom belum teruji |
| C04 | PASS | Replay empat arah pan.log dan tes petunjuk JVM. Gerakan tangan fisik belum diuji |
| C05 | BLOCKED | Dwell, roll dan oklusi di jvm dan regression-final.log. Belum ada bukti hijau setelah zoom perangkat |
| C06 | BLOCKED | telemetry.log menunjukkan max=1.0. Ramp diuji matematis, bukan perubahan lensa |
| C07 | BLOCKED | Round trip JVM dan Rust lulus. p95 chart sensor fisik belum tersedia |
| C08 | PASS | JPEG kamera virtual 1280×960 EXIF 6, ukuran tegak 960×1280, ui/idle.png, jpeg/, jpeg.log. Hanya 1× |
| C09 | BLOCKED | Tidak ada panggilan API berbayar. service/README.md dan server.log |
| C10 | PASS | Unit CloudTest untuk perubahan adegan, pembatalan, hasil terlambat dan ID salah. Integrasi live belum diuji |
| C11 | PASS | server.log menguji replay HTTP, timeout, pembatasan dan respons salah. Saran lokal dan rana di mode pesawat. Belum diuji end-to-end pada HTTPS |
| C12 | BLOCKED | pilot/pilot-1.jpg hingga pilot-4.jpg, pilot.csv dan blind/index.html tersedia. Hasil daring dan pilihan manusia belum ada |
| C13 | PASS | Dua perbaikan UI, camera.jpg, ui/ dan demo.mp4. State zoom dan Ready perangkat belum tersedia |
| C14 | PASS | CameraTest 20 siklus CREATED → RESUMED dan recreate. Memeriksa lifecycle, bukan frame pertama di tiap siklus |
| C15 | PASS | stress.log, 100 file berbeda didekode, 100 kali kembali streaming. PSS awal 54.586 KB, akhir 82.906 KB. Perlu profil lebih lama untuk membedakan cache dan kebocoran |
| C16 | BLOCKED | debug-metrics.log. Target 20 Hz tidak tercapai di emulator berbeban. Perangkat fisik belum tersedia |
| C17 | PASS | EditorExportTest dan jpeg.log, ekspor tanpa bingkai mempertahankan ukuran tegak, berkas asli utuh. Aplikasi penerima share belum diuji |
| C18 | BLOCKED | Manifest dan aset diperiksa di final-audit.log, manual luring. Belum ada verifikasi jaringan saat persetujuan daring aktif |
| C19 | BLOCKED | Build, audit dan checksum selesai. Pemasangan QA hanya x86_64, APK ARM64 belum dipasang di Infinix |

## Hasil akhir lab

Build aplikasi 5c8f455. Perubahan setelahnya hanya tes host, dokumentasi dan pembacaan waktu log. Build ulang dari arsip bersih setelah koreksi lint dan roll. Rust 19 tes, service 5, JVM 23, Android 8, Python lab 5 dan alat perangkat 3 lulus. Pada QA x86_64 dengan chart diam setelah kompilasi, dua interval pendek 3,08 dan 2,27 detik mencapai 22,74 dan 21,11 Hz dengan p95 1,09 dan 1,00 ms. Lihat qa-metrics.log. FPS preview QA tidak tersedia karena timestamp tekstur emulator negatif. Ini tidak membuktikan tracking gerak cepat atau kinerja perangkat sasaran.

Paket pemasangan hanya Bidik-2.0.0-QA-arm64.apk. Berkas internal berisi sumber, patch, simbol, mapping, checksum dan produksi tanpa tanda tangan. Jangan distribusikan sebagai rilis. Lanjutkan dengan pemeriksaan optik Infinix dan satu pilot daring berizin.

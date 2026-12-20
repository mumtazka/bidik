# Bidik 1.1.0 · Audit dan regresi

Basis Git 3703bf6. Laporan dan bukti 1.0 di docs/verification tetap sebagai riwayat. Hasil di bawah berlaku untuk 1.1.0. VersionCode 2, min 26, target 36. Penandatanganan untuk produksi dan publikasi tidak dilakukan.

## Audit kode

| Bagian | Temuan dan perubahan |
|---|---|
| MainActivity, Overlay | Batas usia 200 ms sebelumnya membatalkan sesi. Snapshot terbaru kini menggantikan snapshot UI yang mengantre. Watchdog menyembunyikan overlay dan membatalkan auto sebelum mencoba pemulihan. Panah, sudut, centang, umpan balik sentuh dan mode gelap. Navigasi dengan ukuran font sangat besar serta TalkBack masih perlu uji. |
| Pipeline, Auto | CameraX KEEP_ONLY_LATEST, satu executor, input luma 320×240 atau 240×320. Interval minimum 30 ms, 60 ms ketika rerata komputasi tinggi, 100 ms saat hemat daya atau thermal sedang. Gyro menahan Ready saat rotasi dan tidak mengestimasi posisi secara mandiri. Tanpa gyro dipakai visual. Acuan awal dipertahankan, frame sukses terakhir menjadi referensi bergerak. Setiap 20 langkah stabil dicoba koreksi terhadap acuan. Kegagalan menghapus quad. Kunci berakhir pada rentetan gagal, sesi berubah atau input lama. Dwell 400 ms, debounce arah dan smoothing adaptif. Auto hanya QA/debug dan kembali mati setelah pause. |
| Photos | ImageCapture, validasi dimensi dan penyimpanan privat pada API 26–28, MediaStore pada 29+. Gambar hasil tangkapan tidak berasal dari luma. Pesan galat mencakup kamera dan ruang kosong. Skenario proses mati di tengah penulisan belum dibuktikan. |
| frame-core, geometry, frame-cli | 1.0 memakai integral energi gradien dan enam fitur. 1.1 menambah granularitas 4×4, sebaran detail dan ruang kosong, penalti tepian, margin atas/bawah/samping, retensi konteks dan guard siluet. Perhitungan ini tidak memahami makna latar atau pose orang. CLI lama tetap tersedia. |
| frame-infer | Linear lama hanya untuk kompatibilitas dan smoke. Rank8 mandiri dijalankan hanya saat pemindaian. Lihat docs/RANK8.md untuk sumber, split, bias serta cara reproduksi. |
| frame-tracking | Harris-like response berbasis determinan dibagi trace, maksimum 120 titik. Ambang kontras adaptif. Pencarian SAD 5×5 lokal ±6, dilanjutkan pencocokan dua tingkat pada setengah ukuran ±13 lalu perbaikan ±2 jika fit gagal. Forward/backward maksimum kuadrat jarak 2 px². Konsensus pasangan dan least squares similarity, validasi korelasi pada acuan di atas 0,68. Uji statis mempercepat input identik yang memiliki cukup titik. Tidak ada homografi atau prediksi IMU saat bukti visual hilang. |
| frame-jni | Tiga buffer milik thread dipakai kembali untuk luma, salinan untuk array keluaran masih terjadi. Metadata stride, ukuran dan batas diperiksa. Model tidak menjalankan graph eksternal pada Android. Satu thread CPU tanpa pool inferensi tambahan. SIMD intrinsik NEON belum diuji terpisah. |

## Hasil terukur

- **PASS host**. Format, clippy dengan warning sebagai error, 11 uji Rust, 6 kasus checker eksternal tanpa perubahan pada jalur lama, smoke linear, 100 pemanggilan CLI, 2 uji parser lab. Bukti host.log. Validasi Rank8 memeriksa 6.699 kandidat dengan galat maksimum 0,00000477 dibanding NumPy. Lihat onnx.txt dan scores.csv.
- **PASS Android build**. 6 uji JVM. Kesembilan warning lint 1.0 diperbaiki dengan pin wrapper 9.9.4, Activity 1.13.1, runner/rules/core 1.7.0, aturan fullBackupContent, dua pemanggilan toUri dan edit KTX. Lint debug melaporkan No issues found tanpa suppression. Lihat lint.txt, XML dan arm-build.log. Skrip native menjalankan strip sebelum packaging. AGP tetap mencetak peringatan strip karena NDK lokal parsial. Lihat docs/DECISIONS.md untuk toolchain.
- **PASS statis**. Empat APK dan satu AAB dengan hash Rank8 cocok, ABI ARM64, simbol JNI tersedia, alignment ELF dan ZIP 16 KB dan validasi bundletool. APK QA, debug dan Research memakai kunci uji. APK dan AAB produksi unsigned. Pembuatan split uji Android 14 tidak menginstal ke ponsel. Lihat audit.log.
- **PASS instrumentasi**. Emulator API 26 x86_64, halaman 4 KB, kamera virtual tanpa webcam, 4 tes termasuk 20 siklus lifecycle, JNI luma dan translasi, oklusi, recovery serta paritas foto 800. Pada 100 panggilan JNI scan, P50 0,969 ms, P95 2,120 ms dan P99 2,810 ms. Lihat instrumentation.log. Tidak mencakup stabilisasi atau UI.
- **PASS alur chart**. QA minified mode pesawat, pilihan, Ready, JPEG 1280×960 dan review. Satu scan bawaan ke UI 78 ms dan satu scan Rank8 125 ms. Satu rentang tracking QA tanpa jeda berisi 83 panggilan pada 21,22 Hz, P95 2,384 ms. Lihat qa2.log untuk dua siklus. Telemetri tidak tersedia di aplikasi produksi.
- **FAIL sebagian pada foto virtual 819**. Preview, tiga mode pemilihan dan arah berhasil. Research mencatat satu scan 84 ms, 184 pemanggilan tracking P95 4,369 ms, 13,69 Hz di bawah target 15 Hz, tanpa penolakan pada segmen itu. Satu sampel TOTAL PSS 33.361 KB. Dua upaya JPEG gagal karena proses camera.provider dan cameraserver API 26 abort. Lihat error.log. Kegagalan tersebut belum terbukti pada perangkat fisik. Pengujian chart terpisah berhasil.
- **Perbaikan regresi**. Kamera emulator memberi timestamp negatif menaik, termasuk selang yang tidak masuk akal jika dibaca sebagai nanodetik. Pengecekan tanda semula menyebabkan Lost. CameraOrder kini menolak frame duplikat dan mundur, umur memakai elapsedRealtime. Uji signedEpoch lulus. Angka interval kamera mentah emulator tidak dipakai untuk menyimpulkan FPS preview.
- **Batas**. P95 pada host dan emulator tidak memenuhi syarat bukti ARM64 fisik. Tidak ada pengukuran akurasi overlay JPEG fisik, latensi kamera kelas menengah, frame drop nyata, sesi termal atau baterai. Tidak ada hasil preferensi manusia. Skenario matriks OS lain, perangkat 16 KB dan store memerlukan verifikasi lanjutan.

## Pembanding tracking

Data di motion/ menggunakan transformasi sintetis pada luma lima foto asli, 30 pengulangan per kondisi. Perubahan besar (21, −12) gagal pada semua lima foto sebelumnya, lalu berhasil pada kelimanya. P95 10,43 ms pada 809 dengan satu proses CPU aktif di inti yang sama. Potret 824 dengan luma dibagi empat masih ditolak. Di 805 drift rotasi 3,15 piksel setelah lima pasang siklus. Lihat benchmark/REPORT.md di paket hasil untuk definisi metrik dan perbandingan visual.

## Ketahanan pemotretan

Uji pertama terputus setelah 22 foto saat emulator berhenti (interrupted.log). Uji baru dari nol pada debug berhasil menghasilkan 100 file tambahan dengan nama unik dan JPEG yang dapat didekode, dimensi 1280×960, orientasi EXIF 6, tanpa metadata GPS (stress.log). Adegan chart statis menghasilkan konten serupa. Lima sampel TOTAL PSS mulai 31.782 KB, tertinggi 44.958 KB dan akhir 43.636 KB. Pengukuran ini belum cukup untuk menyimpulkan tidak ada kebocoran memori. Pada QA, hitung mundur pertama dibatalkan dan siklus berikutnya menghasilkan satu JPEG (countdown.log). Produksi tidak menawarkan rana otomatis.

## Reproduksi

Python 3.13.15 dan dependensi tools/rank/requirements.txt dijalankan ulang di CPU. Epoch 280 dipilih dari validasi, rata-rata IoU 0,83129. File parameter hasil training identik SHA-256 dengan aset aplikasi. Kedua CSV hasil evaluasi identik byte demi byte dengan putaran sebelumnya. Lihat repro.log. Notebook diuji sintaksnya, belum dijalankan di Google Colab. Handler formulir uji buta diperiksa dengan DOM simulasi di Node. Tidak ada jawaban penilai tersimpan.

Bukti emulator memakai build x86_64 dengan Gradle lokal 9.3.1. APK yang dibagikan merupakan build ARM64 terpisah. Tangkapan layar di folder screens pada paket hasil mencakup pengembangan dan QA akhir, bukan foto dari X6833B.

## Build yang diserahkan

Wrapper Gradle 9.9.4 dengan SHA-256 terverifikasi menjalankan ulang 187 tugas dalam mode offline, termasuk testDebugUnitTest, lintDebug, assembleDebug, assembleQa, assembleResearch, assembleRelease dan bundleRelease. Audit ulang scripts/audit.sh lulus. Perkiraan hasil unduhan split bundletool 756.396–758.071 byte untuk spesifikasi Android 14 ARM64 xxhdpi, bukan ukuran berkas AAB. SHA-256 hasil akhir tersedia di audit.log.

Gradle masih memperingatkan dua penggunaan API lama, Configuration.setVisible dan notasi dependensi Project. Laporan build memuat plugin com.android.internal.application. Tidak ada suppression lint. AGP melaporkan kegagalan strip ulang library. Build native Rust sudah menjalankan llvm-strip dalam scripts/native.sh. Simbol terpisah dan mapping disertakan. Toolchain Android lengkap dan migrasi Gradle mayor perlu diuji sebelum rilis.

Uji host dari ekstraksi ZIP sumber 66de44a dicatat di clean-host.log. Commit penutup hanya memperbarui dokumentasi dan bukti. Build Android berjalan di proyek utama. Ekspor ONNX merupakan aset pembanding di folder onnx, aplikasi memakai rank8.json dan Rust.

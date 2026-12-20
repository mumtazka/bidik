# Uji lab lokal

20 Desember 2026. Android Emulator 37.3.10 dengan KVM, AOSP API 26 x86_64 r01, 720×1280, 320 dpi, halaman 4 KB. Kamera depan mati. Kamera belakang perangkat lunak berupa checkerboard bergerak, kemudian file chart buatan tools/chart.sh. Tidak ada webcam, HP atau gambar pribadi. PNG di folder ini adalah bukti lab sintetis. Jangan memakainya di Play Store.

| Status | Pemeriksaan | Bukti |
|---|---|---|
| PASS | Mode pesawat lewat UI sistem, Wi-Fi mati. Instalasi awal debug, launch dan dua tes instrumentasi | offline.png, instrumentation.log |
| PASS | Penolakan izin, penolakan permanen, perpindahan ke Pengaturan, aktifkan kamera dan kembali ke preview QA | ask.png, denied.png, permanent.png, settingsApp.png, granted.png, final_view.png |
| PASS | JNI luma slice dan buffer pendek, scan dan motion sintetis. 20 siklus CREATED/RESUMED dan satu recreate | CameraTest.kt, retest.log |
| PASS | QA minified dipasang dan diluncurkan dengan APK x86_64, pilihan dan kotak manual tampil | qa2.log, final_proposals.png, manual.png, subject.png, lockagain.png |
| PASS | Pengambilan berulang debug dengan kamera chart | stress.log, saved2.png, review2.png |
| BLOCKED | Perangkat ARM64, kamera fisik, HAL Infinix, MediaStore API 29+, runtime 16 KB dan kunci pemilik | Tidak terhubung atau tidak diotorisasi |

Stress debug menggunakan 100 perintah terpisah. Diperoleh 100 nama unik, seluruh JPEG berhasil didekode memakai Pillow, 1280×960, EXIF orientasi 6, tanpa tag GPS. Semua memotret chart tetap sehingga kesamaan konten diharapkan. Lima sampel PSS hanya menggambarkan kondisi sesaat. Tidak dilakukan analisis heap atau uji baterai terkontrol.

Uji awal menemukan area bidik terpotong karena tinggi toolbar dan pembacaan thumbnail gagal akibat nilai awal inSampleSize. Setelah dikoreksi bounds viewfinder adalah [100,144] hingga [619,836], yaitu 519×692 atau tepat 3:4. Thumbnail dan review tampil. Pengujian tekanan CPU selama build juga menghasilkan Target lost pada chart statis. Keputusan ini menghentikan Siap dan meminta scan ulang. Ukur kembali frekuensi kejadian pada perangkat target. Screenshot scan.png dan scanning.png berasal dari uji awal sebelum koreksi layout.

Tidak ada klaim kesetaraan hasil pada ARM64. APK ARM64 yang diserahkan memakai pemetaan ulang path build native tambahan setelah pengujian x86_64. Aset kamera dan dukungan perangkat dapat berbeda.

## Uji ulang QA tanpa persaingan dua build

PASS pada emulator x86_64 dengan halaman 4 KB dan mode pesawat aktif. Urutan bukti final_view.png → final_scan.png → final_ready.png → final_captured.png → final_review.png. Satu rekomendasi mempertahankan frame pada chart statis. Gunakan auto.png, final_auto.png, cancelAuto.png dan final_saved.png untuk opt-in, hitung mundur, pembatalan dan siklus berikutnya yang menyimpan foto. Tidak ada pengujian rana otomatis pada ponsel. Auto tetap tidak tersedia di produksi. Landscape direkam dalam landscape.png.

Nama berkas bukti menyatakan urutan pengujian, bukan status rilis. Baris tunggal 1 di flow.log menunjukkan nilai global airplane_mode_on. Instrumentasi dijalankan ulang pada Kotlin yang diperbaiki. Log instalasi awal ada di instrumentation.log. Konfigurasi AVD, halaman dan mode kamera berbeda dari HP tujuan. Error simulator saat penyiapan format kamera virtual muncul di log host. Pengambilan bingkai dan JPEG tetap berhasil pada konfigurasi tersebut.

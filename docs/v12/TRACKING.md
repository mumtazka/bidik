# Pelacakan 1.2

Gunakan tools/profile.sh untuk membuat lima input Y 320×240 dan menjalankan contoh release. Versi acuan memakai lib.rs dari 68e4e8a dengan driver yang sama. Pengukuran CSV di sini memakai rustc -O (edition 2021) langsung untuk kedua pustaka dan driver. Ulangi pembanding dengan OpenCV Python headless 5.1.0.95 dan satu thread.

```sh
tools/profile.sh target/profile
python3 tools/compare_flow.py > target/profile/lk.csv
python3 tools/report_flow.py docs/v12
```

Lima gambar CC0, masing-masing delapan pasang positif (diam, translasi, rotasi, zoom, cepat, gelap ¼, gabungan dan blur 5 piksel) dan tiga negatif (oklusi tengah, datar, gambar terbalik). Setiap pasang diulang 30 kali untuk latensi, bukan 30 observasi independen. Kolom losses_30 pada kontrol negatif berarti penolakan yang diharapkan. Drift mengomposisikan estimasi maju dan balik yang sama lima kali. Ini tidak mewakili video sepuluh frame berbeda. Recovery mengukur waktu estimasi ulang dari referensi asli ke gambar bergeser 9 px setelah penolakan oklusi, tanpa jeda kamera atau waktu tunggu UI.

| Estimator | Terlacak | Median / p95 galat sudut terburuk (px) | Positif palsu | p95 terlama per kasus (ms) |
|---|---:|---:|---:|---:|
| 1.1 SAD |39/40|0,049 / 0,790|0/15|5,58|
| 1.2 SAD |40/40|0,024 / 0,483|0/15|7,82|
| LK + RANSAC similarity |39/40|0,032 / 0,218|0/15|19,16|
| LK + RANSAC affine |39/40|0,052 / 0,433|0/15|18,59|

Hasil mentah ada di motion.txt dan CSV. Galat hanya untuk estimasi tersedia. LK menggunakan goodFeaturesToTrack, jendela 15, dua tingkat tambahan, konsistensi maju balik dan pemeriksaan korelasi. Warp dan pembulatan OpenCV sedikit berbeda dari Rust. Nilai recovery kosong di LK berarti tidak diukur. Host berbagi CPU dengan proses lain. Pembanding LK mencakup overhead Python dan tidak membuktikan batas kecepatan C++.

Rust mempertahankan skala seragam dan rotasi, uji konsensus dua titik, penyaringan outlier, SAD 5×5, satu tahap resolusi separuh untuk gerakan cepat dan verifikasi korelasi target. Respons setiap sel dihitung sekali dan dipakai untuk ambang 900/90/25/6. Ambang terbawah memperbaiki kasus 824 dengan syarat minimal 15 titik. Recovery sesudah oklusi 5/5 dengan median 2,86 ms. Drift terburuk 4,34 px masih ada. Percobaan menipiskan titik tahap kasar pada 809 menaikkan drift gabungan dari 0,64 ke 1,14 px dan tidak dipakai.

Pada 809 dengan satu proses yes berbagi inti CPU, kecepatan gerak gabungan membaik dari 17,94 menjadi 15,37 ms p95. Gerakan cepat memburuk dari 13,53 menjadi 15,25 ms. Semua delapan pasangan tetap terlacak. Target 12 ms belum tercapai saat berbeban. Faktor lain termasuk penjadwal OS dan suhu tidak dikendalikan. Batas CPU, blur lebih panjang, paralaks, rotasi besar, sensor, CLAHE dan noise foton nyata masih memerlukan pengujian. Normalisasi korelasi membantu memvalidasi hasil tetapi tidak membuat pencocokan SAD kebal terhadap perubahan eksposur. Gyro membantu di Android hanya jika waktu cocok. Tidak ada data sensor fisik atau benchmark deskriptor untuk membuktikan manfaat relokalisasi jarak jauh.

Tambahan loaded-lk.csv mengulang LK untuk 809 dengan beban satu inti. Keduanya gagal mengikuti kasus cepat, p95 maksimum 70,81 ms untuk similarity dan 106,04 ms untuk affine. Build dan stress kamera turut aktif selama run ini sehingga waktunya tidak dapat dibandingkan langsung dengan pengukuran awal.

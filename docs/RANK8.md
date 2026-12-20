# Rank8 · 1.1.0

## Pilihan teknis

| Pendekatan | Temuan dan keputusan |
|---|---|
| [LiveCompose AdaCrop](https://huggingface.co/LiveCompose/Adacrop-MNV3-Distilled) | Hash tersimpan di models/manifest.json. Kartu bobot menyebut MIT. [Data outpainted](https://huggingface.co/datasets/LiveCompose/LiveCompose-outpainted) memiliki batas penggunaan. Asal izin turunan belum lengkap. Tidak ada checkpoint pihak ketiga yang disalin atau dieksekusi. |
| [GAIC](https://github.com/bo-zhang-cs/GAIC-Pytorch) | Gunakan ide anchor grid dan pemeringkatan banyak wilayah. Kode, data, bobot dan skor dari repositori tersebut tidak diimpor. |
| [Subject-aware composition](https://cg.cs.tsinghua.edu.cn/SACD/) | Pengguna menandai region. Kandidat harus mencakup seluruh region. Margin atas, bawah dan sisi dihitung relatif terhadap crop. Tidak ada pengenalan tubuh, pose, wajah atau makna adegan. |
| [MobileNetV3 Small](https://docs.pytorch.org/vision/stable/models/generated/torchvision.models.mobilenet_v3_small.html) dan [SmartCrop MobileNetV2](https://huggingface.co/frappe0w/smartcrop-mobilenetv2-crop) | Encoder klasifikasi memerlukan kepala pemeringkat dan data estetika. Bukti lisensi semua sumber pelatihan dan manfaat di ARM64 belum memadai untuk memasukkan checkpoint eksternal. |
| Rank8 | Implementasi mandiri. Fitur integral dipakai bersama oleh seluruh kandidat dalam satu adegan. 128 parameter FP32. Rust native menjalankan dua lapisan saat scan. ONNX untuk interoperabilitas dan pembandingan host. [tract](https://github.com/sonos/tract) dan XNNPACK belum diukur. Tidak ada klaim bahwa Rust lebih cepat di ponsel. |

## Data dan label

models/photos.json mencatat ID lokal, tautan foto, judul, kreator bila tersedia, lisensi, sumber unduhan, hash gambar setelah normalisasi dan split. Foto berasal dari Openverse (Flickr, Wikimedia Commons, Rawpixel) dan PxHere. Metadata sumber menyatakan [CC0](https://creativecommons.org/publicdomain/zero/1.0/). Foto diperkecil hingga sisi terpanjang 720 piksel, RGB JPEG kualitas 94. Hak kepribadian, merek dan dukungan orang dalam gambar tidak disimpulkan. Jangan memakai contoh sebagai promosi. Gambar berada dalam snapshot evaluasi, tidak dikemas di APK aplikasi. Dua fixture Y khusus APK instrumentasi berasal dari ID 800 dan 809.

Target disusun oleh agen dari pratinjau foto, sebelum melihat keluaran lima metode. Untuk satu adegan, dua crop dengan selisih IoU terhadap target lebih dari 0,09 menghasilkan satu preferensi lemah. 64 pasang per foto latih per epoch, pasangan tetap. 44 foto latih, 8 validasi untuk memilih epoch, 12 uji di luar proses belajar. ID foto, URL sumber dan hash tidak bertumpang tindih. Tidak ada jaminan fotografer berbeda antarsplit, sebagian gambar merupakan karya dari koleksi yang sama. Kumpulan kecil dan belum mewakili distribusi kamera ponsel. Label kotak subjek dibuat oleh agen untuk mengukur cakupan. Tidak ada penilaian manusia. Kasus produk dipakai saat menyempurnakan aturan isolasi, sehingga evaluasi akhir bersifat pengembangan. Lihat initial.csv untuk hasil sebelum perbaikan.

## Reproduksi

Jalankan dari akar proyek. Gunakan versi Python dan paket di tools/rank/requirements.txt. CPU cukup. Kunci environment Rust dan Android ada di README. Export menghasilkan salinan ONNX di target, terpisah dari aset Android.

```sh
cargo build --locked --release -p frame-cli
python3 tools/rank/prepare.py
OPENBLAS_NUM_THREADS=1 python3 tools/rank/train.py
python3 tools/rank/validate.py
python3 tools/rank/evaluate.py target/report
python3 tools/rank/export.py target/onnx
tools/profile.sh target/profile
```

train.py menghasilkan target/ranker.json tanpa mengubah aplikasi. Cocokkan dengan app/src/main/assets/rank8.json menggunakan cmp atau toleransi floating point lintas BLAS. Perubahan aset harus disertai peninjauan hak, validasi ulang dan pembaruan hash. evaluate, validate dan export menggunakan bobot yang dipin di aplikasi. Versi CLI tanpa flag mempertahankan algoritma 1.0 untuk regresi. Gunakan --improved atau --network app/src/main/assets/rank8.json untuk 1.1. Tambah --candidates untuk mengekspor masukan dan skor.

Urutan 14 fitur dalam manifest. Bobot row-major 8×14 diikuti 8 bias dan 8 bobot keluaran. Standardisasi dilipat ke lapisan pertama. Fitur konstan tanpa subjek dibekukan nol. Peringkat memakai tanh dan keluaran linear. Penalti margin subjek dan aturan keamanan diterapkan di luar jaringan. Skor relatif dalam satu scene. MatMulInteger menggunakan skala tetap sesuai batas fitur dan tanh, bobot simetris per tensor. Lihat [panduan kuantisasi ORT](https://onnxruntime.ai/docs/performance/model-optimizations/quantization.html). FP16 pada CPU dapat memakai promosi ke FP32. Tidak ada jaminan akselerasi.

## Uji buta

Berikan hanya folder blind kepada penilai. Setiap nomor memiliki dua gambar dengan urutan acak. Di votes.csv isi rater dengan ID anonim dan vote dengan A, B atau tie. Duplikasi gambar identik boleh dinilai tie. Simpan kunci terpisah. Dari folder hasil gunakan python3 /lokasi/Bidik/tools/blind.py score blind/votes.csv setelah pengisian. Kunci mencatat pembanding A–D untuk setiap pasangan melawan E. Skor dipisah per pembanding dan kategori. Formulir luring tersedia di blind/index.html. Satu foto per kategori belum cukup untuk kesimpulan populasi.

## Pengujian tambahan

models/extra.json memuat 12 foto baru yang dipilih setelah aturan dan bobot dibekukan. Jalankan python3 tools/rank/evaluate.py target/extra --extra. Jangan gabungkan dengan foto pelatihan. Distribusi tambahan didominasi produk, minuman, interior dan jalan. Sudut kamera baru, cahaya ekstrem dan foto pribadi tidak diuji. Titik acuan tetap anotasi agen. Satu foto per kategori tidak cukup untuk membuat klaim pemasaran.

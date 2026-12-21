# Ekstensi foto alam CC0

Koleksi terpisah untuk eksperimen. Sumber foto adalah [iNaturalist Open Data](https://github.com/inaturalist/inaturalist-open-data), melalui [API pengamatan v2](https://api.inaturalist.org/v2/docs/) dan bucket S3 resmi. Snapshot memeriksa `photos[].license_code == "cc0"` pada setiap foto. Izin observasi dan label lisensi sebuah koleksi saja tidak cukup. [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) membolehkan penyalinan, adaptasi dan penggunaan komersial sejauh hak yang dapat dilepas oleh pemberi izin. Hak pihak lain, privasi, merek dan keakuratan klaim pengunggah tetap perlu dipertimbangkan.

## Mengulang snapshot

Jalankan dari akar repositori. Lingkungan saat pengambilan memakai Python 3.14.10, Pillow 13.0.0 dan requests 2.34.2. Python 3.14 dibutuhkan untuk antrean unduhan terbatas. Perintah berikut mengambil gambar sesuai izin yang dicatat dalam snapshot. Gunakan direktori kerja yang berisi 76 foto referensi versi 1.1.0 di `models/cc0`.

```sh
python tools/extension/prepare.py replay
```

Laporan sumber [reference.json](reference.json) mencatat kolom, URL kueri, identitas foto dan observasi, waktu pemeriksaan, kelompok kontributor, kategori, ID takson dan SHA-256 sebelum serta sesudah penghapusan metadata. Indeks kueri dimulai dari nol. Halaman sumber mengikuti `https://www.inaturalist.org/photos/{id}`. Gambar berasal dari `https://inaturalist-open-data.s3.amazonaws.com/photos/{id}/medium.jpg`. Bucket diperbarui berkala. Foto bisa hilang. Perbedaan isi, pustaka JPEG atau hash menghentikan replay. Tidak ada pengganti otomatis.

Keluaran lokal berada di `artefak-lokal/1.2.0/extension/` dengan indeks `manifest.json` dan gambar `candidates/{id}.jpg`. Gunakan **hanya entri manifest**. Gambar tidak dikomit. EXIF, GPS, nama dan nama akun tidak disimpan pada data akhir. ID foto memungkinkan penelusuran ke sumber publik. `creator_group` adalah token SHA-256 terpotong dari ID akun pengamat. Gunakan satu partisi untuk setiap token saat membagi data. Akun pengamat adalah perkiraan pengelompokan pembuat, bukan bukti identitas fotografer lintas platform.

## Pengambilan baru dan pemeriksaan

Untuk membuat koleksi baru, gunakan checkout terpisah dengan folder ekstensi kosong. Jalankan `download`, lalu `supplement` bila perlu, kemudian `review` sebagai argumen skrip. Setiap jendela mengambil hingga 200 observasi berstatus research grade. Status ini terkait identifikasi organisme. Kami memilih paling banyak satu foto per observasi dan sepuluh foto per akun. Unduhan metadata dipisah minimal 1,2 detik. Permintaan S3 dijeda 310 ms antarmulai dan dihentikan saat 429 atau 503. Penghitung payload S3 memiliki ambang 88 MB dengan beberapa unduhan kecil yang mungkin masih berlangsung. Jangan mengulang saat sumber sedang membatasi akses.

Skrip memeriksa ukuran JPEG, menangani orientasi EXIF, menyimpan ulang dengan kualitas 94 tanpa crop, dan membandingkan URL, SHA-256 serta dHash 64 bit dengan foto lama dan kandidat lain. Hamming ≤6 untuk gambar asli atau cermin memicu penolakan. Ini tidak mendeteksi seluruh duplikat, termasuk sudut lain dari peristiwa sama. Periksa kontak lokal `sheet-*.jpg` dan foto yang meragukan. Simpan satu nilai `sha256` hasil olahan per baris untuk foto pilihan dari `review.json` ke `reviewed.sha256`, lalu jalankan `finalize --clean` untuk membuang kandidat tidak terpilih dan lembar tinjauan. `freeze` memperbarui laporan referensi setelah kurasi.

Foto sangat condong pada alam, sering menampilkan subjek kecil dan makro. Tidak ada penilaian estetika, anotasi crop, persetujuan subjek manusia atau bukti kinerja model. Jangan memakai takson sebagai label mutu komposisi. Pengambilan ini tidak mengubah pembagian data atau tolok ukur lama.

## Hasil snapshot 21 Desember 2026

Sebanyak 593 JPEG lolos pemeriksaan berkas. Enam tersisih pada penyaringan duplikat. Dari 587 foto yang diperiksa melalui lembar kontak, 78 dikeluarkan karena tangan, detail identitas, komposisi berulang, isi meragukan atau keterbacaan buruk. Pemeriksaan visual gambar kecil bisa melewatkan detail. Tersisa **509 foto** dari 182 kelompok akun dan 417 ID takson. Sebarannya 273 Aves, 120 Plantae, 116 Insecta. Tidak ada foto manusia yang sengaja dipilih.

Penghitung payload S3 mencatat 75.154.508 byte, di luar panggilan API, header dan transfer yang putus. Sebagian unduhan mengalami timeout. Setelah melanjutkan pada jendela tambahan, pengumpulan dihentikan ketika tersedia cukup gambar. Verifikasi `replay` dari cache lokal memeriksa 509/509 berkas dan tidak menemukan duplikat lagi terhadap 76 foto lama maupun antaranggota snapshot. Unduh ulang keseluruhan dari jaringan bersih belum diuji. SHA-256 laporan referensi adalah `094274f028a21b006dbcce39f3fcda52bfc723f1e79e6ec45ad0c4b29be4bed7`.

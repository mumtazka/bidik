# Bidik 1.1.0

Kamera belakang Android luring dengan panduan komposisi dan opsi Rank8 eksperimental. ID sementara dev.bidik.camera, kode versi 2, API 26–36 (min dan target), arm64-v8a. Lihat ACCEPTANCE.csv untuk status aktual. Kualitas fotografi dan kecocokan sensor OEM memerlukan pengujian lanjutan.

## Pemakaian

Pengaturan → Gunakan Rank8 eksperimental mengaktifkan pemeringkat yang dilatih dari foto CC0. Aktif secara bawaan di Research. QA dan produksi memakai algoritma kontekstual sampai opsi ini dipilih. Rank8 hanya berjalan saat pemindaian. Jika model gagal dimuat, panduan tetap berfungsi. Lihat docs/RANK8.md dan docs/DEVICE11.md.

1. Gunakan APK QA di perangkat uji ARM64. Izinkan kamera. Ketuk jendela bidik untuk fokus dan cubit untuk zoom. Tombol rasio zoom mengembalikan 1×.
2. Ketuk Panduan. Pilih Cari frame atau tekan lama untuk memilih area subjek. Geser kotak dan ubah ukurannya dengan tombol atau cubitan. Kotak mencakup area yang Anda tentukan. Aplikasi tidak mengenali orang.
3. Tahan kamera sampai pilihan muncul. Pilih gambar kecil monokrom dari bingkai aktual atau gunakan Manual dan Kunci. Gerakkan perlahan mengikuti satu petunjuk. Perubahan mendadak bisa memutus pelacakan. Ulangi pemindaian bila target hilang.
4. Tekan lingkaran putih untuk menyimpan foto. Ketuk foto terakhir untuk melihat, membagikan atau menyalin. API 26–28 menyimpan di ruang aplikasi. Ekspor sebelum menghapus aplikasi. API 29+ memakai Pictures/Bidik.
5. Rana otomatis hanya di debug dan QA. Pilihan kembali mati saat aktivitas dijeda. Tombol Batal melepas kunci dan menghentikan hitung mundur. Produksi hanya menggunakan rana manual.

## Build Linux

Gunakan JDK 21, SDK platform 36, build-tools 36.0.0, platform-tools, NDK 28.2.13676358, rustup, Python 3.11+, readelf dan Git. Atur ANDROID_HOME. Gradle 9.9.4, AGP 9.1.0, Kotlin 2.3.10, Rust 1.100.1 dan CameraX 1.5.3 dipatok. Unduhan dependensi diperlukan saat build awal. Aplikasi tidak memerlukan koneksi.

```sh
rustup show
./scripts/verify.sh host
./scripts/verify.sh android
export BUNDLETOOL=/opt/tools/bundletool-all-1.18.2.jar
./scripts/verify.sh release
```

Jalankan ./scripts/verify.sh untuk tiga tahap sekaligus. Keluaran Gradle ada di app/build/outputs. Pengujian perangkat terpisah. Gunakan emulator lab terisolasi dengan kamera sintetis. Set ANDROID_SERIAL dan BIDIK_ABI=x86_64 saat menjalankan ./scripts/verify.sh device. Variabel ABI harus dilepas kembali untuk produksi. Build lokal khusus dijelaskan di docs/DECISIONS.md.

## Pengembangan

- crates/frame-core menyediakan peta integral dan geometri. frame-tracking menangani kemiripan visual. frame-jni mengalirkan luma dan status. frame-cli membaca PNG/JPEG dengan orientasi input sudah tegak.
- app/src/main/java/dev/bidik/camera berisi antarmuka, CameraX, kontrol lifecycle, pelacak sesi dan transaksi foto.
- tools/train.py --smoke menguji model linear sintetis. tools/blind.py membantu evaluasi manusia. Baca docs/ML.md.
- RELEASE.md memuat batas distribusi dan pengujian. Simpan mapping dan simbol di luar distribusi.

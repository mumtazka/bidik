# Bidik 2.0.0 · QA

Kamera belakang Android untuk ARM64, API 26–36. Lihat [hasil uji dan batas versi 2.0](WORKLOG.md). Dokumen penerimaan dan rilis 1.x adalah arsip.

## Memotret

1. Beri izin kamera. Ketuk untuk fokus, cubit untuk zoom atau pilih rasio di kiri atas.
2. Ketuk bintang untuk satu saran komposisi. Mode lokal menggunakan heuristik isi gambar dan dapat mempertahankan bingkai semula. AI daring hanya bekerja setelah konfigurasi dan persetujuan melalui [layanan pilot](service/README.md).
3. Untuk memilih sendiri, tahan pada gambar atau ketuk ikon bingkai. Geser bagian dalam untuk memindahkan, tarik sudut kanan bawah untuk mengubah ukuran, lalu lepas. Ikuti arah yang ditampilkan. Setelah stabil, kamera mencoba memperbesar jika perangkat mendukungnya. Pada kamera dengan zoom tetap, panduan hanya menunjukkan posisi. Tekan × untuk membatalkan.
4. Tombol putih memotret tampilan kamera saat ini dan membuka editor. Pilih tampilan, sesuaikan efek, atau tambahkan bingkai. Tahan foto untuk membandingkan dengan aslinya. Simpan membuat salinan. API 26–28 menyimpan di ruang aplikasi, jadi bagikan salinan sebelum menghapus aplikasi. API 29+ menyimpan di Pictures/Bidik.

## Build Linux

Gunakan JDK 21, SDK platform 36, build-tools 36.0.0, platform-tools, NDK 28.2.13676358, rustup, Python 3.11+, readelf dan Git. Atur ANDROID_HOME. Gradle 9.9.4, AGP 9.1.0, Kotlin 2.3.10, Rust 1.100.1 dan CameraX 1.5.3 dipatok. Unduhan dependensi diperlukan saat build awal. Mode manual dan saran lokal tidak memerlukan koneksi.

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
- Simpan mapping dan simbol di luar distribusi. APK QA ditandatangani untuk pengujian. APK dan AAB produksi belum ditandatangani.

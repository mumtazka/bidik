# Audit awal 1.2

Basis 68e4e8a. Frame-core dan Rank8 memakai gradien integral, 14 angka dan MLP 128 parameter. Lokasi objek belum dijelaskan oleh ringkasan ini. Label preferensi berasal dari IoU kotak agen. Rasio tetap dan banyak contoh berbingkai baik menguntungkan baseline asli. Pembagian gambar 1.1 mengizinkan koleksi fotografer sama di beberapa split. Foto produk memengaruhi penyesuaian fallback.

Tracker mengulang pencarian sudut hingga tiga kali pada tekstur minim. Ambang terendah 25 gagal pada 824 gelap. Estimasi transformasi menggunakan seluruh frame, berisiko pada paralaks. Koreksi acuan dan korelasi tetap wajib. Kolom recovery sebelumnya hanya menguji ulang gambar acuan identik.

JNI menyalin tiga array luma ke buffer thread. Analyzer latest-only dan mailbox UI membatasi antrean. Kandidat monokrom dan pembacaan bobot perlu diselaraskan dengan request. Transaksi JPEG rentan saat layanan kamera abort atau callback datang setelah rebind. QA mengaktifkan log per frame dan opsi shutter otomatis sehingga profilnya berbeda dari produksi. Skrip rilis hanya mengenali Rank8. Pengukuran emulator tidak mencakup validasi perangkat fisik.

## Verifikasi angka dan integrasi

- Audit ulang Rank8 memberi 14 masukan, 8 neuron, 128 parameter, 44/8/12 dan epoch 280. Uji ulang 6.699 kandidat memberi galat maksimum 4,77×10⁻⁶ vs NumPy. Pada 12 foto tambahan, urutan asli/tengah/legacy/konteks/Rank8 menghasilkan IoU 0,8360/0,7281/0,7397/0,8008/0,8253 dan retensi 1/0,9011/0,9324/0,9891/0,9939. Semua angka cocok pada empat desimal. Lihat benchmark/summary.csv baris split/extra.
- Jalur linear frame-infer tetap dipakai regresi. Vision menjalankan pooling di frame-core dan JNI yang sama, dengan satu cache detector dan satu pembacaan model tiap sesi kamera. Biaya besar tersisa pada cascade multiskala dan iterasi piksel ROI yang tumpang tindih. Korelasi di dalam target membatasi drift, tetapi transformasi global tidak dapat memisahkan objek bergerak.
- Kotlin memvalidasi panjang, rentang bobot dan kotak hasil. Proteksi SHA-256 berada saat build dan audit paket. JNI sinkron tidak dapat dihentikan persis di 300 ms. Penanganan OOM Kotlin tidak menjamin pemulihan jika alokasi native mengakhiri proses. Penolakan permintaan lama, image close, zoom dan transaksi JPEG masih perlu diuji di OEM.
- Label bersumber dari agen. Foto 1.1 sudah pernah dilihat dan bukan holdout prospektif. Snapshot 24 gambar dibekukan sebelum penilaian 1.2. Tidak ada klaim evaluasi lintas fotografer, deteksi pose, semantik semua kategori, gaze, horizon fisik, garis perspektif atau estetika manusia.

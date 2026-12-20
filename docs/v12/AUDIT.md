# Audit awal 1.2

Basis 68e4e8a. Frame-core dan Rank8 memakai gradien integral, 14 angka dan MLP 128 parameter. Lokasi objek belum dijelaskan oleh ringkasan ini. Label preferensi berasal dari IoU kotak agen. Rasio tetap dan banyak contoh berbingkai baik menguntungkan baseline asli. Pembagian gambar 1.1 mengizinkan koleksi fotografer sama di beberapa split. Foto produk memengaruhi penyesuaian fallback.

Tracker mengulang pencarian sudut hingga tiga kali pada tekstur minim. Ambang terendah 25 gagal pada 824 gelap. Estimasi transformasi menggunakan seluruh frame, berisiko pada paralaks. Koreksi acuan dan korelasi tetap wajib. Kolom recovery sebelumnya hanya menguji ulang gambar acuan identik.

JNI menyalin tiga array luma ke buffer thread. Analyzer latest-only dan mailbox UI membatasi antrean. Kandidat monokrom dan pembacaan bobot perlu diselaraskan dengan request. Transaksi JPEG rentan saat layanan kamera abort atau callback datang setelah rebind. QA mengaktifkan log per frame dan opsi shutter otomatis sehingga profilnya berbeda dari produksi. Skrip rilis hanya mengenali Rank8. Pengukuran emulator tidak mencakup validasi perangkat fisik.

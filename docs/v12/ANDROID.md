# Kamera dan UI Android 1.2

## Audit dan penggunaan

Audit visual atas 25 PNG di [arsip verifikasi](../verification/) mencakup izin, pratinjau, pengaturan, pemilihan subjek, kunci, kontrol manual, pemotretan dan tinjauan foto. Pada [pemilihan lama](../verification/final_proposals.png), tampilan kecil monokrom menyulitkan perbandingan warna. [Mode lanskap](../verification/landscape.png) menempatkan kontrol di sisi kanan. [Pengaturan lama](../verification/final_settings.png) memakai dialog abu-abu dengan uraian rapat. Gambar tersebut merupakan bukti tampilan versi terdahulu saja.

- Ketuk **Cari frame** langsung dari kamera. **Panduan** membuka kontrol tambahan. Tahan subjek untuk menentukan area, atau pilih **Manual** untuk menentukan bingkai sendiri.
- Ketuk layar untuk pengukuran fokus. Lingkaran menunjukkan posisi sentuhan. Kamera menentukan keberhasilan fokus. Jepit layar untuk zoom atau ubah ukuran area yang sedang diedit.
- Ketuk satu rekomendasi untuk mengunci. Geser baris kontrol secara horizontal bila pilihan melewati tepi layar. Ikuti panah dan petunjuk. **Siap** adalah estimasi visual. Jepret dengan tombol putih dan buka foto melalui gambar kecil di kiri.
- **Setelan** menyediakan pilihan metode, kisi, hemat daya, getaran serta kompensasi pencahayaan bila tersedia. Opsi rana otomatis hanya untuk QA dan debug, perlu diaktifkan lagi setelah aplikasi dijeda.

## Analisis

| Varian | Default instalasi baru | Pilihan lain |
|---|---|---|
| Release | Lite | Rank8 |
| QA dan debug | Lite | Rank8, Vision V2 Beta |
| Research | Vision V2 Beta | Lite, Rank8 |

Preferensi Rank8 versi lama tetap berlaku. Model dimuat saat pemindaian pertama, di utas analisis tunggal, lalu digunakan ulang selama pengikatan kamera. Nama metode di atas rekomendasi menunjukkan metode yang mengembalikan hasil. Saat hemat daya atau status termal Android mencapai MODERATE, aplikasi langsung memakai Lite. Aplikasi memeriksa kondisi ini paling sering sekali per detik saat analisis aktif.

Jika model tidak bisa dibaca, parameter tidak valid, hasil JNI kosong berupa null, koordinat tidak valid, atau pemuatan dan inferensi melampaui 300 ms, aplikasi mencoba metode berikutnya dalam urutan Vision V2 → Rank8 → Lite. Hasil terlambat dibuang **setelah** JNI kembali. Batas ini tidak dapat menghentikan panggilan native yang macet. Saat Java melempar OutOfMemoryError selama pemuatan atau inferensi, aplikasi melepas cache dan mencoba Lite. Terminasi proses oleh OS atau kegagalan alokasi fatal di native tetap mungkin. Metode yang gagal dilewati hingga kamera diikat ulang.

Warna berasal dari bidang U/V pada ImageProxy yang sama dengan luma untuk pemindaian. Konversi BT.601 memakai posisi crop, rotasi dan stride per bidang. Perbedaan warna dengan JPEG bisa terjadi karena pengolahan ISP. Pelacakan tetap menggunakan luma saja.

## Pemulihan kamera

ImageCapture menggunakan MAXIMIZE_QUALITY dan ViewPort yang sama dengan pratinjau dan analisis. Ukuran JPEG mengikuti negosiasi CameraX dengan perangkat. Aplikasi tidak memotong ulang JPEG menurut rekomendasi. Rana diblokir selama permintaan zoom dan 150 ms setelah penyelesaiannya.

Setiap jepretan memiliki berkas sementara unik. Hanya satu callback atau timer yang dapat menyelesaikan transaksi. Bila callback kamera belum datang setelah 15 detik, aplikasi membatalkan hasil terlambat dan membuka kembali rana setelah pemulihan kamera. Timer berhenti sebelum tahap penulisan MediaStore. Pada Android 10 ke atas, JPEG dipublikasikan setelah pemeriksaan dimensi dan jumlah byte. Kegagalan penyalinan memicu penghapusan entri tertunda. Penghentian paksa proses selama penulisan tetap dapat meninggalkan berkas sementara atau entri tertunda.

Galat kamera membatalkan panduan, membersihkan overlay dan melepas observer. Aplikasi menjadwalkan satu pengikatan ulang setelah 1,2 detik dan menyediakan tombol coba lagi. Tidak ada jepretan otomatis pengganti. Jika layanan kamera virtual mati seperti pada input 819, pemulihan tetap bergantung pada layanan sistem. Uji CaptureGate menyimulasikan persaingan callback dan timer, tanpa menyimulasikan kerusakan provider.

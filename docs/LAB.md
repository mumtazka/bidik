# Verifikasi kamera

Gunakan emulator terisolasi dan perangkat fisik yang diizinkan khusus untuk pengujian. Jangan gunakan foto pribadi. Jalankan scripts/lab.sh hanya pada emulator kamera sintetis. Catat fingerprint build, OS, ABI, ukuran halaman, resolusi use case, status daya dan suhu awal.

1. Instal bersih offline. Uji tolak, tolak permanen dan kembali dari Pengaturan. Coba kamera sibuk, izin dicabut, penyimpanan penuh dan proses dihentikan. Verifikasi URI pending, cache dan file kosong.
2. Uji portrait, landscape, font 1/1,3/2, TalkBack, layar 320dp dan tablet. Rekam layar izin, mode foto, scan, pilihan, terkunci, siap, hilang, hasil dan setelan. Ulang 20 siklus jeda selama scan dan rotasi saat capture.
3. Gunakan chart empat sudut dan panah. Cocokkan koordinat overlay terhadap JPEG tegak pada 1×, 1,5× dan 2×. Rekam dimensi, EXIF dan batas area. Pastikan target kanan memberi perintah arah kanan. Uji zoom cepat, parallax, objek lewat, pola berulang dan gerakan mendadak.
4. Uji rana otomatis QA dengan kunci valid. Batalkan saat hitung mundur dan saat masuk background. Uji 100 foto pada media lab kosong. Hitung URI unik, JPEG valid, metadata tanpa GPS dan perubahan memori.
5. Bandingkan Foto dengan Panduan pada adegan dan kecerahan konstan selama 15–20 menit per mode. Rekam 30 cold launch dan ≥100 scan hangat, latensi antarmuka, usia frame bila timebase sesuai, PSS, Perfetto, frame terlewat, daya dan thermal. Laporkan p50/p95/p99 dan ukuran sampel. Jangan menggunakan waktu CLI sebagai FPS.

## Pengulangan pada emulator API 26

Buat fixture dengan tools/chart.sh /tmp/bidik-chart.jpg (ImageMagick dan font DejaVu). Jalankan AVD x86_64 API 26, layar 720×1280, 320 dpi dengan -camera-back imagefile:/tmp/bidik-chart.jpg -camera-front none. Aktifkan mode pesawat melalui UI emulator. Pastikan ADB hanya menargetkan emulator melalui ANDROID_SERIAL. Instal build debug untuk ABI x86_64, izinkan kamera dan ambil satu gambar chart untuk membuat folder foto. Khusus emulator sintetis kosong, jalankan python3 tools/stress.py --synthetic-only dengan Pillow. Skrip menggunakan koordinat tombol pada layout ini. Jangan mengganti ukuran layar saat berjalan. Skrip memotret 100 kali, menghitung nama baru dan memeriksa JPEG serta GPS via run-as aplikasi debug. Gunakan AVD sekali pakai dan jangan pilih webcam. PSS sesaat bukan bukti bebas kebocoran.

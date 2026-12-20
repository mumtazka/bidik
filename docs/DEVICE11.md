# Lab Infinix X6833B

Gunakan hanya pada perangkat Android 14 ARM64 milik lab yang diizinkan, layar terbuka, bahasa ID atau EN, orientasi potret. Gunakan adegan uji tanpa informasi pribadi. Pastikan aplikasi QA atau Research 1.1.0 telah diinstal dan izin kamera diberikan secara sadar. Skrip memeriksa model, ABI, versi, izin dan fokus. Tidak memasang aplikasi, memberikan izin atau mengubah thermal. Jangan menjalankan pengujian di perangkat produksi yang sedang digunakan.

```sh
python3 tools/device.py --authorized --serial "$ANDROID_SERIAL" --out target/manual --seconds 900 --manual
python3 tools/device.py --authorized --serial "$ANDROID_SERIAL" --out target/guide --seconds 900
python3 tools/device.py --authorized --serial "$ANDROID_SERIAL" --out target/chart --seconds 30 --capture --chart
```

Default Research, tambah --variant qa untuk QA. Kedua sesi pertama tidak memotret. --capture menyimpan satu JPEG melalui tombol shutter. --chart menyimpan screenshot lokal. Uji mematikan proses aplikasi lab sebelum dan sesudah sesi. Mulai dengan tingkat baterai, suhu, pencahayaan dan kecerahan layar sebanding. Gunakan ADB nirkabel di jaringan lab bila mengukur baterai tanpa daya USB. Bandingkan charge counter awal dan akhir hanya ketika tidak mengisi daya dan satuan terverifikasi. Catat jika counter tidak tersedia. Ulangi sesi pendek untuk persentil startup dan scan.

device.json mencatat startup dari uptime sebelum perintah launch sampai CameraX STREAMING, bukan waktu foton pertama. Presentasi SurfaceFlinger diukur terpisah dari interval analyzer. Estimasi frame terlewat dihitung terhadap target 30 Hz. Buffer terbatas, polling terlambat dan layer vendor dapat mengurangi akurasi. Bidang kosong berarti tidak terukur. Tracking mengukur pemanggilan JNI dan koreksi anchor. Native scan mencakup fitur, ranking dan seleksi. tap_ms mengukur permintaan ke UI sebelum menggambar. CPU dari dumpsys cpuinfo, PSS dari meminfo, thermal dan battery dari dumpsys. Log dibatasi PID aplikasi dan tag BidikPerf. Kehilangan target harus ditinjau bersama invalid, recovery dan durasi.

Untuk akurasi, pakai chart planar yang memiliki empat tanda sudut. Kunci posisi dan ulangi setelah menggeser kamera. Tandai titik yang sama pada screenshot dan overlay sesuai urutan kiri atas, kanan atas, kanan bawah, kiri bawah. Gunakan koordinat relatif ke viewfinder dalam piksel, kurangi offset insets. Simpan array JSON berisi objek dengan chart dan overlay masing-masing empat pasangan [x,y]. Jalankan python3 tools/overlay_error.py corners.json. Verifikasi secara terpisah bidang pandang JPEG yang telah dinormalisasi EXIF. Penandaan ground truth belum otomatis. Tidak ada hasil fisik dalam paket ini.

Timestamp kamera dapat memiliki epoch berbeda atau satuan vendor yang salah. Pada emulator 26, selang yang dilaporkan sekitar 33 ribu saat periodenya sekitar 33 milidetik. Analisis waktu emulator memakai elapsedRealtime dan System.nanoTime. Perlakukan analysis_period_ms dan presentasi sebagai belum terverifikasi jika timebase atau layer tidak cocok. Pengukuran tracking_hz hanya bermakna pada satu interval lock tanpa jeda pemilihan ulang. Bila gesture memicu pemindaian ulang, pisahkan log per siklus sebelum menghitung.

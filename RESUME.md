# Bidik 1.1.0

Mulai dari README.md dan docs/v11/REPORT.md. Bukti di docs/verification adalah arsip versi 1.0.0. Source versi 1.1.0 menyertakan fixture nyata di models/cc0, bobot Rank8 yang diizinkan oleh scripts/policy.py dan seluruh alat pengujian.

- Gunakan scripts/verify.sh host, android dan release. Untuk ARM64, jangan set BIDIK_ABI. Sistem CI memakai SDK dan NDK lengkap. Rincian workaround toolchain lokal pada docs/DECISIONS.md.
- Untuk pengujian baru, utamakan docs/DEVICE11.md, periksa crash kamera virtual yang tercatat di docs/v11/error.log, verifikasi pemulihan lock dan bandingkan JPEG memakai chart fisik. Hanya gunakan perangkat yang sudah diizinkan.
- Reproduksi pemeringkat dan evaluasi visual di docs/RANK8.md. Perlu penilaian manusia, gambar baru yang dipisahkan per fotografer dan validasi tanpa penyesuaian pada foto uji. Jangan memakai checkpoint LiveCompose dengan izin turunan yang belum terverifikasi.
- Lihat ACCEPTANCE.csv dan RELEASE.md sebelum distribusi. Publikasi dan penandatanganan produksi belum diizinkan.

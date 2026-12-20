# Prosedur rilis Bidik

Status distribusi diblokir. Dokumen ini untuk pemilik. Tidak ada publikasi, penandatanganan produksi atau pengajuan formulir.

| Varian | ID | Kegunaan | Tanda tangan |
|---|---|---|---|
| debug | dev.bidik.camera.debug | Diagnostik lokal | Debug |
| qa | dev.bidik.camera.qa | R8 dan pengujian kamera | Debug |
| research | dev.bidik.camera.research | Ranker eksperimen | Debug |
| release | dev.bidik.camera | APK dan AAB produksi | Unsigned secara default |

1. Konfirmasikan merek, applicationId, kepemilikan serta riwayat versi. Versi lokal saat ini memakai versionCode 2 dan versionName 1.1.0. Perbarui ID, kode dan label di Gradle serta manifest. Periksa ulang dependensi, izin data dan model. Jangan memakai sertifikat debug untuk produksi.
2. Jalankan skrip verifikasi di checkout baru, audit AAB dan split, tinjau ACCEPTANCE.csv. Uji perangkat fisik dengan izin lab. Periksa chart, fokus, penyimpanan, penolakan izin, latensi, regresi R8 dan suhu. Uji perangkat 16 KB dengan adb shell getconf PAGE_SIZE. Android memerlukan [dukungan halaman 16 KB](https://developer.android.com/guide/practices/page-sizes). Verifikasi statis saja belum cukup.
3. Ikuti [App Signing](https://developer.android.com/studio/publish/app-signing). Gunakan upload key yang disetujui untuk AAB. Play App Signing menandatangani distribusi dengan app signing key. Hanya setelah otorisasi, isi lingkungan aman sesuai signing.properties.example, fingerprint SHA256 huruf besar tanpa titik dua, jalankan scripts/distribution.sh dan periksa sertifikat keluaran. Skrip berhenti jika variabel hilang. Jangan mengirim kredensial ke chat atau menyimpan key dalam repo. AAB tidak dipasang langsung. Jangan bagikan APK unsigned.
4. Pada pemeriksaan 20 Desember 2026 [target API ponsel baru](https://support.google.com/googleplay/android-developer/answer/11926878) minimal 36. Verifikasi kembali pada tanggal pengajuan. Lengkapi kontak, URL privasi publik, Data Safety, audience, rating, iklan dan [aset Play](https://support.google.com/googleplay/android-developer/answer/9866151?hl=en). Sertakan minimal dua tangkapan layar nyata yang sah. Jangan gunakan gambar kamera emulator sebagai promosi.
5. Setelah persetujuan terpisah, unggah manual ke internal testing, tinjau pre-launch report dan verifikasi split pada perangkat nyata. Untuk [akun pribadi baru setelah 13 November 2023](https://support.google.com/googleplay/android-developer/answer/14151465), siapkan minimal 12 penguji closed testing yang terus ikut selama setidaknya 14 hari, kemudian ajukan akses produksi. Konfirmasikan ketentuan aktual akun.
6. Arsipkan simbol, mapping, hash dan catatan perubahan per versionCode. Gunakan rollout bertahap bila tersedia untuk pembaruan. Pantau Android vitals, crash, ANR dan masalah kamera. Hentikan rollout bermasalah. Perbaiki atau kembalikan kode stabil dengan versionCode lebih tinggi. Pertahankan URI foto lama, beri nilai aman untuk preferensi baru dan uji migrasi tanpa menghapus data pengguna.

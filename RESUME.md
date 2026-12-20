# Status penyerahan

Gunakan README.md, PROGRESS.md, ACCEPTANCE.csv dan docs/verification. Jalankan scripts/verify.sh dengan SDK/NDK resmi. Pada host Arch lihat docs/DECISIONS.md. Build lab ARM64 dan pengujian emulator x86_64 memiliki batas yang berbeda.

Build bersih tercatat di clean.log. Ekstraksi Git bersih memakai cache dependensi offline. Dua file Kotlin yang sudah dikoreksi, MainActivity.kt dan Photos.kt, disalin ke salinan bersih sebelum kompilasi Android. Tahap ini mendahului remap path Rust. Build ARM64 final di android.log menambahkan remap dan pemeriksaan private path. Audit akhir ada di audit.log. Hanya artefak akhir yang boleh digunakan untuk uji lanjutan. Perintah yang sempat gagal tercatat di PROGRESS.md.

Prioritas berikutnya adalah matriks perangkat fisik untuk stabilitas tracking dan viewport, API 29+ untuk transaksi MediaStore, perangkat 16 KB, studi kualitas dan tinjauan legal. Sediakan bukti hak model dan data sebelum mengaktifkan model apa pun. Identitas, kontak dan signing tetap milik pemilik. Tidak ada akses Play atau persetujuan publikasi.

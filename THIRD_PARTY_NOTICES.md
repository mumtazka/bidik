# Komponen pihak ketiga

Lihat docs/inventory.csv untuk dependensi Gradle dan Cargo, termasuk alat pengujian dan CLI. docs/RUST-LICENSES.txt mengumpulkan berkas lisensi yang tersedia dari crate lokal. Gradle wrapper, AndroidX, CameraX dan Kotlin menggunakan Apache License 2.0. Pemberitahuan library Android juga berada di META-INF dalam paket bila disertakan oleh penerbit. Rust std memakai lisensi MIT atau Apache-2.0. Lihat [pemberitahuan Rust](https://www.rust-lang.org/policies/licenses). Periksa kembali syarat dan pemberitahuan seluruh dependensi untuk versi final sebelum publikasi.

Pemeriksa tests/external/check_crops.py berasal dari paket spesifikasi pemilik dan hanya untuk pengujian. Gambar pemasaran dibuat secara lokal dari bentuk geometri dan font DejaVu Sans. Cascade Haar OpenCV hanya untuk varian eksperimen dan QA serta debug. Lihat app/src/vision/assets/face-license.txt untuk pemberitahuan Intel. Asal foto dan model tercatat di models/v2/licenses.jsonl, models/v2/manifest.json dan tools/extension/reference.json. Lisensi distribusi kode milik pemilik belum ditetapkan.

Foto uji dan label mengacu pada models/photos.json dan models/LICENSE-Rank8.txt. Hanya parameter Rank8 yang masuk APK harian. Runtime ONNX dan dependensi Python hanya digunakan pada komputer pengembang.

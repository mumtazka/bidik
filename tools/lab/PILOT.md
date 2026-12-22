# Pilot komposisi lokal Bidik 2.0

Dari akar proyek dengan aset CC0, Python 3, NumPy, Pillow dan font DejaVu Sans tersedia, jalankan

```sh
cargo build --offline --release -p frame-cli
out=artefak-lokal/v2/pilot
python3 tools/lab/pilot.py "$out"
python3 -m unittest discover tools/lab
```

Empat lembar `pilot-*.jpg` dan `pilot.csv` membandingkan foto asli A, heuristik Konteks lama D dan heuristik lokal G. Pipeline menggunakan luma dengan sisi terpanjang 320 piksel, batas pembesaran relatif 3,5× dan tanpa kotak subjek masukan atau detektor opsional. Angka zoom ini adalah batas simulasi. JPEG berwarna dibuat dari sumber CC0 yang sama. Kolom online ditandai belum diuji. Tidak ada pemanggilan layanan atau penilaian manusia.

| Metode | KEEP dari 24 | Retensi rata-rata ROI lemah | Zoom terbesar terpilih |
|---|---:|---:|---:|
| Asli | 24 | 100% | 1× |
| Konteks | 22 | 99,45% | 1,32× |
| Lokal 2.0 | 17 | 98,61% | 1,32× |

Setiap foto menghasilkan delapan alternatif termasuk asli. Waktu fungsi compose p95 host 1,05 ms pada satu putaran, di luar dekode, integral image dan JNI. Hasil fotografi perangkat, biaya, latensi dan kualitas provider belum diukur.

Set 24 foto historis dipakai untuk iterasi desain. Jangan gunakan set ini sebagai holdout independen. Versi awal memilih tiga crop dan memotong produk. Setelah perlindungan siluet dan penyesuaian kepadatan, sembilan crop terpilih, tetapi teko dan cangkir 836 terpotong. Syarat tambahan retensi energi visual membuat foto 836 dipertahankan dan produk 805 serta 842 utuh. Hasil akhir masih memotong ujung menara 81, mengurangi konteks bawah produk 841 dan menghilangkan sebagian ruang di depan sepeda 850. Foto malam 818 mengurangi langit tanpa pembesaran ekstrem. Pada grup 43 masih ada semua pendaki dengan ruang kanan lebih sempit. Ini inspeksi visual oleh agen, tanpa skor selera manusia.

## Uji buta

Bagikan hanya `blind/index.html`. Cara mengisi sama seperti di [panduan Lab](../../docs/LAB12.md). G melawan A dan D pada 48 soal, termasuk hasil KEEP yang identik. Setelah menerima satu JSONL terakhir per penilai independen, jalankan

```sh
python3 tools/lab/pilot_score.py "$out" /lokasi/privat/benchmark-*.jsonl > "$out/preference.csv"
```

Scorer memeriksa urutan, versi dan duplikasi dengan kunci privat. Setiap foto mendapat skor (menang + 0,5 × seri) / (menang + seri + kalah). Lewati dan keduanya buruk dihitung terpisah. Rata-rata dan interval persentil bootstrap 95% memakai foto sebagai unit, 10.000 iterasi. Status pending hingga semua pasangan memiliki setidaknya tiga jawaban yang dapat dinilai. ID acak tidak membuktikan independensi. Untuk uji lanjutan kumpulkan minimal 150 scene berizin yang belum dilihat dan verifikasi duplikasi sebelum membekukan manifest baru. Perbandingan provider dan penalti zoom pada kamera fisik tetap tertunda.

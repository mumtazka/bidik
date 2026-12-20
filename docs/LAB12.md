# Bidik Preference Lab 1.2

## Meminta teman menilai

1. Kirim hanya satu berkas HTML dari paket benchmark. Pilih `blind/index.html` untuk menguji model atau `training/index.html` untuk membantu pelatihan. Jangan kirim kunci atau laporan sebelum penilaian. Foto sudah tertanam dalam HTML.
2. Minta setiap orang membuka berkas di browser, memakai satu profil sendiri dan tidak mencantumkan nama atau kontak. Setiap sesi mendapat ID acak. Browser mengacak urutan soal dan posisi kiri/kanan. Tidak ada unggahan otomatis.
3. Ketuk foto untuk memperbesar. Isi alasan bila perlu, lalu pilih **A** atau **B**, **T** untuk sama bagus, **X** untuk keduanya buruk, **S** untuk lewati. **Z** mengurungkan jawaban. Jika foto tampak sama, pilih sesuai penilaian tanpa menebak.
4. Lanjutkan dari alamat, profil dan perangkat yang sama. Progres tersimpan di localStorage. Jika browser memblokir penyimpanan lokal, unduh sebelum menutup halaman. Utamakan browser biasa di luar mode privat. Untuk akses lokal HTTP di komputer jalankan `python3 -m http.server 8120 --bind 127.0.0.1 --directory artefak-lokal/1.2.0/benchmark/blind` dan buka `http://127.0.0.1:8120/`.
5. Minta satu ekspor JSONL terakhir per orang lewat saluran privat. CSV tersedia untuk inspeksi. Simpan alasan bebas dan waktu jawaban secara privat. Jangan masukkan ekspor ke Git.

## Menjalankan dari akar repositori

Gunakan Python 3, NumPy, Pillow, DejaVu Sans, Rust, foto CC0 di `models/cc0` dan bobot model bawaan. Manifest foto ada di `models/photos.json` dan `models/extra.json`. Skrip memverifikasi hash tiap foto. Jangan aktifkan opsi Python `-O` karena pemeriksaan sumber lama menggunakan assert.

```sh
out=artefak-lokal/1.2.0/benchmark
cargo build --release -p frame-cli
python3 tools/lab/build.py "$out"
python3 -m unittest discover tools/lab
python3 tools/lab/score.py "$out/private-key.json" /lokasi/privat/benchmark-*.jsonl > "$out/votes.csv"
```

Jalankan perintah terakhir setelah menerima jawaban. Jangan menimpa folder uji saat pengumpulan berlangsung. File kunci mengikat versi tampilan, soal, foto, split dan koordinat. Scorer menolak duplikasi identitas per soal, data pelatihan, urutan crop yang salah dan ekspor versi lain. Kunci memudahkan pemeriksaan konsistensi. Sumber dan identitas lokal tidak membuktikan keaslian penilai.

- **Evaluasi** memuat 144 pasangan G melawan A–F pada 24 foto. Sebanyak 79 pasangan identik menjadi kontrol bias sisi, termasuk 12 dari 24 perbandingan G melawan E. Scorer melaporkan jumlah kontrol dan pilihan sisi secara terpisah. Hanya pasangan berbeda masuk ke statistik preferensi. Rasio menang dan kalah dibagi jumlah keputusan A/B. Seri dan keduanya buruk dibagi semua respons selain lewati. Interval persentil 95% memakai 10.000 bootstrap per foto, seed 120, dengan minimal dua foto berkeputusan. Hasil sampel kecil sangat tidak pasti. Korelasi antarjawaban satu penilai belum dimodelkan.
- **Pelatihan** memuat 44 foto train. Setiap pasangan membandingkan kandidat skor teratas Vision dengan alternatif terdekat dalam urutan skor yang IoU-nya di bawah 0,8 terhadap kandidat teratas. Pemeriksaan lokal menemukan tepat satu kecocokan untuk masing-masing dari 88 crop di `target/vision.npz`. Ekspor JSONL berisi ID foto, split, mode, ID soal, versi, ID penilai, dua kotak xyxy ternormalisasi, pilihan relatif tampilan, alasan, sumber, status pertukaran dan waktu UTC.

Untuk melatih model baru, gunakan salinan kerja terpisah karena pelatih menulis ulang aset. Sediakan satu file JSONL gabungan dari ekspor training terakhir setiap penilai. Simpan salinan model lama dan kunci evaluasi. Jangan pernah mencampur ekspor benchmark ke korpus latihan.

```sh
OPENBLAS_NUM_THREADS=1 python3 tools/vision/data.py
OPENBLAS_NUM_THREADS=1 python3 tools/vision/train.py --labels /lokasi/privat/train-only.jsonl
```

## Hasil uji geometri pada 24 foto

Snapshot `tools/lab/frozen.json` dibekukan di commit `b62998f`. Set historis mencakup 12 foto test dan 12 extra. Kelompok, tag tambahan dan ROI wajah adalah anotasi awal oleh agen AI. Penafsiran ruang negatif dan kategori sulit masih perlu verifikasi manusia. Satu fotografer atau agensi dapat muncul di beberapa split. Set kecil ini belum memberi bukti generalisasi ke populasi baru.

| Metode | IoU | Retensi subjek | Area tersisa | Tetap | Objek terpotong | NDCG@5 |
|---|---:|---:|---:|---:|---:|---:|
| A Asli | .8309 | 100% | 100% | 100% | 0 | — |
| B Tengah | .7318 | 90.92% | 64% | 0% | 19 | — |
| C Legacy | .7651 | 95.23% | 90.88% | 87.5% | 3 | — |
| D Konteks 1.1 | .8236 | 99.45% | 96.88% | 91.7% | 1 | .9004 |
| E Rank8 | .8375 | 99.69% | 94.24% | 58.3% | 2 | .9006 |
| F Vision V2 | .8096 | 99.25% | 93.85% | 62.5% | 2 | .8813 |
| G Vision V2 + wajah | .8096 | 99.25% | 93.85% | 62.5% | 2 | .8813 |

**Rank8 tetap unggul pada estimasi titik IoU.** Selisih G terhadap E sebesar −0,02794 dengan interval bootstrap berpasangan 95% [−0,06945, +0,00748]. Pengujian tanpa kotak subjek masukan. Model G mendeteksi satu wajah di foto 834. Semua crop teratas G sama dengan F. Pada tiga foto yang memiliki anotasi wajah, tidak ada potongan wajah oleh G. Sampel ini terlalu kecil untuk menyimpulkan efikasi perlindungan. Produk 841 dan jalanan 850 kehilangan sebagian ROI subjek, masing-masing mempertahankan 94,0% dan 88,0%. Belum ada suara manusia sehingga target 60% kemenangan terhadap Rank8 belum terukur.

| Kelompok | Jumlah | IoU E | IoU G | Tetap E | Tetap G |
|---|---:|---:|---:|---:|---:|
| Pertahankan | 8 | .9572 | .9018 | 6 | 4 |
| Perbaiki | 8 | .7512 | .7153 | 5 | 6 |
| Ambigu | 8 | .8041 | .8118 | 3 | 5 |

G lebih sering mengubah foto yang ingin dipertahankan dan cenderung melewatkan foto yang membutuhkan koreksi. Prioritaskan verifikasi manusia terhadap kedua kelompok pada iterasi berikut dengan set evaluasi baru yang tetap terpisah dari training.

- `index.html` menampilkan tujuh hasil per foto dan membuka JPEG yang lebih besar saat diketuk. `test.jpg` dan `extra.jpg` adalah contact sheet. `scores.csv` menyimpan hasil tiap foto dan sumber CC0. `summary.csv` memuat rincian per split, kelompok, kategori dan tag.
- IoU dihitung terhadap satu target lemah. NDCG@5 memakai relevansi linear berupa IoU kandidat terhadap target itu, diurutkan menurut skor mentah sebelum kebijakan pemilihan. Pergeseran batas adalah rata-rata galat absolut empat koordinat terhadap target. Potongan berarti retensi ROI kurang dari 99,9%. Objek penting diproksikan oleh kotak subjek. Tingkat potongan wajah dirata-ratakan per foto beranotasi. Diversitas adalah rata-rata 1 − IoU antarusulan hanya pada foto dengan beberapa usulan. Bila tidak ada usulan, gambar asli dipertahankan.
- CLI menerima luma sisi maksimum 320 piksel. Satu panggilan per metode per foto. p95 waktu fungsi vision pada host mencapai 4,32 ms F dan 53,30 ms G. Waktu ini mengecualikan dekode, persiapan scene dan pemilihan akhir. Waktu pipeline mencakup pemrosesan Python, PNG, peluncuran CLI, ekspor seluruh kandidat dan pembacaan JSON. `manifest.json` merekam hash aset serta RSS maksimum proses anak Linux 58.628 KiB yang dapat mencakup memori induk saat fork. Energi, PSS dan latensi perangkat fisik masih belum diukur.
- Pengujian Firefox headless pada ukuran viewport 1200×970 dan 390×844 menghasilkan `lab-desktop.png` dan `lab-mobile.png`. Keduanya adalah tangkapan layar Lab di host.
